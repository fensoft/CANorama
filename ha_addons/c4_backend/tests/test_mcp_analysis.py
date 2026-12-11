"""Synthetic capture evidence for read-only MCP analytics."""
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
BO_ 256 Sample: 2 Node
 SG_ Value : 0|8@1+ (2,1) [0|511] "u" Node
 SG_ Other : 8|8@1+ (1,0) [0|255] "" Node
'''


@pytest.fixture
def setup(tmp_path):
    from app.mcp_analysis import AnalysisTools
    editor = EditorStore(Store(tmp_path))
    definition, text = import_dbc(DBC, 'Synthetic', 'Confort')
    project = editor.save(definition.model_dump(), text)
    return editor, AnalysisTools(editor), project


def capture(editor, rows):
    text = 'session,horodatage_ms,bus,type,donnees\n' + '\n'.join(rows)
    with account_scope('analyst'):
        return editor.import_dump('synthetic.csv', text, parse_dump(text), 'simulation')['id']


def raw(frame_id=256, **kwargs):
    return dict(kind='byte', channel='Confort', frame_id=frame_id, extended=False,
                byte_index=0, **kwargs)


def invoke(tools, name, dump_id, selectors, **kwargs):
    args = tools.TOOLS[name][0].model_validate(dict(dump_id=dump_id, selectors=selectors, **kwargs))
    with account_scope('analyst'):
        result = getattr(tools, name)(args)
    json.dumps(result, allow_nan=False)
    return result


def test_full_decoded_statistics_exclude_wrong_dlc_and_format(setup):
    editor, tools, project = setup
    identity = capture(editor, [f'a,{i * 10},Confort,frame,0x100 · 2 · {v:02X} 00'
                                for i, v in enumerate([0, 1, 2, 3])]
                       + ['a,50,Confort,frame,0x100 · 1 · FF',
                          'a,60,Confort,frame,0x800 · 2 · FF 00'])
    selector = dict(kind='signal', channel='Confort', frame_id=256, extended=False, signal='Value')
    result = invoke(tools, 'signal_statistics', identity, [selector],
                    project_id=project['id'], revision=1)
    stats = result['items'][0]
    assert stats['count'] == 4
    assert (stats['min'], stats['max'], stats['mean'], stats['median']) == (1, 7, 4, 4)
    assert stats['stddev'] == pytest.approx(5 ** .5)
    assert stats['period_ms'] == 10
    assert stats['rejected']['dlc_mismatch'] == 1
    assert stats['evidence_indices'] == [0, 1, 2, 3]
    assert result['sampling']['statistics'] == 'all_matching_samples'
    assert result['dbc']['revision'] == 1


def test_series_pages_have_exact_total_and_no_hidden_sampling(setup):
    editor, tools, _ = setup
    identity = capture(editor, [f'a,{i},Confort,frame,0x100 · 1 · {i:02X}' for i in range(7)])
    result = invoke(tools, 'signal_timeseries', identity, [raw()], offset=2, limit=3)
    assert result['total'] == 7 and result['next_offset'] == 5
    assert [r['value'] for r in result['points']] == [2, 3, 4]
    assert result['sampling']['method'] == 'exact_pagination'


def test_marker_is_selected_by_index_session_and_bus_not_text_or_time(setup):
    editor, tools, _ = setup
    identity = capture(editor, ['a,0,Confort,frame,0x100 · 1 · 01',
                               'a,10,Confort,marker,same',
                               'a,10,Confort,frame,0x100 · 1 · 03',
                               'b,0,Confort,frame,0x100 · 1 · FF',
                               'b,10,Confort,marker,same'])
    result = invoke(tools, 'compare_marker', identity, [raw()], marker_index=1,
                    marker_session='a', marker_channel='Confort', window_ms=20.0)
    item = result['items'][0]
    assert item['before']['mean'] == 1 and item['after']['mean'] == 3
    assert item['mean_delta'] == 2
    with pytest.raises(ValueError, match='marker'):
        invoke(tools, 'compare_marker', identity, [raw()], marker_index=1,
               marker_session='b', marker_channel='Confort', window_ms=20.0)


def test_correlation_one_to_one_tolerance_and_sessions(setup):
    editor, tools, _ = setup
    rows = []
    for session, shift in [('a', 0), ('b', 20)]:
        for i in range(4):
            rows.extend([f'{session},{i * 10},Confort,frame,0x100 · 1 · {i + shift:02X}',
                         f'{session},{i * 10 + 1},Confort,frame,0x101 · 1 · {(i + shift) * 2:02X}'])
    identity = capture(editor, rows)
    result = invoke(tools, 'correlate_channels', identity, [raw(), raw(257)], tolerance_ms=2.0)
    pair = result['pairs'][0]
    assert pair['matched_count'] == 8 and pair['pearson_r'] == pytest.approx(1)
    assert pair['session_count'] == 2
    assert all(abs(p['delta_ms']) <= 2 for p in pair['evidence'])
    result = invoke(tools, 'correlate_channels', identity, [raw(), raw(257)], tolerance_ms=0.0)
    assert result['pairs'][0]['matched_count'] == 0
    assert result['pairs'][0]['pearson_r'] is None


def test_patterns_supply_counter_frozen_and_outlier_evidence(setup):
    editor, tools, _ = setup
    rows = []
    for i, value in enumerate([0, 1, 2, 3, 4, 5]):
        rows.extend([f'a,{i},Confort,frame,0x100 · 1 · {value:02X}',
                     f'a,{i},Confort,frame,0x101 · 1 · 07',
                     f'a,{i},Confort,frame,0x102 · 1 · {100 if i == 5 else 0:02X}'])
    result = invoke(tools, 'detect_signal_patterns', capture(editor, rows), [raw(), raw(257), raw(258)])
    counter, frozen, outlier = result['items']
    assert counter['counter']['candidate'] is True
    assert counter['counter']['matching_steps'] == 5
    assert frozen['frozen']['longest_run_samples'] == 6
    assert frozen['frozen']['candidate'] is True
    assert outlier['outliers']['count'] == 1
    assert outlier['outliers']['evidence_indices'] == [17]
    assert 'hypotheses' in result['interpretation']


def test_analytics_require_scoped_owner_and_reject_wrong_bus(setup):
    editor, tools, project = setup
    identity = capture(editor, ['a,0,Confort,frame,0x100 · 2 · 00 00'])
    model = tools.TOOLS['signal_statistics'][0]
    args = model.model_validate(dict(dump_id=identity, selectors=[raw()]))
    with pytest.raises(ValueError, match='account'):
        tools.signal_statistics(args)
    with account_scope('different'):
        with pytest.raises(KeyError):
            tools.signal_statistics(args)
    with pytest.raises(ValueError, match='channel'):
        invoke(tools, 'signal_statistics', identity,
               [dict(kind='signal', channel='Other', frame_id=256, extended=False, signal='Value')],
               project_id=project['id'], revision=1)


@pytest.mark.parametrize('change', [dict(revision=1), dict(project_id='a' * 32),
                                    dict(start_ms=float('nan')), dict(selectors=[raw()] * 33)])
def test_request_validation_bounds(setup, change):
    _, tools, _ = setup
    with pytest.raises(ValidationError):
        tools.TOOLS['signal_statistics'][0].model_validate(
            dict(dump_id='b' * 32, selectors=[raw()]) | change)


def test_decoded_requires_pinned_dbc(setup):
    _, tools, _ = setup
    with pytest.raises(ValidationError):
        tools.TOOLS['signal_statistics'][0].model_validate(dict(dump_id='b' * 32,
            selectors=[dict(kind='signal', channel='Confort', frame_id=256, extended=False, signal='Value')]))


def test_pattern_evidence_reports_when_counter_proof_is_bounded(setup):
    editor, tools, _ = setup
    identity = capture(editor, [f'a,{i},Confort,frame,0x100 · 1 · {i:02X}' for i in range(20)])
    counter = invoke(tools, 'detect_signal_patterns', identity, [raw()])['items'][0]['counter']
    assert counter['matching_steps'] == 19
    assert len(counter['evidence_pairs']) == 8
    assert counter['evidence_total'] == 19
    assert counter['evidence_truncated'] is True


def test_stats_timing_evidence_never_cross_sessions_or_reverse_time(setup):
    editor, tools, _ = setup
    identity = capture(editor, ['a,100,Confort,frame,0x100 · 1 · 01',
                               'b,0,Confort,frame,0x100 · 1 · 01',
                               'a,90,Confort,frame,0x100 · 1 · 02',
                               'b,10,Confort,frame,0x100 · 1 · 02'])
    item = invoke(tools, 'signal_statistics', identity, [raw()])['items'][0]
    assert item['period_ms'] == 10 and item['period_count'] == 1
    assert item['transitions'] == 2 and item['changes'] == 2


def test_raw_bit_and_absent_byte_are_not_zero_filled(setup):
    editor, tools, _ = setup
    identity = capture(editor, ['a,0,Confort,frame,0x100 · 1 · 80',
                               'a,1,Confort,frame,0x100 · 0 · '])
    selector = raw()
    selector.update(kind='bit', bit_index=7)
    result = invoke(tools, 'signal_timeseries', identity, [selector])
    assert result['total'] == 1
    assert result['points'][0]['value'] == 1
    assert result['selectors'][0]['rejected'] == {'byte_not_present': 1}


def test_patterns_do_not_infer_wrap_and_constant_correlations_are_undefined(setup):
    editor, tools, _ = setup
    rows = []
    for i, value in enumerate([254, 255, 0, 1]):
        rows.extend([f'a,{i},Confort,frame,0x100 · 1 · {value:02X}',
                     f'a,{i},Confort,frame,0x101 · 1 · 00'])
    identity = capture(editor, rows)
    assert invoke(tools, 'detect_signal_patterns', identity, [raw()])['items'][0]['counter']['candidate'] is False
    assert invoke(tools, 'detect_signal_patterns', identity, [raw()], counter_modulus=256)['items'][0]['counter']['candidate'] is True
    assert invoke(tools, 'correlate_channels', identity, [raw(), raw(257)])['pairs'][0]['pearson_r'] is None


def test_no_cross_session_correlation_even_with_identical_timestamps(setup):
    editor, tools, _ = setup
    identity = capture(editor, [f'a,{i},Confort,frame,0x100 · 1 · {i:02X}' for i in range(3)] +
                       [f'b,{i},Confort,frame,0x101 · 1 · {i:02X}' for i in range(3)])
    result = invoke(tools, 'correlate_channels', identity, [raw(), raw(257)], tolerance_ms=100.0)
    assert result['pairs'][0]['matched_count'] == 0


def test_nonfinite_decoded_samples_are_counted_and_extreme_aggregates_remain_json(setup):
    editor, tools, _ = setup
    extreme_dbc = DBC.replace('(2,1)', '(1e308,0)')
    definition, text = import_dbc(extreme_dbc, 'Extreme synthetic', 'Confort')
    project = editor.save(definition.model_dump(), text)
    identity = capture(editor, ['a,0,Confort,frame,0x100 · 2 · 00 00',
                               'a,1,Confort,frame,0x100 · 2 · 01 00',
                               'a,2,Confort,frame,0x100 · 2 · 02 00'])
    selector = dict(kind='signal', channel='Confort', frame_id=256, extended=False, signal='Value')
    item = invoke(tools, 'signal_statistics', identity, [selector],
                  project_id=project['id'], revision=1)['items'][0]
    assert item['count'] == 2 and item['mean'] == 5e307
    assert item['stddev'] == 5e307
    assert item['rejected'] == {'non_numeric_or_nonfinite': 1}


def test_observation_budget_fails_instead_of_sampling(setup, monkeypatch):
    import app.mcp_analysis as analysis
    editor, tools, _ = setup
    identity = capture(editor, [f'a,{i},Confort,frame,0x100 · 1 · {i:02X}' for i in range(5)])
    monkeypatch.setattr(analysis, 'MAX_OBSERVATIONS', 4)
    with pytest.raises(ValueError, match='No partial analysis'):
        invoke(tools, 'signal_statistics', identity, [raw()])


def test_large_integer_series_preserves_exact_values_and_patterns_do_not_invent_freeze(setup):
    editor, tools, _ = setup
    text = DBC.replace('Sample: 2', 'Sample: 8').replace('0|8@1+ (2,1)', '0|64@1+ (1,0)')
    text = '\n'.join(line for line in text.splitlines() if 'SG_ Other' not in line)
    definition, text = import_dbc(text, 'Large integers synthetic', 'Confort')
    project = editor.save(definition.model_dump(), text)
    # 2**60 .. 2**60+3 all round to one float, but are four distinct values.
    rows = [f'a,{i},Confort,frame,0x100 · 8 · ' + ' '.join(f'{v:02X}' for v in (2**60+i).to_bytes(8, 'little'))
            for i in range(4)]
    identity = capture(editor, rows)
    selector = dict(kind='signal', channel='Confort', frame_id=256, extended=False, signal='Value')
    kwargs = dict(project_id=project['id'], revision=1)
    series = invoke(tools, 'signal_timeseries', identity, [selector], **kwargs)
    assert [s['exact_value'] for s in series['points']] == [str(2**60+i) for i in range(4)]
    assert series['selectors'][0]['approximated_large_integer_count'] == 4
    stats = invoke(tools, 'signal_statistics', identity, [selector], **kwargs)['items'][0]
    assert stats['unique_count'] == 4 and stats['changes'] == 3
    patterns = invoke(tools, 'detect_signal_patterns', identity, [selector], **kwargs)['items'][0]
    assert patterns['frozen']['candidate'] is False
    assert patterns['counter']['candidate'] is True
