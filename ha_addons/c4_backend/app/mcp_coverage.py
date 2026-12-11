"""Read-only DBC coverage over explicit, account-owned capture snapshots."""
import hashlib
import json
import math
from collections import Counter
from typing import Annotated, Literal

from cantools.database.errors import DecodeError
from pydantic import Field, model_validator

from .can_dumps import MAX_RECORDS
from .dbc_models import Strict
from .dbc_service import decode_frame, load_dbc
from .ownership import owner_id

MAX_TOTAL_RECORDS = 200_000
MAX_SIGNAL_EVALUATIONS = 2_000_000
EVIDENCE_LIMIT = 8
Identity = Annotated[str, Field(pattern=r'^[a-f0-9]{32}$')]


class Coverage(Strict):
    project_id: Identity
    revision: int = Field(ge=1, le=2147483647)
    channel: str = Field(min_length=1, max_length=64)
    dump_ids: list[Identity] = Field(min_length=1, max_length=16)
    session: str | None = Field(default=None, max_length=256)
    start_ms: float | None = None
    end_ms: float | None = None
    section: Literal['messages', 'signals', 'unknown', 'dlc_mismatches', 'candidates'] = 'messages'
    offset: int = Field(default=0, ge=0, le=100_000_000)
    limit: int = Field(default=50, ge=1, le=100)

    @model_validator(mode='after')
    def valid(self):
        if len(set(self.dump_ids)) != len(self.dump_ids):
            raise ValueError('Duplicate dump IDs would double-count coverage')
        if self.start_ms is not None and self.end_ms is not None and self.start_ms > self.end_ms:
            raise ValueError('end_ms must be >= start_ms')
        return self


def _evidence(row, evidence):
    row['evidence_total'] += 1
    if len(row['evidence']) < EVIDENCE_LIMIT:
        row['evidence'].append(evidence)
    row['evidence_truncated'] = row['evidence_total'] > EVIDENCE_LIMIT


def _base():
    return {'evidence': [], 'evidence_total': 0, 'evidence_truncated': False}


def _numeric(value):
    # decode_frame uses decimal strings for integers that JSON float64 loses.
    return ((type(value) in (int, float) and math.isfinite(value)) or
            (isinstance(value, str) and value.lstrip('-').isdigit()))


class CoverageTools:
    TOOLS = {
        'dbc_coverage': (Coverage,
            'Report full DBC coverage over 1..16 explicit account-owned dump snapshots with pinned DBC revision '
            'and exact channel. Paginate messages, signals, unknown identities, DLC mismatches or stored '
            'candidate/unknown signals independently using section/next_offset. Every section repeats the global '
            'summary and snapshot hashes; compare hashes while paging growing captures. Counts are not sampled. '
            'Unobserved does not establish absence, and decoded/candidate confidence does not establish meaning.'),
    }

    def __init__(self, editor):
        self.editor = editor

    def dbc_coverage(self, args):
        if owner_id.get() is None:
            raise ValueError('Coverage requires an explicit account scope')
        project, text = self.editor.project(args.project_id, args.revision)
        definition = project['definition']
        if args.channel != definition['bus']:
            raise ValueError('Explicit channel must match the DBC bus exactly; no aliases')
        # Verify ALL requested owners before opening even the first dump file.
        for identity in args.dump_ids:
            self.editor.dump(identity, rows=False)
        database = load_dbc(text)
        decoders = {(m.frame_id, m.is_extended_frame): m for m in database.messages}
        messages, signals, signal_groups = {}, [], {}
        for message in definition['messages']:
            key = (message['frame_id'], message['extended'])
            messages[key] = _base() | {
                'channel': args.channel, 'frame_id': key[0], 'extended': key[1], 'name': message['name'],
                'expected_dlc': message['length'], 'observed_frames': 0, 'decoded_frames': 0,
                'dlc_mismatch_frames': 0, 'decode_error_frames': 0,
            }
            group = []
            for signal in message['signals']:
                row = _base() | {
                    'channel': args.channel, 'frame_id': key[0], 'extended': key[1],
                    'message': message['name'], 'name': signal['name'],
                    'confidence': signal.get('confidence', 'unknown'), 'source': signal.get('source', ''),
                    'unit': signal.get('unit', ''), 'decoded_count': 0, 'inactive_mux_frames': 0,
                    'nonfinite_or_unavailable_frames': 0,
                    'multiplexed': bool(signal.get('multiplexer_signal')),
                }
                signals.append(row)
                group.append(row)
            signal_groups[key] = group

        unknown, mismatches, snapshots, sessions = {}, {}, [], set()
        total_records = selected_frames = known_frames = unknown_frames = evaluations = 0
        for identity in args.dump_ids:
            # Rechecks ownership and reads metadata+rows under the store lock.
            dump = self.editor.dump(identity, rows=True)
            record_count = len(dump['frames']) + len(dump['markers'])
            total_records += record_count
            if record_count > MAX_RECORDS or total_records > MAX_TOTAL_RECORDS:
                raise ValueError('Coverage exceeds dump/total records bound; narrow selected snapshots. No sampling.')
            origin = dump.get('origin')
            warnings = dump.get('warnings', [])
            raw = json.dumps({'frames': dump['frames'], 'markers': dump['markers'],
                              'origin': origin, 'warnings': warnings},
                             sort_keys=True, ensure_ascii=False, allow_nan=False, separators=(',', ':')).encode('utf-8')
            origin_brief = {key: origin[key] for key in ('complete', 'received_chunks', 'chunk_count', 'session_id', 'upload_id')
                            if key in origin} if isinstance(origin, dict) else None
            snapshots.append({'dump_id': identity, 'source': dump['source'], 'created_at': dump.get('created_at'),
                              'frame_count': len(dump['frames']), 'marker_count': len(dump['markers']),
                              'origin': origin_brief, 'warnings': [str(warning)[:500] for warning in warnings[:16]],
                              'warning_total': len(warnings),
                              'warnings_truncated': len(warnings) > 16 or any(len(str(w)) > 500 for w in warnings[:16]),
                              'sha256': hashlib.sha256(raw).hexdigest(),
                              'hash_format': 'UTF-8 canonical frames+markers+origin+warnings: sorted keys, compact JSON, ensure_ascii=false'})
            for frame in dump['frames']:
                time = frame['time_ms']
                if (frame['bus'] != args.channel or
                        (args.session is not None and frame['session'] != args.session) or
                        (args.start_ms is not None and (time is None or time < args.start_ms)) or
                        (args.end_ms is not None and (time is None or time > args.end_ms))):
                    continue
                selected_frames += 1
                sessions.add((identity, frame['session']))
                key = (frame['can_id'], frame['extended'])
                evidence = {'dump_id': identity, 'index': frame['index'], 'session': frame['session'],
                            'time_ms': time, 'channel': args.channel, 'dlc': frame['dlc']}
                message = messages.get(key)
                if message is None:
                    unknown_frames += 1
                    if key not in unknown:
                        unknown[key] = _base() | {'channel': args.channel, 'frame_id': key[0],
                                                  'extended': key[1], 'observed_frames': 0, 'observed_dlcs': Counter()}
                    row = unknown[key]
                    row['observed_frames'] += 1
                    row['observed_dlcs'][frame['dlc']] += 1
                    _evidence(row, evidence)
                    continue
                known_frames += 1
                message['observed_frames'] += 1
                _evidence(message, evidence)
                if frame['dlc'] != message['expected_dlc']:
                    message['dlc_mismatch_frames'] += 1
                    mismatch_key = (*key, frame['dlc'])
                    if mismatch_key not in mismatches:
                        mismatches[mismatch_key] = _base() | {
                            'channel': args.channel, 'frame_id': key[0], 'extended': key[1],
                            'message': message['name'], 'expected_dlc': message['expected_dlc'],
                            'actual_dlc': frame['dlc'], 'observed_frames': 0}
                    row = mismatches[mismatch_key]
                    row['observed_frames'] += 1
                    _evidence(row, evidence)
                    continue
                group = signal_groups[key]
                evaluations += len(group)
                if evaluations > MAX_SIGNAL_EVALUATIONS:
                    raise ValueError('Coverage exceeds signal evaluation work bound; narrow time/session/snapshots. No sampling.')
                try:
                    decoded, _ = decode_frame(decoders[key], bytes.fromhex(frame['data']))
                except (ValueError, DecodeError, OverflowError):
                    message['decode_error_frames'] += 1
                    continue
                message['decoded_frames'] += 1
                for signal in group:
                    name = signal['name']
                    if name not in decoded and signal['multiplexed']:
                        signal['inactive_mux_frames'] += 1
                    elif name not in decoded or not _numeric(decoded[name]):
                        signal['nonfinite_or_unavailable_frames'] += 1
                    else:
                        signal['decoded_count'] += 1
                        _evidence(signal, evidence)

        for signal in signals:
            parent = messages[(signal['frame_id'], signal['extended'])]
            signal.update(observed_message_frames=parent['observed_frames'],
                          dlc_mismatch_frames=parent['dlc_mismatch_frames'],
                          decode_error_frames=parent['decode_error_frames'])
        unknown_rows = []
        for key in sorted(unknown):
            row = unknown[key]
            row['observed_dlcs'] = [{'dlc': dlc, 'frames': count} for dlc, count in sorted(row['observed_dlcs'].items())]
            unknown_rows.append(row)
        candidates = [s for s in signals if s['confidence'] in ('unknown', 'candidate')]
        message_rows = list(messages.values())
        summary = {
            'selected_frames': selected_frames, 'selected_sessions': len(sessions),
            'known_frames': known_frames, 'unknown_frames': unknown_frames,
            'known_messages_total': len(messages),
            'known_messages_observed': sum(m['observed_frames'] > 0 for m in message_rows),
            'known_messages_unobserved': sum(m['observed_frames'] == 0 for m in message_rows),
            'unknown_signatures': len(unknown), 'dlc_mismatch_signatures': len(mismatches),
            'dlc_mismatch_frames': sum(m['dlc_mismatch_frames'] for m in message_rows),
            'decode_error_frames': sum(m['decode_error_frames'] for m in message_rows),
            'signals_total': len(signals), 'signals_with_decoded_samples': sum(s['decoded_count'] > 0 for s in signals),
            'signals_without_decoded_samples': sum(s['decoded_count'] == 0 for s in signals),
            'signal_confidence_counts': dict(sorted(Counter(s['confidence'] for s in signals).items())),
            'candidate_or_unknown_signals': len(candidates),
        }
        sections = {'messages': message_rows, 'signals': signals, 'unknown': unknown_rows,
                    'dlc_mismatches': [mismatches[key] for key in sorted(mismatches)], 'candidates': candidates}
        rows = sections[args.section]
        end = args.offset + args.limit
        return {
            'dbc': {'project_id': project['id'], 'revision': project['revision'], 'bus': definition['bus'],
                    'sha256': hashlib.sha256(text.encode('utf-8')).hexdigest(),
                    'confidence': definition.get('confidence', 'unknown'), 'source': definition.get('source', '')},
            'snapshots': snapshots, 'filters': args.model_dump(exclude={'offset', 'limit', 'section'}),
            'summary': summary, 'section': args.section, 'items': rows[args.offset:end], 'total': len(rows),
            'next_offset': end if end < len(rows) else None,
            'sampling': {'sampled': False, 'statistics': 'all_matching_frames', 'dump_records': total_records,
                         'max_dump_records': MAX_RECORDS, 'max_total_records': MAX_TOTAL_RECORDS,
                         'signal_evaluations': evaluations, 'max_signal_evaluations': MAX_SIGNAL_EVALUATIONS},
            'evidence_limit': EVIDENCE_LIMIT,
            'interpretation': 'Selected snapshots only; zero data or unobserved does not establish absence. '
                'Exact bus and standard/extended identities are distinct. Session/time filters apply independently '
                'to every snapshot; counts aggregate observations, not timing or cross-session transitions. '
                'Decoded_count counts active finite numeric values (including exact large integer strings), not '
                'vehicle-semantic validation. Inactive mux, decode failures, unavailable/nonfinite values and '
                'wrong DLC are separate. Candidate/unknown uses stored signal confidence only; project confidence '
                'is reported separately and no confidence is promoted. Snapshot hashes must stay equal while '
                'paging; if a growing capture changes, restart the report. DBC coverage is not validation of meaning.',
        }
