"""Synthetic proposals never replace the source project or Android dashboard."""
import copy
import hashlib
import json
import uuid

import pytest

from app.can_dumps import parse_dump
from app.dashboard_backups import dashboard_backup_router
from app.dbc_service import import_dbc
from app.editor_store import EditorStore
from app.ownership import account_scope
from app.pairing import Pairing
from app.store import Conflict, Store


DBC = '''VERSION ""
NS_ :
BS_:
BU_: Node
BO_ 256 Sample: 2 Node
 SG_ Value : 0|8@1+ (1,0) [0|255] "u" Node
 SG_ Other : 8|8@1+ (1,0) [0|255] "" Node
'''
OWNER = 'a' * 32
FOREIGN = 'b' * 32


@pytest.fixture
def setup(tmp_path):
    from app.mcp_proposals import ProposalStore, ProposalTools
    store = Store(tmp_path)
    editor = EditorStore(store)
    Pairing(store)
    dashboard_backup_router(store)
    with store.connection() as db:
        for owner, device in [(OWNER, 'synthetic-a'), (FOREIGN, 'synthetic-b')]:
            db.execute('INSERT INTO paired_accounts VALUES (?,?,?,?,?)', (owner, device, device, '{}', 'now'))
    definition, text = import_dbc(DBC, 'Synthetic baseline', 'Confort')
    definition.messages[0].signals[1].confidence = 'confirmed'
    project = editor.save(definition.model_dump(), text)
    return editor, ProposalStore(editor), ProposalTools(editor), project


def request(project, kind='dbc', **extra):
    result = dict(request_id=str(uuid.uuid4()), title='Synthetic proposal', rationale='Synthetic reason',
                  kind=kind, project_id=project['id'], revision=1)
    if kind == 'dbc':
        message = copy.deepcopy(project['definition']['messages'][0])
        message['signals'][0].update(scale=2.0, confidence='confirmed')
        result['messages'] = [message]
    else:
        result['document'] = dict(format='CANorama.dashboard', version=1, columns=8, rows=5,
                                 widgets=[], overlays=[])
    return result | extra


def submit(tools, body, owner=OWNER):
    args = tools.TOOLS['submit_proposal'][0].model_validate(body)
    with account_scope(owner):
        return tools.submit_proposal(args)


def test_dbc_proposal_cannot_create_a_fork_above_the_readable_dbc_limit(setup):
    from app.dbc_service import load_dbc
    editor, proposals, tools, _ = setup
    source = 'VERSION ""\nNS_ :\nBS_:\nBU_: Node\n'
    for identity in range(1, 246):
        source += f'BO_ {identity} Base{identity}: 1 Node\n SG_ Value : 0|8@1+ (1,0) [0|255] "" Node\n'
    for identity in range(1, 246):
        source += f'CM_ BO_ {identity} "' + 'x' * 4000 + '";\n'
    definition, text = import_dbc(source, 'Near limit baseline', 'Confort')
    load_dbc(text)
    project = editor.save(definition.model_dump(), text)
    messages = []
    for identity in range(1000, 1025):
        message = copy.deepcopy(project['definition']['messages'][0])
        message.update(frame_id=identity, name=f'Extra{identity}', original_name=None, comment='y' * 3000)
        messages.append(message)
    with pytest.raises(ValueError, match='1 MiB|1MiB'):
        submit(tools, request(project, messages=messages))
    with account_scope(OWNER):
        assert proposals.list()['total'] == 0


def snapshot(editor, owner=OWNER):
    text = json.dumps(dict(format='CANorama.dashboard', version=1, columns=8, rows=5, widgets=[], overlays=[]))
    identity = str(uuid.uuid4())
    device = 'synthetic-a' if owner == OWNER else 'synthetic-b'
    with editor.store.connection() as db:
        db.execute('INSERT INTO dashboard_backups VALUES (?,?,?,?,?,?,?,?)',
                   (device, identity, 'Before', 'now', len(text.encode()), hashlib.sha256(text.encode()).hexdigest(),
                    '["pages","overlays"]', text))
    return identity


def test_submission_replay_restart_and_owner_isolation(setup):
    from app.mcp_proposals import ProposalStore
    editor, proposals, tools, project = setup
    body = request(project)
    first = submit(tools, body)
    again = submit(tools, body)
    assert first['id'] == again['id'] and first['created'] and not again['created']
    with pytest.raises(Conflict):
        submit(tools, body | {'rationale': 'Changed'})
    with account_scope(OWNER):
        saved = ProposalStore(editor).read(first['id'])
        assert saved['status'] == 'pending'
        assert saved['proposal']['rationale'] == 'Synthetic reason'
        assert proposals.list()['total'] == 1
    with account_scope(FOREIGN):
        assert proposals.list()['total'] == 0
        with pytest.raises(KeyError):
            proposals.read(first['id'])
    with pytest.raises(ValueError, match='account'):
        proposals.read(first['id'])


def test_dbc_accept_forks_atomically_without_baseline_overwrite(setup):
    editor, proposals, tools, project = setup
    first = submit(tools, request(project))
    with account_scope(OWNER):
        receipt = proposals.decide(first['id'], True)
        assert proposals.decide(first['id'], True) == receipt
        with pytest.raises(Conflict):
            proposals.decide(first['id'], False)
        saved = proposals.read(first['id'])
    fork, text = editor.project(receipt['project_id'], 1)
    assert fork['id'] != project['id'] and fork['revision'] == 1
    assert fork['definition']['messages'][0]['signals'][0]['confidence'] == 'candidate'
    assert fork['definition']['messages'][0]['signals'][1]['confidence'] == 'confirmed'
    assert editor.project(project['id'], 1)[0] == project
    assert saved['status'] == 'accepted'
    assert saved['decision_receipt'] == receipt


def test_dashboard_accept_creates_only_owned_immutable_backup(setup):
    editor, proposals, tools, project = setup
    base = snapshot(editor)
    body = request(project, 'dashboard', base_backup_id=base)
    first = submit(tools, body)
    with account_scope(OWNER):
        saved = proposals.read(first['id'])
        assert saved['validation']['valid']
        assert saved['preview']['representative']
        receipt = proposals.decide(first['id'], True)
        assert proposals.decide(first['id'], True) == receipt
    with editor.store.connection() as db:
        rows = db.execute('SELECT * FROM dashboard_backups ORDER BY created_at').fetchall()
    assert len(rows) == 2
    artifact = next(row for row in rows if row['id'] == receipt['backup_id'])
    assert artifact['device_id'] == 'synthetic-a'
    assert json.loads(artifact['document']) == body['document']
    assert next(row for row in rows if row['id'] == base)['name'] == 'Before'


def test_foreign_backup_and_evidence_are_rejected_before_storing(setup):
    editor, proposals, tools, project = setup
    foreign_backup = snapshot(editor, FOREIGN)
    with pytest.raises(KeyError):
        submit(tools, request(project, 'dashboard', base_backup_id=foreign_backup))
    text = '(0.0) Confort 100#00\n'
    with account_scope(FOREIGN):
        identity = editor.import_dump('synthetic.log', text, parse_dump(text), 'simulation')['id']
    with pytest.raises(KeyError):
        submit(tools, request(project, evidence=[dict(dump_id=identity, channel='Confort', indices=[0])]))
    with account_scope(OWNER):
        assert proposals.list()['total'] == 0


def test_evidence_indices_and_identity_must_actually_match(setup):
    editor, _, tools, project = setup
    text = '(0.0) Confort 100#00\n'
    with account_scope(OWNER):
        identity = editor.import_dump('synthetic.log', text, parse_dump(text), 'simulation')['id']
    for evidence in [dict(dump_id=identity, channel='Other', indices=[0]),
                     dict(dump_id=identity, channel='Confort', indices=[1]),
                     dict(dump_id=identity, channel='Confort', indices=[0], frame_id=257, extended=False)]:
        with pytest.raises(ValueError):
            submit(tools, request(project, evidence=[evidence]))


def test_accept_failure_rolls_back_artifact_and_status(setup):
    editor, proposals, tools, project = setup
    first = submit(tools, request(project))
    with editor.store.connection() as db:
        before = db.execute('SELECT COUNT(*) FROM dbc_revisions').fetchone()[0]
        db.execute("""CREATE TRIGGER reject_accept BEFORE UPDATE ON mcp_proposals
            BEGIN SELECT RAISE(ABORT, 'synthetic storage failure'); END""")
    import sqlite3
    with account_scope(OWNER):
        with pytest.raises(sqlite3.IntegrityError, match='synthetic storage failure'):
            proposals.decide(first['id'], True)
        assert proposals.read(first['id'])['status'] == 'pending'
    with editor.store.connection() as db:
        assert db.execute('SELECT COUNT(*) FROM dbc_revisions').fetchone()[0] == before


def test_rejection_persists_without_artifact_and_unscoped_proposal_is_rejected(setup):
    editor, proposals, tools, project = setup
    first = submit(tools, request(project))
    with account_scope(OWNER):
        receipt = proposals.decide(first['id'], False)
        assert proposals.decide(first['id'], False) == receipt
        assert proposals.read(first['id'])['status'] == 'rejected'
    with pytest.raises(ValueError, match='explicit account'):
        submit(tools, request(project, 'dashboard'), owner='')


def test_evidence_total_scan_budget_fails_without_partial_proposal(setup, monkeypatch):
    import app.mcp_proposals as module
    editor, proposals, tools, project = setup
    text = '(0.0) Confort 100#00\n(0.1) Confort 100#01\n'
    with account_scope(OWNER):
        captures = [editor.import_dump('synthetic.log', text, parse_dump(text), 'simulation')['id'] for _ in range(2)]
    monkeypatch.setattr(module, 'MAX_EVIDENCE_RECORDS', 3, raising=False)
    with pytest.raises(ValueError, match='Evidence scan'):
        submit(tools, request(project, evidence=[dict(dump_id=identity, channel='Confort', indices=[0]) for identity in captures]))
    with account_scope(OWNER):
        assert proposals.list()['total'] == 0


def test_dbc_fork_preserves_unmentioned_message_and_unknown_attributes(setup):
    editor, proposals, tools, _ = setup
    text = DBC + '''BO_ 257 Untouched: 1 Node
 SG_ Flag : 0|1@1+ (1,0) [0|1] "" Node
BA_DEF_ BO_ "SyntheticAttribute" INT 0 255;
BA_ "SyntheticAttribute" BO_ 257 42;
'''
    definition, text = import_dbc(text, 'Attributes synthetic', 'Confort')
    project = editor.save(definition.model_dump(), text)
    first = submit(tools, request(project))
    with account_scope(OWNER):
        before = proposals.read(first['id'])
        receipt = proposals.decide(first['id'], True)
    fork, fork_text = editor.project(receipt['project_id'], 1)
    assert fork['definition']['messages'][1] == project['definition']['messages'][1]
    assert 'BA_ "SyntheticAttribute" BO_ 257 42;' in fork_text
    assert receipt['sha256'] == before['validation']['candidate_sha256']


def test_proposals_validate_payload_caps_and_never_accept_owner_override(setup):
    from pydantic import ValidationError
    _, _, tools, project = setup
    model = tools.TOOLS['submit_proposal'][0]
    for fields in [dict(owner_id=FOREIGN), dict(revision=None), dict(request_id=str(uuid.uuid4()).upper()),
                   dict(document={}), dict(messages=[]), dict(evidence=[{'dump_id': 'a'*32, 'channel': 'Confort', 'indices': list(range(9))}])]:
        with pytest.raises(ValidationError):
            model.model_validate(request(project) | fields)
    with pytest.raises(ValidationError, match='128 KiB'):
        model.model_validate(request(project, 'dashboard', document=dict(format='CANorama.dashboard', version=1,
            columns=8, rows=5, widgets=[], overlays=[], unknown='x' * (128*1024))))


def test_rejected_dashboard_creates_no_backup_and_foreign_cannot_decide(setup):
    editor, proposals, tools, project = setup
    first = submit(tools, request(project, 'dashboard'))
    with account_scope(FOREIGN):
        with pytest.raises(KeyError):
            proposals.decide(first['id'], True)
    with account_scope(OWNER):
        proposals.decide(first['id'], False)
    with editor.store.connection() as db:
        assert db.execute('SELECT COUNT(*) FROM dashboard_backups').fetchone()[0] == 0


def test_invalid_dashboard_is_not_saved(setup):
    _, proposals, tools, project = setup
    bad = request(project, 'dashboard')
    bad['document']['widgets'] = [dict(id='x', type='digital', x=0, y=0)]
    with pytest.raises(ValueError, match='Invalid dashboard proposal'):
        submit(tools, bad)
    with account_scope(OWNER):
        assert proposals.list()['total'] == 0


def test_admin_accept_failure_rolls_back_dashboard_backup(setup):
    import sqlite3
    editor, proposals, tools, project = setup
    first = submit(tools, request(project, 'dashboard'))
    with editor.store.connection() as db:
        db.execute("""CREATE TRIGGER reject_accept BEFORE UPDATE ON mcp_proposals
            BEGIN SELECT RAISE(ABORT, 'synthetic storage failure'); END""")
    with account_scope(OWNER):
        with pytest.raises(sqlite3.IntegrityError):
            proposals.decide(first['id'], True)
        assert proposals.read(first['id'])['status'] == 'pending'
    with editor.store.connection() as db:
        assert db.execute('SELECT COUNT(*) FROM dashboard_backups').fetchone()[0] == 0


def test_evidence_has_snapshot_digest_not_a_claim_of_live_capture_immutability(setup):
    editor, proposals, tools, project = setup
    text = '(0.0) Confort 100#00\n'
    with account_scope(OWNER):
        identity = editor.import_dump('synthetic.log', text, parse_dump(text), 'simulation')['id']
    first = submit(tools, request(project, evidence=[dict(dump_id=identity, channel='Confort', indices=[0])]))
    with account_scope(OWNER):
        saved = proposals.read(first['id'])
    evidence = saved['evidence_snapshots'][0]
    assert evidence['dump_id'] == identity and len(evidence['sha256']) == 64
    assert evidence['record_count'] == 1
    assert 'submission' in evidence['scope']


def test_quote_heavy_complete_read_fits_actual_mcp_envelope(setup):
    from fastapi.responses import JSONResponse
    editor, proposals, tools, project = setup
    body = request(project, 'dashboard')
    body['document']['opaque'] = ['"\\' * 100 for _ in range(250)]
    first = submit(tools, body)
    with account_scope(OWNER):
        read = proposals.read(first['id'])
    reply = JSONResponse({'jsonrpc': '2.0', 'id': 1, 'result': {
        'content': [{'type': 'text', 'text': json.dumps(read, ensure_ascii=False, allow_nan=False)}],
        'structuredContent': read, 'isError': False}})
    assert len(reply.body) < 1024*1024
    assert read['proposal']['document'] == body['document']


def test_diff_counts_all_changes_but_bounds_review_and_full_payload_is_readable(setup):
    _, proposals, tools, project = setup
    messages = []
    for i in range(32):
        message = copy.deepcopy(project['definition']['messages'][0])
        message.update(name=f'Added{i}', frame_id=300+i, length=3)
        message['signals'].append(dict(name='Extra', start=16, length=8, confidence='confirmed'))
        messages.append(message)
    first = submit(tools, request(project, messages=messages))
    with account_scope(OWNER):
        read = proposals.read(first['id'])
    assert read['diff']['counts']['messages'] == {'before': 1, 'after': 33}
    assert read['diff']['counts']['signals'] == {'before': 2, 'after': 98}
    assert read['diff']['change_total'] > 100
    assert len(read['diff']['changes']) == 100 and read['diff']['changes_truncated']
    assert len(read['proposal']['messages']) == 32
    assert all(s['confidence'] == 'candidate' for m in read['proposal']['messages'] for s in m['signals'])


def test_complete_review_budget_rejects_before_persisting(setup, monkeypatch):
    import app.mcp_proposals as module
    _, proposals, tools, project = setup
    monkeypatch.setattr(module, 'MAX_REVIEW_ENVELOPE', 1000)
    with pytest.raises(ValueError, match='complete MCP response budget'):
        submit(tools, request(project))
    with account_scope(OWNER):
        assert proposals.list()['total'] == 0


def test_dashboard_accept_and_receipt_survive_actual_editor_restart(setup):
    from app.mcp_proposals import ProposalStore
    editor, proposals, tools, project = setup
    first = submit(tools, request(project, 'dashboard'))
    with account_scope(OWNER):
        receipt = proposals.decide(first['id'], True)
    reopened = EditorStore(Store(editor.store.root))
    with account_scope(OWNER):
        assert ProposalStore(reopened).decide(first['id'], True) == receipt
        assert ProposalStore(reopened).read(first['id'])['status'] == 'accepted'
