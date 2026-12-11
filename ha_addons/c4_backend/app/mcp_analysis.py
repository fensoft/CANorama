"""Bounded, account-scoped observations; no CAN writes or inferred meanings."""
import hashlib
import math
from collections import Counter, defaultdict
from itertools import combinations
from statistics import median, pstdev
from typing import Annotated, Literal

from cantools.database.errors import DecodeError
from pydantic import Field, model_validator

from .can_dumps import MAX_RECORDS
from .dbc_models import Strict
from .dbc_service import decode_frame, load_dbc
from .ownership import owner_id

Identity = Annotated[str, Field(pattern=r'^[a-f0-9]{32}$')]
Channel = Annotated[str, Field(min_length=1, max_length=64)]
MAX_OBSERVATIONS = 200_000
EVIDENCE = 8


class Selector(Strict):
    kind: Literal['signal', 'byte', 'bit']
    channel: Channel
    frame_id: int = Field(ge=0, le=0x1fffffff)
    extended: bool
    signal: str | None = Field(default=None, min_length=1, max_length=128)
    byte_index: int | None = Field(default=None, ge=0, le=7)
    bit_index: int | None = Field(default=None, ge=0, le=7)

    @model_validator(mode='after')
    def valid(self):
        if not self.extended and self.frame_id > 0x7ff:
            raise ValueError('Standard CAN id must be <= 0x7ff')
        if self.kind == 'signal':
            if self.signal is None or self.byte_index is not None or self.bit_index is not None:
                raise ValueError('signal selector needs only a signal name')
        elif self.signal is not None or self.byte_index is None or ((self.kind == 'bit') != (self.bit_index is not None)):
            raise ValueError('raw selector needs byte_index and bit_index only for kind=bit (LSB=0)')
        return self


class Analysis(Strict):
    dump_id: Identity
    selectors: list[Selector] = Field(min_length=1, max_length=32)
    project_id: Identity | None = None
    revision: int | None = Field(default=None, ge=1, le=2147483647)
    session: str | None = Field(default=None, max_length=256)
    start_ms: float | None = None
    end_ms: float | None = None

    @model_validator(mode='after')
    def valid(self):
        if (self.project_id is None) != (self.revision is None):
            raise ValueError('project_id and pinned revision are required together')
        if any(s.kind == 'signal' for s in self.selectors) and not self.project_id:
            raise ValueError('Decoded signals require project_id and pinned revision')
        if self.start_ms is not None and self.end_ms is not None and self.start_ms > self.end_ms:
            raise ValueError('end_ms must be >= start_ms')
        keys = [tuple(s.model_dump().values()) for s in self.selectors]
        if len(set(keys)) != len(keys):
            raise ValueError('Duplicate selectors are not allowed')
        return self


class Series(Analysis):
    offset: int = Field(default=0, ge=0, le=3_200_000)
    limit: int = Field(default=200, ge=1, le=2000)


class Marker(Analysis):
    marker_index: int = Field(ge=0, lt=MAX_RECORDS)
    marker_session: str | None = Field(max_length=256)
    marker_channel: Channel
    window_ms: float = Field(default=1000.0, gt=0, le=86_400_000)


class Correlation(Analysis):
    selectors: list[Selector] = Field(min_length=2, max_length=16)
    tolerance_ms: float = Field(default=0.0, ge=0, le=60_000)


class Patterns(Analysis):
    minimum_samples: int = Field(default=4, ge=3, le=100_000)
    counter_modulus: int | None = Field(default=None, ge=2, le=4294967296)
    outlier_threshold: float = Field(default=3.5, gt=0, le=100)


def finite(value):
    return value if math.isfinite(value) else None


def exact_number(sample):
    return int(sample['exact_value']) if 'exact_value' in sample else sample['value']


def quantile(values, fraction):
    """Linear interpolation, normalized to avoid intermediate overflow."""
    if not values:
        return None
    position = (len(values) - 1) * fraction
    left = int(position)
    weight = position - left
    a, b = values[left], values[min(left + 1, len(values) - 1)]
    scale = max(abs(a), abs(b))
    return finite(((a / scale) * (1 - weight) + (b / scale) * weight) * scale) if scale else 0.0


def summarize(samples):
    values = [s['value'] for s in samples]
    ordered = sorted(values)
    scale = max((abs(v) for v in values), default=0)
    normal = [v / scale for v in values] if scale else [0.0] * len(values)
    previous, periods, changes, transitions = {}, [], 0, 0
    for sample in samples:
        last = previous.get(sample['session'])
        if last is not None:
            transitions += 1
            changes += exact_number(sample) != exact_number(last)
            if sample['time_ms'] is not None and last['time_ms'] is not None:
                delta = sample['time_ms'] - last['time_ms']
                if 0 < delta < math.inf:
                    periods.append(delta)
        previous[sample['session']] = sample
    result = dict(count=len(values), min=min(values) if values else None, max=max(values) if values else None,
                  mean=finite(math.fsum(normal) / len(normal) * scale) if values else None,
                  median=quantile(ordered, .5), p05=quantile(ordered, .05), p95=quantile(ordered, .95),
                  stddev=finite(pstdev(normal) * scale) if values else None,
                  first=values[0] if values else None, last=values[-1] if values else None,
                  unique_count=len({exact_number(s) for s in samples}), changes=changes, transitions=transitions,
                  session_count=len(previous), period_ms=quantile(sorted(periods), .5),
                  period_count=len(periods), evidence_indices=[s['index'] for s in samples[:EVIDENCE]],
                  evidence_total=len(samples), evidence_truncated=len(samples) > EVIDENCE,
                  numeric_precision='approximate_float64' if any('exact_value' in s for s in samples) else 'float64',
                  equality_precision='exact_decoded_values')
    if values:
        result['min_evidence_index'] = min(samples, key=exact_number)['index']
        result['max_evidence_index'] = max(samples, key=exact_number)['index']
    return result


class AnalysisTools:
    TOOLS = {
        'signal_statistics': (Analysis, 'Full finite numeric statistics for 1..32 explicit DBC signal or raw byte/bit selectors, all matching samples. Exact bus and pinned DBC revision required for decode. Max 100000 dump records/200000 selected observations; oversize requests fail, never silently sample.'),
        'signal_timeseries': (Series, 'Exact paginated time series (max 2000 points/page), indexed evidence, numeric values and DBC choice labels; no resampling. Same explicit selectors and bounds as signal_statistics.'),
        'compare_marker': (Marker, 'Compare full before/after statistics around one marker identified by index + session + channel, within a bounded time window. Only that marker session and bus; equal timestamps split by record index.'),
        'correlate_channels': (Correlation, 'Pearson correlations for 2..16 explicit decoded/raw selectors (max 120 pairs). Capture-session isolated nearest-time greedy one-to-one alignment, explicit tolerance; no interpolation, no causal or semantic claims.'),
        'detect_signal_patterns': (Patterns, 'Evidence-backed observational counter (+1), frozen-run and robust outlier hypotheses on up to 32 explicit channels. Not vehicle semantics; counters never cross sessions and wrapping requires explicit modulus.'),
    }

    def __init__(self, editor):
        self.editor = editor

    def _collect(self, args):
        if owner_id.get() is None:
            raise ValueError('Analytics require an explicit account scope')
        # EditorStore checks the ContextVar owner before opening the dump file.
        dump = self.editor.dump(args.dump_id, rows=True)
        if len(dump['frames']) + len(dump['markers']) > MAX_RECORDS:
            raise ValueError('Dump exceeds 100000 records; no partial analysis')
        reference, messages = None, {}
        if args.project_id:
            project, text = self.editor.project(args.project_id, args.revision)
            bus = project['definition']['bus']
            if any(s.kind == 'signal' and s.channel != bus for s in args.selectors):
                raise ValueError('DBC bus must match the selected channel exactly')
            reference = dict(project_id=project['id'], revision=project['revision'], bus=bus,
                             sha256=hashlib.sha256(text.encode('utf-8')).hexdigest(),
                             confidence=project['definition'].get('confidence', 'unknown'),
                             source=project['definition'].get('source', ''))
            messages = {(m.frame_id, m.is_extended_frame): m for m in load_dbc(text).messages}
        groups, selected, status = defaultdict(list), [], []
        for index, selector in enumerate(args.selectors):
            if selector.channel not in dump['channels']:
                raise ValueError('Selected channel is not present in dump')
            message = messages.get((selector.frame_id, selector.extended)) if selector.kind == 'signal' else None
            signal = next((s for s in message.signals if s.name == selector.signal), None) if message else None
            if selector.kind == 'signal' and signal is None:
                raise ValueError('Selected signal / standard-extended CAN identity is not present in DBC')
            selected.append([])
            status.append(dict(selector=selector.model_dump(exclude_none=True), unit=signal.unit or '' if signal else '',
                               matched_frames=0, rejected=Counter()))
            groups[(selector.channel, selector.frame_id, selector.extended)].append((index, selector, message))
        observations, filtered_frames = 0, 0
        for frame in dump['frames']:
            timestamp = frame['time_ms']
            if ((args.session is not None and frame['session'] != args.session) or
                (args.start_ms is not None and (timestamp is None or timestamp < args.start_ms)) or
                (args.end_ms is not None and (timestamp is None or timestamp > args.end_ms))):
                continue
            candidates = groups.get((frame['bus'], frame['can_id'], frame['extended']), [])
            if not candidates:
                continue
            filtered_frames += 1
            decoded, labels, decode_error = None, {}, None
            payload = bytes.fromhex(frame['data'])
            for index, selector, message in candidates:
                info = status[index]
                info['matched_frames'] += 1
                reason, label, exact_value = None, None, None
                if selector.kind == 'signal':
                    if message.length != frame['dlc']:
                        reason = 'dlc_mismatch'
                    else:
                        if decoded is None and decode_error is None:
                            try:
                                decoded, labels = decode_frame(message, payload)
                            except (ValueError, DecodeError, OverflowError):
                                decode_error = 'decode_error'
                        if decode_error:
                            reason = decode_error
                        elif selector.signal not in decoded:
                            reason = 'inactive_multiplexed_signal'
                        else:
                            value = decoded[selector.signal]
                            label = labels.get(selector.signal)
                            # decode_frame preserves integers >2**53 as exact decimal
                            # strings. Retain the exact source while making the lossy
                            # float used for statistics explicit (never a choice label).
                            if isinstance(value, str):
                                exact_value = value
                                try:
                                    value = float(value)
                                except (ValueError, OverflowError):
                                    value = None
                            if type(value) not in (int, float) or not math.isfinite(value):
                                reason = 'non_numeric_or_nonfinite'
                elif selector.byte_index >= len(payload):
                    reason = 'byte_not_present'
                else:
                    value = payload[selector.byte_index]
                    if selector.kind == 'bit':
                        value = (value >> selector.bit_index) & 1
                if reason:
                    info['rejected'][reason] += 1
                    continue
                observations += 1
                if observations > MAX_OBSERVATIONS:
                    raise ValueError('Selected observations exceed 200000; narrow selectors/time range. No partial analysis.')
                if exact_value is not None:
                    info['approximated_large_integer_count'] = info.get('approximated_large_integer_count', 0) + 1
                selected[index].append(dict(index=frame['index'], session=frame['session'], time_ms=timestamp,
                                            value=value, label=label,
                                            **({'exact_value': exact_value} if exact_value is not None else {})))
        metadata = dict(dump_id=args.dump_id, source=dump['source'], dbc=reference,
                        warnings=dump['warnings'], origin=dump.get('origin'),
                        filters=args.model_dump(exclude={'selectors', 'offset', 'limit'}),
                        filtered_frame_count=filtered_frames,
                        sampling=dict(statistics='all_matching_samples', sampled=False,
                                      selected_observations=observations, dump_records=len(dump['frames']) + len(dump['markers']),
                                      max_dump_records=MAX_RECORDS, max_selected_observations=MAX_OBSERVATIONS),
                        numeric_policy='Finite numeric samples only; excluded values have explicit rejection counts. Large integer strings from the decoder use approximate floats for statistics, explicitly counted, with exact_value preserved in series. Overflowing aggregates are null. Standard deviation is population; percentiles use linear interpolation.',
                        interpretation='Observations and hypotheses only; DBC definitions are not vehicle-semantic validation.')
        return dump, selected, status, metadata

    def signal_statistics(self, args):
        _, selected, status, metadata = self._collect(args)
        return metadata | {'items': [info | summarize(samples) for info, samples in zip(status, selected)]}

    def signal_timeseries(self, args):
        _, selected, status, metadata = self._collect(args)
        # One global page cap across selectors; capture index and selector index are stable.
        points = sorted((s | {'selector_index': i} for i, samples in enumerate(selected) for s in samples),
                        key=lambda s: (s['index'], s['selector_index']))
        end = args.offset + args.limit
        metadata['sampling'].update(method='exact_pagination', returned_points=len(points[args.offset:end]))
        return metadata | dict(selectors=status, points=points[args.offset:end], total=len(points),
                               next_offset=end if end < len(points) else None)

    def compare_marker(self, args):
        dump, selected, status, metadata = self._collect(args)
        marker = next((m for m in dump['markers'] if m['index'] == args.marker_index and
                       m['session'] == args.marker_session and m['bus'] == args.marker_channel), None)
        if marker is None or marker['time_ms'] is None:
            raise ValueError('Selected marker index/session/channel is absent or untimed')
        if any(s.channel != args.marker_channel for s in args.selectors):
            raise ValueError('All selectors must use the marker channel')
        if args.session is not None and args.session != marker['session']:
            raise ValueError('Session filter conflicts with marker session')
        items = []
        for samples, info in zip(selected, status):
            within = [s for s in samples if s['session'] == marker['session'] and s['time_ms'] is not None and
                      abs(s['time_ms'] - marker['time_ms']) <= args.window_ms]
            before = summarize([s for s in within if s['index'] < marker['index'] and s['time_ms'] <= marker['time_ms']])
            after = summarize([s for s in within if s['index'] > marker['index'] and s['time_ms'] >= marker['time_ms']])
            delta = finite(after['mean'] - before['mean']) if before['mean'] is not None and after['mean'] is not None else None
            items.append(info | dict(before=before, after=after, mean_delta=delta))
        return metadata | dict(marker=marker, window_ms=args.window_ms, items=items,
                               boundary_policy='Same session and bus; both record order and timestamp side must agree; tied timestamps use record index. Request time/session filters also apply.')

    def correlate_channels(self, args):
        _, selected, status, metadata = self._collect(args)
        timed = []
        for samples in selected:
            sessions = defaultdict(list)
            for sample in samples:
                if sample['time_ms'] is not None:
                    sessions[sample['session']].append(sample)
            timed.append({key: sorted(rows, key=lambda s: (s['time_ms'], s['index'])) for key, rows in sessions.items()})
        pairs = []
        for left, right in combinations(range(len(selected)), 2):
            matches, session_count = [], 0
            for session, a in timed[left].items():
                b = timed[right].get(session, [])
                cursor, count = 0, 0
                for x in a:
                    while cursor < len(b) and b[cursor]['time_ms'] < x['time_ms'] - args.tolerance_ms:
                        cursor += 1
                    if cursor >= len(b):
                        break
                    best = cursor
                    while best + 1 < len(b) and abs(b[best + 1]['time_ms'] - x['time_ms']) < abs(b[best]['time_ms'] - x['time_ms']):
                        best += 1
                    if abs(b[best]['time_ms'] - x['time_ms']) <= args.tolerance_ms:
                        matches.append((x, b[best]))
                        cursor = best + 1
                        count += 1
                session_count += bool(count)
            x = [a['value'] for a, _ in matches]
            y = [b['value'] for _, b in matches]
            coefficient = None
            if len(matches) >= 3:
                sx, sy = max(map(abs, x)), max(map(abs, y))
                nx = [v / sx for v in x] if sx else [0.0] * len(x)
                ny = [v / sy for v in y] if sy else [0.0] * len(y)
                mx, my = math.fsum(nx) / len(nx), math.fsum(ny) / len(ny)
                dx, dy = [v - mx for v in nx], [v - my for v in ny]
                xx, yy = math.fsum(v * v for v in dx), math.fsum(v * v for v in dy)
                denominator = math.sqrt(xx) * math.sqrt(yy)
                if denominator:
                    coefficient = max(-1.0, min(1.0, math.fsum(a * b for a, b in zip(dx, dy)) / denominator))
            pairs.append(dict(left=left, right=right, matched_count=len(matches),
                              unmatched_left=len(selected[left]) - len(matches), unmatched_right=len(selected[right]) - len(matches),
                              pearson_r=coefficient, session_count=session_count,
                              evidence_total=len(matches), evidence_truncated=len(matches) > EVIDENCE,
                              evidence=[dict(session=a['session'], left_index=a['index'], right_index=b['index'],
                                             delta_ms=finite(b['time_ms'] - a['time_ms'])) for a, b in matches[:EVIDENCE]]))
        return metadata | dict(selectors=status, pairs=pairs, tolerance_ms=args.tolerance_ms,
                               alignment='Within identical session only (null denotes the single unlabelled capture session), time sorted, left-to-right greedy nearest unused right; ties choose earliest timestamp/index; no reuse, interpolation or cross-session pairs. Minimum 3 matches and nonzero variance for Pearson; correlations aggregate matched sessions, not evidence of causality.')

    def detect_signal_patterns(self, args):
        _, selected, status, metadata = self._collect(args)
        items = []
        for samples, info in zip(selected, status):
            previous, longest, run, transitions, increments, step_evidence = {}, 0, {}, 0, 0, []
            frozen_evidence = []
            for sample in samples:
                session = sample['session']
                last = previous.get(session)
                if last is not None:
                    transitions += 1
                    a, b = exact_number(last), exact_number(sample)
                    if args.counter_modulus is None:
                        increment = a == int(a) and b == int(b) and b - a == 1
                    else:
                        increment = (a == int(a) and b == int(b) and 0 <= a < args.counter_modulus and
                                     0 <= b < args.counter_modulus and (b - a) % args.counter_modulus == 1)
                    increments += increment
                    if increment and len(step_evidence) < EVIDENCE:
                        step_evidence.append([last['index'], sample['index']])
                if last is None or exact_number(sample) != exact_number(last):
                    run[session] = (1, sample['index'])
                else:
                    run[session] = (run[session][0] + 1, run[session][1])
                if run[session][0] > longest:
                    longest = run[session][0]
                    frozen_evidence = [run[session][1], sample['index']]
                previous[session] = sample
            values = [s['value'] for s in samples]
            scale = max((abs(v) for v in values), default=0)
            normalized = [v / scale for v in values] if scale else [0.0] * len(values)
            center = median(normalized) if normalized else 0
            mad = median([abs(v - center) for v in normalized]) if normalized else 0
            outlier_indices = [s['index'] for s, value in zip(samples, normalized)
                               if len(samples) >= args.minimum_samples and
                               (abs(value - center) > args.outlier_threshold / .67448975 * mad if mad else value != center)]
            items.append(info | dict(count=len(samples),
                counter=dict(candidate=transitions >= args.minimum_samples - 1 and increments / transitions >= .9,
                             transitions=transitions, matching_steps=increments, modulus=args.counter_modulus,
                             ratio=increments / transitions if transitions else None, evidence_pairs=step_evidence,
                             evidence_total=increments, evidence_truncated=increments > EVIDENCE),
                frozen=dict(candidate=longest >= args.minimum_samples, longest_run_samples=longest,
                            evidence_indices=frozen_evidence),
                outliers=dict(count=len(outlier_indices), evidence_indices=outlier_indices[:EVIDENCE],
                              evidence_total=len(outlier_indices), evidence_truncated=len(outlier_indices) > EVIDENCE,
                              method='Modified z-score using median/MAD; zero MAD flags values differing from median (candidate only)',
                              threshold=args.outlier_threshold)))
        return metadata | dict(items=items, evidence_limit=EVIDENCE,
                               heuristic_policy='Capture-order consecutive samples within each session, no cross-session steps/runs; +1 >=90% of transitions is a counter candidate, not an identified counter. Frozen means identical received values, not missing traffic or a fault. Outliers and runs may reflect valid vehicle states.')
