"""Coverage is evidence over selected snapshots, never proof of absence/meaning."""
import hashlib
import importlib.util
import json

import pytest
from pydantic import ValidationError

from app.can_dumps import parse_dump
from app.dbc_service import import_dbc
from app.editor_store import EditorStore
from app.ownership import account_scope
from app.store import Store

DBC = '''VERSION ""
NS_ :
BS_:
BU_: Node
BO_ 256 Multiplex: 2 Node
 SG_ Mux M : 0|4@1+ (1,0) [0|15] "" Node
 SG_ BranchA m0 : 8|8@1+ (1,0) [0|255] "" Node
 SG_ BranchB m1 : 8|8@1+ (1,0) [0|255] "" Node
BO_ 257 Never: 1 Node
 SG_ Unseen : 0|8@1+ (1,0) [0|255] "" Node
'''


def test_coverage_extension_exists():
    assert importlib.util.find_spec('app.mcp_coverage') is not None, 'DBC coverage extension missing'


@pytest.fixture
def setup(tmp_path):
    from app.mcp_coverage import CoverageTools
    editor = EditorStore(Store(tmp_path))
    definition, text = import_dbc(DBC, 'Synthetic coverage', 'Confort')
    data = definition.model_dump()
    data['confidence'] = 'candidate'
    by_name = {s['name']: s for m in data['messages'] for s in m['signals']}
    by_name['Mux']['confidence'] = 'confirmed'
    by_name['BranchA'].update(confidence='candidate', source='Synthetic hypothesis')
    by_name['BranchB']['confidence'] = 'corroborated'
    project = editor.save(data, text)
    return editor, CoverageTools(editor), project


def capture(editor, rows, owner='analyst', identity=None):
    text = 'session,horodatage_ms,bus,type,donnees\n' + '\n'.join(rows)
    with account_scope(owner):
        return editor.import_dump('synthetic.csv', text, parse_dump(text), 'simulation', identity=identity)['id']


def call(tools, project, ids, **kwargs):
    args = tools.TOOLS['dbc_coverage'][0].model_validate({
        'project_id': project['id'], 'revision': project['revision'], 'channel': 'Confort',
        'dump_ids': ids, **kwargs})
    with account_scope('analyst'):
        result = tools.dbc_coverage(args)
    json.dumps(result, allow_nan=False)
    return result


def baseline(editor):
    return capture(editor, [
        'a,0,Confort,frame,0x100 · 2 · 00 0A',
        'a,1,Confort,frame,0x100 · 2 · 01 14',
        'a,2,Confort,frame,0x100 · 1 · 00',
        'a,3,Confort,frame,0x100 · 2 · 02 00',  # unknown mux selector: decode error
        'a,4,Confort,frame,0x555 · 1 · FF',
        'a,5,Confort,frame,0x555 · 2 · FF 00',
        'a,6,Chargeur CD,frame,0x100 · 2 · 00 00',
        'a,7,Confort,marker,synthetic marker',
    ])


def test_full_message_unknown_and_wrong_dlc_counts_are_separate(setup):
    editor, tools, project = setup
    identity = baseline(editor)
    result = call(tools, project, [identity])
    summary = result['summary']
    assert summary['selected_frames'] == 6
    assert summary['known_frames'] == 4 and summary['unknown_frames'] == 2
    assert summary['known_messages_observed'] == 1 and summary['known_messages_unobserved'] == 1
    assert summary['unknown_signatures'] == 1 and summary['dlc_mismatch_signatures'] == 1
    messages = {m['name']: m for m in result['items']}
    assert messages['Multiplex']['observed_frames'] == 4
    assert messages['Multiplex']['dlc_mismatch_frames'] == 1
    assert messages['Multiplex']['decoded_frames'] == 2
    assert messages['Multiplex']['decode_error_frames'] == 1
    assert messages['Never']['observed_frames'] == 0
    unknown = call(tools, project, [identity], section='unknown')['items'][0]
    assert unknown['frame_id'] == 0x555 and unknown['extended'] is False
    assert unknown['observed_dlcs'] == [{'dlc': 1, 'frames': 1}, {'dlc': 2, 'frames': 1}]
    mismatch = call(tools, project, [identity], section='dlc_mismatches')['items'][0]
    assert mismatch['actual_dlc'] == 1 and mismatch['expected_dlc'] == 2


def test_all_signals_distinguish_inactive_mux_decode_error_and_never_observed(setup):
    editor, tools, project = setup
    identity = baseline(editor)
    result = call(tools, project, [identity], section='signals')
    signals = {s['name']: s for s in result['items']}
    assert signals['Mux']['decoded_count'] == 2
    assert signals['BranchA']['decoded_count'] == 1
    assert signals['BranchA']['inactive_mux_frames'] == 1
    assert signals['BranchB']['decoded_count'] == 1
    assert signals['BranchB']['inactive_mux_frames'] == 1
    assert signals['BranchA']['decode_error_frames'] == 1
    assert signals['BranchA']['dlc_mismatch_frames'] == 1
    assert signals['Unseen']['decoded_count'] == signals['Unseen']['observed_message_frames'] == 0
    candidates = call(tools, project, [identity], section='candidates')['items']
    assert {s['name'] for s in candidates} == {'BranchA', 'Unseen'}
    branch = next(s for s in candidates if s['name'] == 'BranchA')
    assert branch['confidence'] == 'candidate' and branch['source'] == 'Synthetic hypothesis'
    assert result['dbc']['confidence'] == 'candidate'
    assert 'not' in result['interpretation'].lower()


def test_multiple_snapshots_sessions_windows_and_evidence_identity(setup):
    editor, tools, project = setup
    first = capture(editor, ['a,0,Confort,frame,0x100 · 2 · 00 01',
                             'b,0,Confort,frame,0x100 · 2 · 00 02'])
    second = capture(editor, ['a,1,Confort,frame,0x100 · 2 · 00 03',
                              'a,2,Confort,frame,0x100 · 2 · 00 04'])
    result = call(tools, project, [first, second], section='signals', session='a', start_ms=0., end_ms=1.)
    branch = next(s for s in result['items'] if s['name'] == 'BranchA')
    assert branch['decoded_count'] == 2
    assert {(e['dump_id'], e['index']) for e in branch['evidence']} == {(first, 0), (second, 0)}
    assert all(e['session'] == 'a' for e in branch['evidence'])
    assert {s['dump_id'] for s in result['snapshots']} == {first, second}
    assert all(s['source'] == 'simulation' and len(s['sha256']) == 64 for s in result['snapshots'])
    assert result['dbc']['sha256'] == hashlib.sha256(editor.project(project['id'], 1)[1].encode()).hexdigest()


def test_pagination_all_sections_and_evidence_cap_do_not_sample_counts(setup):
    editor, tools, project = setup
    identity = capture(editor, [f'a,{n},Confort,frame,0x100 · 2 · 00 01' for n in range(12)])
    first = call(tools, project, [identity], section='signals', limit=1)
    second = call(tools, project, [identity], section='signals', limit=1, offset=first['next_offset'])
    assert first['total'] == second['total'] == 4
    assert first['summary'] == second['summary']
    branch = call(tools, project, [identity], section='signals')['items'][1]
    assert branch['name'] == 'BranchA' and branch['decoded_count'] == 12
    assert len(branch['evidence']) == 8 and branch['evidence_total'] == 12 and branch['evidence_truncated']
    assert first['sampling']['sampled'] is False


def test_standard_extended_id_and_channel_aliases_are_never_conflated(setup):
    editor, tools, project = setup
    text = '(0.0) Confort 00000100#0001\n(0.1) LSCONF 100#0002\n'
    with account_scope('analyst'):
        identity = editor.import_dump('synthetic.log', text, parse_dump(text), 'simulation')['id']
    result = call(tools, project, [identity], section='unknown')
    assert result['summary']['selected_frames'] == 1
    assert result['summary']['known_messages_observed'] == 0
    assert result['items'][0]['frame_id'] == 256 and result['items'][0]['extended'] is True
    with pytest.raises(ValueError, match='bus|channel'):
        call(tools, project, [identity], channel='LSCONF')


def test_all_owners_are_verified_before_any_file_read(setup, monkeypatch):
    editor, tools, project = setup
    own = baseline(editor)
    other = capture(editor, ['a,0,Confort,frame,0x100 · 2 · 00 FF'], owner='other')
    original = editor.dump
    files = []

    def checked(identity, rows=False):
        if rows:
            files.append(identity)
        return original(identity, rows)

    monkeypatch.setattr(editor, 'dump', checked)
    with pytest.raises(KeyError):
        call(tools, project, [own, other])
    assert files == []
    model = tools.TOOLS['dbc_coverage'][0]
    args = model.model_validate(dict(project_id=project['id'], revision=1, channel='Confort', dump_ids=[own]))
    with pytest.raises(ValueError, match='scope'):
        tools.dbc_coverage(args)


@pytest.mark.parametrize('args', [{'dump_ids': []}, {'dump_ids': ['a' * 32] * 2}, {'revision': None},
    {'limit': 101}, {'limit': True}, {'offset': -1}, {'start_ms': 2., 'end_ms': 1.},
    {'channel': 'Confort', 'device_id': 'other'}, {'section': 'everything'}])
def test_strict_validated_unique_pinned_inputs(setup, args):
    editor, tools, project = setup
    with pytest.raises(ValidationError):
        call(tools, project, ['a' * 32], **args) if 'dump_ids' not in args else call(
            tools, project, args['dump_ids'], **{k: v for k, v in args.items() if k != 'dump_ids'})


def test_snapshot_digest_changes_when_growing_capture_is_replaced(setup):
    editor, tools, project = setup
    identity = capture(editor, ['a,0,Confort,frame,0x100 · 2 · 00 01'])
    first = call(tools, project, [identity])
    capture(editor, ['a,0,Confort,frame,0x100 · 2 · 00 01',
                     'a,1,Confort,frame,0x100 · 2 · 00 02'], identity=identity)
    second = call(tools, project, [identity])
    assert first['snapshots'][0]['sha256'] != second['snapshots'][0]['sha256']
    assert first['snapshots'][0]['frame_count'] == 1 and second['snapshots'][0]['frame_count'] == 2


def test_snapshot_carries_partial_upload_warnings_and_metadata_changes_hash(setup):
    editor, tools, project = setup
    identity = baseline(editor)
    def metadata(complete):
        with editor.store.connection() as db:
            value = json.loads(db.execute('SELECT metadata FROM editor_dumps WHERE id=?', (identity,)).fetchone()[0])
            value['origin'] = {'complete': complete, 'received_chunks': 1 if not complete else 3, 'chunk_count': 3}
            value['warnings'] = ['Synthetic incomplete upload'] if not complete else []
            db.execute('UPDATE editor_dumps SET metadata=? WHERE id=?', (json.dumps(value), identity))
    metadata(False)
    before = call(tools, project, [identity])['snapshots'][0]
    assert before['origin']['complete'] is False and before['origin']['received_chunks'] == 1
    assert before['warnings'] == ['Synthetic incomplete upload']
    metadata(True)
    after = call(tools, project, [identity])['snapshots'][0]
    assert before['sha256'] != after['sha256']


def test_explicit_bounds_fail_instead_of_sampling(setup, monkeypatch):
    import app.mcp_coverage as module
    editor, tools, project = setup
    identity = baseline(editor)
    monkeypatch.setattr(module, 'MAX_TOTAL_RECORDS', 2)
    with pytest.raises(ValueError, match='records'):
        call(tools, project, [identity])


def test_nonfinite_decoded_values_are_not_successful_numeric_coverage(setup, monkeypatch):
    import app.mcp_coverage as module
    editor, tools, project = setup
    identity = capture(editor, ['a,0,Confort,frame,0x100 · 2 · 00 01'])
    monkeypatch.setattr(module, 'decode_frame', lambda *args: ({'Mux': 0, 'BranchA': None}, {}))
    signals = call(tools, project, [identity], section='signals')['items']
    branch = next(s for s in signals if s['name'] == 'BranchA')
    assert branch['decoded_count'] == 0 and branch['nonfinite_or_unavailable_frames'] == 1
    assert branch['inactive_mux_frames'] == 0


@pytest.mark.parametrize('section', ['messages', 'signals', 'unknown', 'dlc_mismatches', 'candidates'])
def test_each_section_can_be_exhaustively_paged_independently(setup, section):
    editor, tools, project = setup
    identity = baseline(editor)
    full = call(tools, project, [identity], section=section)
    items, offset = [], 0
    while True:
        result = call(tools, project, [identity], section=section, limit=1, offset=offset)
        assert result['summary'] == full['summary'] and result['snapshots'] == full['snapshots']
        assert len(result['items']) <= 1
        items.extend(result['items'])
        if result['next_offset'] is None:
            break
        offset = result['next_offset']
    assert items == full['items'] and len(items) == full['total']


def test_zero_selected_data_keeps_unobserved_definitions_without_asserting_absence(setup):
    editor, tools, project = setup
    identity = baseline(editor)
    result = call(tools, project, [identity], section='signals', start_ms=1000.)
    assert result['summary']['selected_frames'] == 0
    assert result['summary']['signals_without_decoded_samples'] == 4
    assert result['summary']['known_messages_unobserved'] == 2
    assert len(result['items']) == 4 and all(s['decoded_count'] == 0 for s in result['items'])
    assert 'unobserved does not establish absence' in result['interpretation']


def test_signal_work_cap_is_an_explicit_failure_without_partial_result(setup, monkeypatch):
    import app.mcp_coverage as module
    editor, tools, project = setup
    identity = baseline(editor)
    monkeypatch.setattr(module, 'MAX_SIGNAL_EVALUATIONS', 1)
    with pytest.raises(ValueError, match='work bound'):
        call(tools, project, [identity])
