"""Account-owned pending proposals; acceptance only through the admin boundary.

Submission writes a review record, never a project, dashboard replacement or CAN
frame. Admin acceptance creates a separate immutable artifact in one transaction.
"""
import copy
import hashlib
import json
import uuid
from datetime import datetime, timezone
from typing import Annotated, Literal

from pydantic import Field, field_validator, model_validator

from .dashboard_backups import document_sections, identifier
from .dbc_models import Definition, Message, Strict
from .dbc_service import build_dbc
from .mcp_backups import BackupTools
from .mcp_dashboard import bounded_json, preview_dashboard, validate_dashboard
from .ownership import owner_id, account_scope, mcp_account_ids
from .store import Conflict

Identity = Annotated[str, Field(pattern=r'^[a-f0-9]{32}$')]
MAX_PAYLOAD = 128 * 1024
MAX_REQUEST = 192 * 1024
MAX_STORED = 256 * 1024
MAX_EVIDENCE_RECORDS = 200_000
# Leave 256 KiB for even a maximal request/RPC identity and decision metadata.
MAX_REVIEW_ENVELOPE = 768 * 1024 - 4096
MAX_CHANGES = 100


def encoded(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(',', ':'), allow_nan=False)


def digest(text):
    return hashlib.sha256(text.encode('utf-8')).hexdigest()


def timestamp():
    return datetime.now(timezone.utc).isoformat(timespec='microseconds').replace('+00:00', 'Z')


class Evidence(Strict):
    account_id: Identity | None = None
    dump_id: Identity
    channel: str = Field(min_length=1, max_length=64)
    frame_id: int | None = Field(default=None, ge=0, le=0x1fffffff)
    extended: bool | None = None
    indices: list[Annotated[int, Field(ge=0, lt=100_000)]] = Field(default_factory=list, max_length=8)
    note: str = Field(default='', max_length=500)

    @model_validator(mode='after')
    def valid(self):
        if (self.frame_id is None) != (self.extended is None):
            raise ValueError('Evidence CAN frame_id and extended must be supplied together')
        if self.extended is False and self.frame_id > 0x7ff:
            raise ValueError('Standard CAN id must be <= 0x7ff')
        if len(set(self.indices)) != len(self.indices):
            raise ValueError('Duplicate evidence indices')
        return self


class SubmitProposal(Strict):
    request_id: str = Field(min_length=36, max_length=36)
    title: str = Field(min_length=1, max_length=80)
    rationale: str = Field(min_length=1, max_length=4000)
    kind: Literal['dashboard', 'dbc']
    project_id: Identity
    revision: int = Field(ge=1, le=2147483647)
    evidence: list[Evidence] = Field(default_factory=list, max_length=16)
    document: dict | None = None
    base_backup_id: str | None = Field(default=None, min_length=36, max_length=36)
    messages: list[Message] | None = Field(default=None, min_length=1, max_length=32)

    @field_validator('request_id', 'base_backup_id')
    @classmethod
    def valid_uuid(cls, value):
        return identifier(value) if value is not None else None

    @model_validator(mode='after')
    def valid(self):
        if not self.title.strip() or not self.rationale.strip():
            raise ValueError('Title and rationale must not be blank')
        if self.kind == 'dashboard':
            if self.document is None or self.messages is not None:
                raise ValueError('Dashboard proposal requires document, not messages')
            bounded_json(self.document)
            payload = self.document
        else:
            if self.messages is None or self.document is not None or self.base_backup_id is not None:
                raise ValueError('DBC proposal requires messages, not document/base_backup_id')
            if len({(m.frame_id, m.extended) for m in self.messages}) != len(self.messages):
                raise ValueError('Duplicate proposed CAN message identity')
            payload = [m.model_dump() for m in self.messages]
        if len(encoded(payload).encode('utf-8')) > MAX_PAYLOAD:
            raise ValueError('Proposal payload exceeds 128 KiB')
        if len(encoded(self.model_dump()).encode('utf-8')) > MAX_REQUEST:
            raise ValueError('Proposal request exceeds 192 KiB')
        return self


class ListProposals(Strict):
    offset: int = Field(default=0, ge=0, le=100_000_000)
    limit: int = Field(default=25, ge=1, le=100)
    status: Literal['pending', 'accepted', 'rejected'] | None = None


class ReadProposal(Strict):
    proposal_id: Identity


def _owner():
    result = owner_id.get()
    if not result:
        raise ValueError('Proposals require an explicit account scope')
    return result


def _brief(section, item):
    if item is None:
        return None
    keys = ('name', 'frame_id', 'extended', 'length', 'start', 'byte_order', 'is_signed', 'scale', 'offset', 'confidence') if section in ('messages', 'signals') else ('type', 'title', 'page', 'x', 'y', 'w', 'h')
    result = {key: value[:128] if isinstance(value, str) else value for key in keys if (value := item.get(key)) is not None}
    if 'signals' in item:
        result['signal_count'] = len(item['signals'])
    return result


def _diff(before, after, kind):
    """Count every change but retain only bounded, non-payload review summaries."""
    changes, total, counts = [], 0, {}

    def section(name, old, new):
        nonlocal total
        counts[name] = {'before': len(old), 'after': len(new)}
        for key in sorted(old.keys() | new.keys(), key=str):
            a, b = old.get(key), new.get(key)
            if a == b:
                continue
            total += 1
            if len(changes) >= MAX_CHANGES:
                continue
            fields = sorted(k for k in (a or {}).keys() | (b or {}).keys() if (a or {}).get(k) != (b or {}).get(k))
            changes.append(dict(section=name, identity=str(key)[:256],
                                change='added' if a is None else 'removed' if b is None else 'modified',
                                before=_brief(name, a), after=_brief(name, b),
                                changed_fields=fields[:32], changed_field_total=len(fields),
                                changed_fields_truncated=len(fields) > 32))

    if kind == 'dashboard':
        for name in ('widgets', 'overlays'):
            section(name, {i['id']: i for i in before.get(name, [])}, {i['id']: i for i in after.get(name, [])})
        # Pages, positions and favorites are configuration changes too, not hidden.
        section('configuration', {k: {'value': before[k]} for k in before if k not in ('widgets', 'overlays')},
                {k: {'value': after[k]} for k in after if k not in ('widgets', 'overlays')})
    else:
        section('messages', {(m['frame_id'], m['extended']): {k: v for k, v in m.items() if k != 'signals'} for m in before['messages']},
                {(m['frame_id'], m['extended']): {k: v for k, v in m.items() if k != 'signals'} for m in after['messages']})
        section('signals', {(m['frame_id'], m['extended'], s['name']): s for m in before['messages'] for s in m['signals']},
                {(m['frame_id'], m['extended'], s['name']): s for m in after['messages'] for s in m['signals']})
    return dict(counts=counts, changes=changes, change_total=total, changes_truncated=total > MAX_CHANGES,
                change_limit=MAX_CHANGES)


def _dbc_candidate(project, text, messages, title):
    definition = Definition.model_validate(copy.deepcopy(project['definition']))
    by_id = {(m.frame_id, m.extended): i for i, m in enumerate(definition.messages)}
    normalized = []
    for submitted in messages:
        message = submitted.model_copy(deep=True)
        index = by_id.get((message.frame_id, message.extended))
        old = definition.messages[index] if index is not None else None
        message.original_name = old.name if old else None
        signals = {s.name: s for s in old.signals} if old else {}
        for signal in message.signals:
            previous = signals.get(signal.original_name or signal.name)
            signal.original_name = previous.name if previous else None
            if previous and signal.model_dump(exclude={'original_name', 'source', 'confidence'}) == previous.model_dump(exclude={'original_name', 'source', 'confidence'}):
                signal.confidence, signal.source = previous.confidence, previous.source
            else:
                signal.confidence = 'candidate'
        if index is None:
            definition.messages.append(message)
        else:
            definition.messages[index] = message
        normalized.append(message)
    definition.title = title
    definition.confidence = 'candidate'
    candidate, canonical, _ = build_dbc(definition, text)
    if len(canonical.encode('utf-8')) > 1024 * 1024:
        raise ValueError('Proposed DBC exceeds the readable 1 MiB limit; reduce changed messages')
    return candidate, canonical, normalized


class ProposalStore:
    def __init__(self, editor):
        self.editor = editor
        with editor.store.connection() as db:
            db.executescript('''CREATE TABLE IF NOT EXISTS mcp_proposals (
                id TEXT PRIMARY KEY, owner_id TEXT NOT NULL, request_id TEXT NOT NULL,
                request_digest TEXT NOT NULL, title TEXT NOT NULL, kind TEXT NOT NULL,
                project_id TEXT NOT NULL, revision INTEGER NOT NULL, body TEXT NOT NULL,
                digest TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'pending',
                created_at TEXT NOT NULL, decision_receipt TEXT,
                UNIQUE(owner_id,request_id));
                CREATE INDEX IF NOT EXISTS mcp_proposals_owner ON mcp_proposals(owner_id,created_at,id);''')

    @staticmethod
    def _row(db, proposal_id, owner):
        row = db.execute('SELECT * FROM mcp_proposals WHERE id=? AND owner_id=?', (proposal_id, owner)).fetchone()
        if row is None:
            raise KeyError('Proposal not found')
        return row

    @staticmethod
    def _metadata(row):
        return {key: row[key] for key in ('id', 'request_id', 'title', 'kind', 'project_id', 'revision', 'status', 'created_at')} | {'sha256': row['digest']}

    def list(self, offset=0, limit=25, status=None):
        args = ListProposals.model_validate(dict(offset=offset, limit=limit, status=status))
        owner = _owner()
        where, values = 'owner_id=?', [owner]
        if args.status:
            where += ' AND status=?'
            values.append(args.status)
        with self.editor.store.connection() as db:
            db.execute('BEGIN')
            total = db.execute('SELECT COUNT(*) FROM mcp_proposals WHERE ' + where, values).fetchone()[0]
            rows = db.execute('SELECT * FROM mcp_proposals WHERE ' + where + ' ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?',
                              (*values, args.limit, args.offset)).fetchall()
        end = args.offset + args.limit
        return dict(items=[self._metadata(row) for row in rows], total=total,
                    next_offset=end if end < total else None)

    def read(self, proposal_id):
        proposal_id = ReadProposal(proposal_id=proposal_id).proposal_id
        with self.editor.store.connection() as db:
            row = self._row(db, proposal_id, _owner())
        return self._metadata(row) | json.loads(row['body']) | {
            'request_sha256': row['request_digest'],
            'decision_receipt': json.loads(row['decision_receipt']) if row['decision_receipt'] else None}

    def _backup(self, db, backup_id):
        device = BackupTools._device(db)
        row = db.execute('SELECT id,sha256,document FROM dashboard_backups WHERE device_id=? AND id=?', (device, backup_id)).fetchone() if device else None
        if row is None:
            raise KeyError('Baseline backup not found')
        return row

    def _evidence(self, evidence):
        groups, snapshots, scanned = {}, [], 0
        for entry in evidence:
            source = entry.account_id or _owner()
            if source != _owner() and source not in mcp_account_ids.get():
                raise ValueError('Evidence account_id must identify a granted paired device')
            groups.setdefault((source, entry.dump_id), []).append(entry)
        # Keep one capture in memory, not sixteen complete 100000-record dumps.
        for (source, dump_id), entries in groups.items():
            with account_scope(source):
                dump = self.editor.dump(dump_id, rows=True)  # owner check BEFORE file
            scanned += len(dump['frames']) + len(dump['markers'])
            if scanned > MAX_EVIDENCE_RECORDS:
                raise ValueError('Evidence scan exceeds 200000 records; reduce evidence dumps')
            rows = {r['index']: r for r in (*dump['frames'], *dump['markers'])}
            for entry in entries:
                if entry.channel not in dump['channels']:
                    raise ValueError('Evidence channel is not present in the owned dump')
                for index in entry.indices:
                    row = rows.get(index)
                    if row is None or row['bus'] != entry.channel:
                        raise ValueError('Evidence index is absent or belongs to another channel')
                    if entry.frame_id is not None and (row.get('can_id'), row.get('extended')) != (entry.frame_id, entry.extended):
                        raise ValueError('Evidence CAN identity does not match the indexed frame')
                if entry.frame_id is not None and not any(r['bus'] == entry.channel and r['can_id'] == entry.frame_id and r['extended'] == entry.extended for r in dump['frames']):
                    raise ValueError('Evidence CAN identity is not present in the owned dump channel')
            snapshots.append(dict(account_id=source, dump_id=dump_id, sha256=digest(encoded({'frames': dump['frames'], 'markers': dump['markers']})),
                                  record_count=len(rows), source=dump['source'], origin=dump.get('origin'),
                                  scope='Exact canonical frame/marker snapshot observed at submission; later capture growth/deletion is not frozen by this proposal.'))
        return snapshots

    def submit(self, args):
        args = SubmitProposal.model_validate(args.model_dump())
        owner = _owner()
        for entry in args.evidence:
            if entry.account_id and entry.account_id != owner and entry.account_id not in mcp_account_ids.get():
                raise ValueError('Evidence account_id must identify a granted paired device')
        request = args.model_dump()
        # Preserve idempotency fingerprints of pre-multi-device submissions.
        for entry in request['evidence']:
            if entry['account_id'] is None:
                del entry['account_id']
        request_hash = digest(encoded(request))
        with self.editor.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            old = db.execute('SELECT * FROM mcp_proposals WHERE owner_id=? AND request_id=?', (owner, args.request_id)).fetchone()
            if old:
                if old['request_digest'] != request_hash:
                    raise Conflict('Proposal request_id already used with different content')
                return self._metadata(old) | {'created': False}
            project, text = self.editor.project(args.project_id, args.revision, db=db)
            evidence_snapshots = self._evidence(args.evidence)
            proposal = args.model_dump(exclude_none=True)
            base = dict(project_id=project['id'], revision=project['revision'], sha256=digest(text),
                        bus=project['definition']['bus'], title=project['definition']['title'])
            backup_ref, preview = None, None
            if args.kind == 'dashboard':
                baseline = {}
                if args.base_backup_id:
                    backup = self._backup(db, args.base_backup_id)
                    baseline = json.loads(backup['document'].lstrip('\ufeff'))
                    backup_ref = {'id': backup['id'], 'sha256': backup['sha256']}
                validation = validate_dashboard(self.editor, args)
                if not validation['valid']:
                    raise ValueError('Invalid dashboard proposal: ' + '; '.join(validation['errors'][:3]))
                preview = preview_dashboard(self.editor, args)
                diff = _diff(baseline, args.document, args.kind)
            else:
                candidate, canonical, messages = _dbc_candidate(project, text, args.messages, args.title)
                proposal['messages'] = [m.model_dump() for m in messages]
                validation = dict(valid=True, errors=[], warnings=['Candidate signal meanings require human vehicle validation. No shared DBC has been changed.'],
                                  candidate_sha256=digest(canonical), message_count=len(candidate.messages),
                                  signal_count=sum(len(m.signals) for m in candidate.messages))
                diff = _diff(project['definition'], candidate.model_dump(), args.kind)
            review = dict(proposal=proposal, base=base, base_backup=backup_ref,
                          validation=validation, preview=preview, diff=diff,
                          evidence_snapshots=evidence_snapshots)
            body = encoded(review)
            if len(body.encode('utf-8')) > MAX_STORED:
                raise ValueError('Prepared proposal exceeds bounded review size; reduce payload')
            identity, created = uuid.uuid4().hex, timestamp()
            review_value = dict(id=identity, request_id=args.request_id, title=args.title, kind=args.kind,
                                project_id=args.project_id, revision=args.revision, status='pending',
                                created_at=created, sha256=digest(body), request_sha256=request_hash,
                                decision_receipt=None, **review)
            # Mirror actual MCP's duplicated text+structuredContent envelope. The
            # default json.dumps spacing in content text matters for large arrays.
            envelope = dict(jsonrpc='2.0', id=None, result=dict(
                content=[dict(type='text', text=json.dumps(review_value, ensure_ascii=False, allow_nan=False))],
                structuredContent=review_value, isError=False))
            if len(encoded(envelope).encode('utf-8')) > MAX_REVIEW_ENVELOPE:
                raise ValueError('Proposal review exceeds complete MCP response budget; reduce payload')
            db.execute('''INSERT INTO mcp_proposals
                (id,owner_id,request_id,request_digest,title,kind,project_id,revision,body,digest,created_at)
                VALUES (?,?,?,?,?,?,?,?,?,?,?)''',
                (identity, owner, args.request_id, request_hash, args.title, args.kind, args.project_id,
                 args.revision, body, digest(body), created))
            return self._metadata(self._row(db, identity, owner)) | {'created': True}

    def decide(self, proposal_id, accepted):
        """Admin-only caller; never exposed as an MCP tool or implicit apply."""
        proposal_id = ReadProposal(proposal_id=proposal_id).proposal_id
        if type(accepted) is not bool:
            raise ValueError('Decision must be boolean')
        owner, status = _owner(), 'accepted' if accepted else 'rejected'
        with self.editor.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            row = self._row(db, proposal_id, owner)
            if row['status'] != 'pending':
                if row['status'] != status:
                    raise Conflict('Proposal already has a conflicting decision')
                return json.loads(row['decision_receipt'])
            body = json.loads(row['body'])
            receipt = dict(proposal_id=proposal_id, status=status, decided_at=timestamp())
            if accepted:
                proposal = body['proposal']
                project, text = self.editor.project(row['project_id'], row['revision'], db=db)
                if digest(text) != body['base']['sha256']:
                    raise Conflict('Pinned DBC baseline fingerprint changed')
                if row['kind'] == 'dashboard':
                    device = BackupTools._device(db)
                    if device is None:
                        raise ValueError('Dashboard acceptance requires an attributable paired account')
                    document = encoded(proposal['document'])
                    sections = document_sections(document)
                    backup_id = str(uuid.uuid4())
                    db.execute('INSERT INTO dashboard_backups VALUES (?,?,?,?,?,?,?,?)',
                        (device, backup_id, row['title'], receipt['decided_at'], len(document.encode('utf-8')),
                         digest(document), encoded(sections), document))
                    receipt.update(backup_id=backup_id, sha256=digest(document),
                                   artifact='dashboard_backup', android_replaced=False)
                else:
                    candidate, canonical, _ = _dbc_candidate(project, text,
                        [Message.model_validate(m) for m in proposal['messages']], row['title'])
                    fork_id = uuid.uuid4().hex
                    # Do not call EditorStore.save: its nested BEGIN would break atomicity.
                    db.execute('INSERT INTO dbc_revisions VALUES (?,?,?,?,?)',
                               (fork_id, 1, encoded(candidate.model_dump()), canonical, receipt['decided_at']))
                    receipt.update(project_id=fork_id, revision=1, sha256=digest(canonical), artifact='dbc_fork')
            db.execute('UPDATE mcp_proposals SET status=?,decision_receipt=? WHERE id=? AND owner_id=?',
                       (status, encoded(receipt), proposal_id, owner))
            return receipt


class ProposalTools:
    MUTATING_TOOLS = {'submit_proposal'}
    TOOLS = {
        'list_proposals': (ListProposals, 'List only this account\'s saved AI proposals; pending/accepted/rejected status and exact pagination. Never applies a proposal.'),
        'read_proposal': (ReadProposal, 'Read this account\'s complete bounded immutable proposal, pinned baseline fingerprints, evidence, validation/representative preview, bounded diff and decision receipt.'),
        'submit_proposal': (SubmitProposal, 'Save a bounded pending dashboard or DBC proposal for human admin review; included for every authenticated account connection. Canonical request UUID is idempotent. Exact pinned DBC revision; optional account-owned backup/evidence. No CAN writes, shared DBC edits, Android replacement or implicit acceptance.'),
    }

    def __init__(self, editor):
        self.proposals = ProposalStore(editor)

    def list_proposals(self, args):
        return self.proposals.list(args.offset, args.limit, args.status)

    def read_proposal(self, args):
        return self.proposals.read(args.proposal_id)

    def submit_proposal(self, args):
        return self.proposals.submit(args)
