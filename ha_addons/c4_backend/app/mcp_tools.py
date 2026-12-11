"""Account-scoped CAN reads and pending drafts; never replace live vehicle data."""
import hashlib
import json
import re
from collections import defaultdict
from pathlib import Path
from typing import Annotated

from cantools.database.errors import DecodeError
from pydantic import Field, model_validator

from .can_dumps import _stats
from .dbc_models import Strict
from .dbc_service import decode_frame, load_dbc
from .ownership import clause, owner_id, account_scope, mcp_account_ids
from .mcp_analysis import AnalysisTools
from .mcp_backups import BackupTools
from .mcp_coverage import CoverageTools
from .mcp_proposals import ProposalTools

Identity = Annotated[str, Field(pattern=r'^[a-f0-9]{32}$')]
Revision = Annotated[int, Field(ge=1, le=2147483647)]
Channel = Annotated[str, Field(min_length=1, max_length=64)]
CATALOGUE = json.loads(Path(__file__).with_name('dashboard_catalog.json').read_text(encoding='utf-8'))


class Empty(Strict):
    pass


class Page(Strict):
    offset: int = Field(default=0, ge=0, le=100_000_000)
    limit: int = Field(default=50, ge=1, le=100)


class Project(Page):
    project_id: Identity
    revision: Revision | None = None
    limit: int = Field(default=5, ge=1, le=20)
    query: str = Field(default='', max_length=128)
    include_signals: bool = True


class Signals(Project):
    frame_id: int | None = Field(default=None, ge=0, le=0x1fffffff)
    extended: bool | None = None


class Export(Page):
    project_id: Identity
    revision: Revision | None = None
    limit: int = Field(default=16000, ge=1, le=32000)


class Dump(Page):
    dump_id: Identity
    channel: Channel | None = None
    frame_id: int | None = Field(default=None, ge=0, le=0x1fffffff)
    extended: bool | None = None
    start_ms: float | None = None
    end_ms: float | None = None
    project_id: Identity | None = None
    revision: Revision | None = None

    @model_validator(mode='after')
    def valid(self):
        if self.start_ms is not None and self.end_ms is not None and self.end_ms < self.start_ms:
            raise ValueError('end_ms must be >= start_ms')
        if self.project_id and not self.channel:
            raise ValueError('Choose an explicit channel when applying a DBC')
        if self.revision and not self.project_id:
            raise ValueError('revision requires project_id')
        return self


class Compare(Page):
    left_id: Identity
    right_id: Identity
    channel: Channel | None = None


class Dashboard(Strict):
    project_id: Identity
    revision: Revision | None = None
    document: dict


class DashboardPreview(Dashboard):
    page_id: str | None = Field(default=None, max_length=128)
    width: int = Field(default=960, ge=320, le=1600)


def page(rows, args, key='items'):
    end = args.offset + args.limit
    return {key: rows[args.offset:end], 'total': len(rows),
            'next_offset': end if end < len(rows) else None}


def project_ref(project, text):
    return {k: project[k] for k in ('id', 'revision', 'created_at')} | {
        'sha256': hashlib.sha256(text.encode('utf-8')).hexdigest(),
        **{k: project['definition'][k] for k in ('title', 'bus', 'source', 'confidence')}}


def signal_key(message, signal):
    # Android DbcCatalogue uses the decimal BO_ id, including the extended flag.
    identity = message['frame_id'] | (0x80000000 if message['extended'] else 0)
    return f"{identity}:{signal['name']}"


class CanTools:
    MUTATING_TOOLS = {'submit_proposal'}
    SHARED_TOOLS = {'list_dbcs', 'read_dbc', 'read_signals', 'export_dbc',
                    'dashboard_catalogue', 'validate_dashboard', 'preview_dashboard'}
    TOOLS = {
        'list_accounts': (Page, 'List only paired devices granted to this MCP connection, with account_id, name and device_id. Paginate with next_offset.'),
        'list_dbcs': (Page, 'List shared saved DBC projects; paginate with next_offset.'),
        'read_dbc': (Project, 'Read DBC messages and signals with comments, choices and confidence. Pin returned revision while paging. For large messages use include_signals=false and read_signals.'),
        'read_signals': (Signals, 'Read individual DBC signals with independent pagination, optional CAN identity/query filter, revision and Android source keys. Use this for messages too large for read_dbc.'),
        'export_dbc': (Export, 'Read exact DBC text in character pages; use returned SHA-256 on Android. Pin revision while paging.'),
        'list_dumps': (Page, 'List consented dumps belonging to the configured account, not other accounts.'),
        'read_dump': (Dump, 'Read metadata, timed frames, markers and capture annotations in independent pages using the same offset. Optional explicit DBC decoding; never infer a bus mapping.'),
        'analyze_dump': (Dump, 'Analyze all filtered frames locally: CAN identity, DLCs, periods and changed-bit masks, evidence indices, optional DBC coverage. Results are observations, not signal meanings.'),
        'compare_dumps': (Compare, 'Compare all CAN signatures in two account-owned dumps. Bus and standard/extended format remain distinct; no semantic inference.'),
        'dashboard_catalogue': (Empty, 'Read Android widget catalogue, source format and generation constraints.'),
        'validate_dashboard': (Dashboard, 'Check a proposed CANorama dashboard without saving: layout, known types, explicit DBC sources/fingerprint/guards/favorites. Not a rendering or semantic proof.'),
        'preview_dashboard': (DashboardPreview, 'Validate a proposal and return a bounded representative SVG preview of one page. No live measurements, Android rendering, installation or writes.'),
    }

    def __init__(self, editor):
        self.editor = editor
        self.extensions = (AnalysisTools(editor), BackupTools(editor), CoverageTools(editor), ProposalTools(editor))
        self.TOOLS = dict(type(self).TOOLS)
        for extension in self.extensions:
            self.TOOLS.update(extension.TOOLS)

    def catalogue(self):
        result = []
        for name, (model, description) in self.TOOLS.items():
            schema = model.model_json_schema()
            if name not in self.SHARED_TOOLS and name != 'list_accounts':
                schema['properties']['account_id'] = {'type': 'string', 'pattern': '^[a-f0-9]{32}$',
                    'description': 'Granted target account ID; required when several devices are granted.'}
                description += ' Pass account_id when multiple devices are granted; the operation uses only that device.'
            result.append({'name': name, 'description': description, 'inputSchema': schema,
                'annotations': {'readOnlyHint': name not in self.MUTATING_TOOLS, 'destructiveHint': False,
                                'idempotentHint': True, 'openWorldHint': False}})
        return result

    def call(self, name, arguments):
        if name in self.SHARED_TOOLS or name == 'list_accounts':
            return self._call(name, arguments)
        arguments = dict(arguments)
        explicit = 'account_id' in arguments
        selected = arguments.pop('account_id', None)
        granted = self._accounts()
        if not explicit:
            if len(granted) != 1:
                raise ValueError('An explicit account_id is required when multiple devices are granted')
            selected = granted[0]
        if not isinstance(selected, str) or not re.fullmatch(r'[a-f0-9]{32}', selected) or selected not in granted:
            raise ValueError('account_id must identify a granted paired device')
        with account_scope(selected):
            result = self._call(name, arguments)
        return result | {'account_id': selected}

    @staticmethod
    def _accounts():
        return mcp_account_ids.get() or ((owner_id.get(),) if owner_id.get() else ())

    def _call(self, name, arguments):
        args = self.TOOLS[name][0].model_validate(arguments)
        for extension in self.extensions:
            if name in extension.TOOLS:
                return getattr(extension, name)(args)
        return getattr(self, name)(args)

    def list_accounts(self, args):
        granted = self._accounts()
        with self.editor.store.connection() as db:
            rows = db.execute('SELECT id,device_id,metadata FROM paired_accounts ORDER BY id').fetchall()
        accounts = []
        for row in rows:
            if row['id'] in granted:
                metadata = json.loads(row['metadata'])
                accounts.append({'account_id': row['id'], 'device_id': row['device_id'],
                                 'name': metadata.get('name') or metadata.get('device_name') or row['device_id']})
        return page(accounts, args)

    def list_dbcs(self, args):
        return page(self.editor.projects(), args)

    def read_dbc(self, args):
        project, text = self.editor.project(args.project_id, args.revision)
        definition = project['definition']
        query = args.query.casefold()
        messages = [m for m in definition['messages'] if not query or
                    query in f"{m['name']} {m['frame_id']} {m['frame_id']:X} {m['comment']}".casefold() or
                    any(query in f"{s['name']} {s['comment']}".casefold() for s in m['signals'])]
        result = page(messages, args, 'messages')
        result['messages'] = [m | {'signals': [s | {'dashboard_key': signal_key(m, s)} for s in m['signals']]}
                              for m in result['messages']]
        if not args.include_signals:
            result['messages'] = [{k: v for k, v in m.items() if k != 'signals'} | {'signal_count': len(m['signals'])}
                                  for m in result['messages']]
        return project_ref(project, text) | result

    def read_signals(self, args):
        project, text = self.editor.project(args.project_id, args.revision)
        query = args.query.casefold()
        rows = [s | {'dashboard_key': signal_key(m, s), 'message': m['name'],
                     'frame_id': m['frame_id'], 'extended': m['extended'], 'dlc': m['length']}
                for m in project['definition']['messages']
                if (args.frame_id is None or m['frame_id'] == args.frame_id) and (args.extended is None or m['extended'] == args.extended)
                for s in m['signals']
                if not query or query in f"{m['name']} {s['name']} {s['comment']}".casefold()]
        return project_ref(project, text) | page(rows, args)

    def export_dbc(self, args):
        project, text = self.editor.project(args.project_id, args.revision)
        end = args.offset + args.limit
        return project_ref(project, text) | {'text': text[args.offset:end], 'total': len(text),
                                             'next_offset': end if end < len(text) else None}

    def list_dumps(self, args):
        return page(self.editor.dumps(), args)

    def _filtered(self, args):
        dump = self.editor.dump(args.dump_id, rows=True)  # checks ownership BEFORE file access
        if args.channel and args.channel not in dump['channels']:
            raise ValueError('Channel not present in dump')

        def matches(row):
            time = row['time_ms']
            return ((args.channel is None or row['bus'] == args.channel) and
                    (args.start_ms is None or (time is not None and time >= args.start_ms)) and
                    (args.end_ms is None or (time is not None and time <= args.end_ms)))

        frames = [r for r in dump['frames'] if matches(r) and
                  (args.frame_id is None or r['can_id'] == args.frame_id) and
                  (args.extended is None or r['extended'] == args.extended)]
        markers = [r for r in dump['markers'] if matches(r)]
        return {k: v for k, v in dump.items() if k not in ('frames', 'markers', 'stats')}, frames, markers

    def _database(self, args):
        if not args.project_id:
            return None, {}
        project, text = self.editor.project(args.project_id, args.revision)
        if project['definition']['bus'] != args.channel:
            raise ValueError('DBC bus must match the selected channel exactly; no inferred bus mapping')
        database = load_dbc(text)
        return project_ref(project, text), {(m.frame_id, m.is_extended_frame): m for m in database.messages}

    def read_dump(self, args):
        metadata, frames, markers = self._filtered(args)
        reference, messages = self._database(args)
        result = page(frames, args, 'frames')
        if reference:
            rows = []
            for frame in result['frames']:
                message = messages.get((frame['can_id'], frame['extended']))
                row = frame | {'status': 'unknown', 'values': {}, 'labels': {}}
                if message:
                    row.update(message=message.name, units={s.name: s.unit or '' for s in message.signals})
                    if message.length != frame['dlc']:
                        row.update(status='dlc_mismatch', expected_dlc=message.length)
                    else:
                        try:
                            row['values'], row['labels'] = decode_frame(message, bytes.fromhex(frame['data']))
                            row['status'] = 'decoded'
                        except (ValueError, DecodeError):
                            row['status'] = 'decode_error'
                rows.append(row)
            result['frames'] = rows
        marker_page = page(markers, args)
        annotations = self._annotations(metadata.get('origin'), args)
        return metadata | result | {'markers': marker_page['items'], 'marker_total': marker_page['total'],
                                     'marker_next_offset': marker_page['next_offset'], 'dbc': reference, **annotations}

    def _annotations(self, origin, args):
        rows, total = [], 0
        if origin:
            condition, owners = clause('r.')
            query = ''' FROM annotations a JOIN records r ON r.kind='capture'
                AND r.device=a.device AND r.local_id=a.capture_id
                WHERE a.device=? AND COALESCE(json_extract(r.body,'$.upload_id'),r.local_id)=?
                AND r.file NOT IN (SELECT file FROM pending_deletions)''' + condition
            values = (origin['device_id'], origin['upload_id'], *owners)
            with self.editor.store.connection() as db:
                total = db.execute('SELECT COUNT(*)' + query, values).fetchone()[0]
                rows = [dict(row) for row in db.execute('SELECT a.id,a.capture_id,a.text,a.confidence' + query +
                        ' ORDER BY a.id LIMIT ? OFFSET ?', (*values, args.limit, args.offset))]
        end = args.offset + args.limit
        return {'annotations': rows, 'annotation_total': total,
                'annotation_next_offset': end if end < total else None}

    def analyze_dump(self, args):
        metadata, frames, _ = self._filtered(args)
        reference, messages = self._database(args)
        groups = defaultdict(list)
        for frame in frames:
            groups[(frame['bus'], frame['can_id'], frame['extended'])].append(frame)
        items = []
        for (_, identity, extended), rows in sorted(groups.items()):
            stats = _stats(rows)
            stats['evidence_indices'] = [r['index'] for r in rows[:8]]
            message = messages.get((identity, extended))
            if reference:
                stats.update(message=message.name if message else None,
                             status='known' if message else 'unknown',
                             dlc_mismatch_count=sum(r['dlc'] != message.length for r in rows) if message else 0)
            items.append(stats)
        return {'dump_id': args.dump_id, 'source': metadata['source'], 'dbc': reference,
                'filtered_frame_count': len(frames), 'warnings': metadata['warnings'],
                'filters': args.model_dump(exclude={'offset', 'limit'}), **page(items, args)}

    def compare_dumps(self, args):
        # Check BOTH owners before computing or returning any comparison evidence.
        left = self.editor.dump(args.left_id, rows=True)
        right = self.editor.dump(args.right_id, rows=True)

        def groups(dump):
            values = defaultdict(list)
            for row in dump['frames']:
                if args.channel is None or row['bus'] == args.channel:
                    values[(row['bus'], row['can_id'], row['extended'])].append(row)
            return values

        a, b = groups(left), groups(right)
        items = []
        for key in sorted(a.keys() | b.keys()):
            x, y = a.get(key, []), b.get(key, [])
            items.append({'bus': key[0], 'can_id': key[1], 'extended': key[2],
                          'state': 'added' if not x else 'removed' if not y else 'shared',
                          'left': _stats(x) | {'evidence_indices': [r['index'] for r in x[:8]]} if x else None,
                          'right': _stats(y) | {'evidence_indices': [r['index'] for r in y[:8]]} if y else None,
                          'payload_sets_differ': {r['data'] for r in x} != {r['data'] for r in y}})
        return {'left_id': args.left_id, 'right_id': args.right_id,
                'left_source': left['source'], 'right_source': right['source'], **page(items, args)}

    def dashboard_catalogue(self, args):
        return CATALOGUE

    def validate_dashboard(self, args):
        from .mcp_dashboard import validate_dashboard
        return validate_dashboard(self.editor, args)

    def preview_dashboard(self, args):
        from .mcp_dashboard import preview_dashboard
        return preview_dashboard(self.editor, args)
