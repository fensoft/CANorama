"""Read-only proposal checks exercise real validation and inert SVG output."""
import copy
import hashlib
import json
from types import SimpleNamespace
import xml.etree.ElementTree as ET

import pytest


class Editor:
    def project(self, identity, revision):
        return {'id': identity, 'revision': 1, 'created_at': 'now', 'definition': {
            'title': 'fixture', 'bus': 'Confort', 'source': 'test', 'confidence': 'hypothesis',
            'messages': [{'frame_id': 416, 'extended': False, 'signals': [{'name': 'Speed'}]},
                         {'frame_id': 417, 'extended': True, 'signals': [{'name': 'Flag'}]}]}}, 'exact exported DBC\n'


def arguments():
    return SimpleNamespace(project_id='a' * 32, revision=1, width=800, page_id=None,
        document={'format': 'CANorama.dashboard', 'version': 1, 'columns': 8, 'rows': 5,
                  'widgets': [{'id': 'w', 'type': 'digital', 'x': 0, 'y': 0, 'w': 2, 'h': 2,
                               'source': {'key': 'dbc', 'dbc': hashlib.sha256(b'exact exported DBC\n').hexdigest(),
                                          'bus': 'Confort', 'signal': '416:Speed'}}], 'overlays': []})


def validate(args):
    from app.mcp_dashboard import validate_dashboard
    return validate_dashboard(Editor(), args)


def test_valid_proposal_does_not_mutate_document():
    args = arguments()
    before = copy.deepcopy(args.document)
    assert validate(args)['valid']
    assert args.document == before


def test_dbc_source_requires_an_explicit_bus():
    args = arguments()
    del args.document['widgets'][0]['source']['bus']
    assert not validate(args)['valid']


@pytest.mark.parametrize('change', [
    {'renderer': 'unknown'}, {'renderer': 'portable_panel'}, {'trigger': []}, {'seconds': 121},
    {'size': 49}, {'decimals': -7}, {'enabled': 1}, {'doors': 4}, {'min': 5, 'max': 4},
    {'hysteresis': -1}, {'title': 'x' * 513}, {'inputs': []}, {'condition': '{"op":[]}'},
    {'source': {'key': 'mystery'}}, {'source': {'key': 'local.unknown'}},
    {'source': {'key': 'dbc', 'bus': 'LS.CONF', 'signal': '416:Speed'}},
    {'source': {'key': 'speed', 'guardSignal': '416:Speed'}},
])
def test_android_field_constraints(change):
    args = arguments()
    args.document['widgets'][0].update(change)
    assert not validate(args)['valid']


@pytest.mark.parametrize('value', [None, [], {'widgets': []}, {'pages': [{'id': []}]}, float('inf')])
def test_malformed_root_never_crashes(value):
    args = arguments()
    args.document = value
    assert not validate(args)['valid']


def test_recipe_dependencies_guards_and_extended_identity():
    args = arguments()
    source = args.document['widgets'][0]['source']
    source['recipe'] = json.dumps({'op': 'add', 'args': [{'op': 'raw'}, {'op': 'input', 'signal': '2147484065:Flag'}]})
    source['guardSignal'] = '2147484065:Flag'
    assert validate(args)['valid']
    source['recipe'] = json.dumps({'op': 'input', 'signal': '417:Flag'})
    assert any('dependency' in e for e in validate(args)['errors'])
    source['recipe'] = '{"op":"raw","op":"raw"}'
    assert not validate(args)['valid']


@pytest.mark.parametrize('recipe', ['[]', '{"op":"eval"}', '{"op":"map","value":1,"values":{"NaN":1}}',
    '{"op":"range","value":1,"min":0,"max":1e999}', '{"op":"add","args":[[]]}'])
def test_invalid_recipe_syntax_and_numbers(recipe):
    args = arguments()
    args.document['widgets'][0]['source']['recipe'] = recipe
    assert not validate(args)['valid']


def test_panel_keys_and_missing_inputs_are_reported():
    args = arguments()
    item = args.document['widgets'][0]
    item.update(type='portableMedia', w=4, h=3, inputs={'wrong': {'key': 'local.clock'}})
    assert not validate(args)['valid']
    item['inputs'] = {'title': {'key': 'android.media.title'}}
    result = validate(args)
    assert result['valid'], result
    assert any('missing panel inputs' in w for w in result['warnings'])


def test_condition_checks_nested_source_recipe():
    args = arguments()
    source = dict(args.document['widgets'][0]['source'], recipe='{"op":"input","signal":"1:Unknown"}')
    args.document['widgets'][0]['condition'] = json.dumps({'source': source, 'op': 'known'})
    assert not validate(args)['valid']


def test_default_android_geometry_detects_overlap():
    args = arguments()
    item = args.document['widgets'][0]
    item.pop('w'); item.pop('h')
    args.document['widgets'].append(dict(item, id='second', x=1))
    assert not validate(args)['valid']


def test_preview_is_escaped_inert_svg_with_bounded_geometry():
    from app.mcp_dashboard import preview_dashboard
    args = arguments()
    args.document['widgets'][0]['title'] = '<script>alert("x")</script>&'
    result = preview_dashboard(Editor(), args)
    root = ET.fromstring(result['svg'])
    assert result['representative'] and result['width'] == 800
    assert result['height'] <= 1200
    assert '<script>' not in result['svg'] and '&lt;script&gt;' in result['svg']
    assert all(n.tag.split('}')[-1] in {'svg', 'title', 'desc', 'rect', 'text', 'line', 'circle', 'path', 'g'} for n in root.iter())
    assert 'not actual Android rendering' in result['svg']
    args.width = 100000
    with pytest.raises(ValueError):
        preview_dashboard(Editor(), args)


def test_invalid_preview_and_unknown_page_never_render():
    from app.mcp_dashboard import preview_dashboard
    args = arguments(); args.page_id = 'missing'
    assert preview_dashboard(Editor(), args)['svg'] is None


def test_exported_shortcut_source_is_not_mistaken_for_unknown_runtime():
    args = arguments()
    args.document['widgets'][0].update(type='logger', source={'key': 'CAN logger'})
    assert validate(args)['valid']


def test_bounded_nodes_depth_and_nonfinite_unknown_fields():
    args = arguments()
    args.document['unrelated'] = float('nan')
    assert not validate(args)['valid']
    nested = {}
    for _ in range(60):
        nested = {'next': nested}
    args.document['unrelated'] = nested
    assert not validate(args)['valid']
    args.document['unrelated'] = [0] * 100001
    assert not validate(args)['valid']


def test_recipe_depth_and_node_limits():
    args = arguments()
    source = args.document['widgets'][0]['source']
    tree = {'op': 'raw'}
    for _ in range(26):
        tree = {'op': 'ascii', 'value': tree}
    source['recipe'] = json.dumps(tree)
    assert not validate(args)['valid']
    source['recipe'] = json.dumps({'op': 'add', 'args': [{'op': 'add', 'args': [0] * 32}] * 20})
    assert not validate(args)['valid']


def test_preview_page_filter_and_pixel_rect_geometry():
    from app.mcp_dashboard import preview_dashboard
    args = arguments()
    args.document.update(version=2, pages=[{'id': 'home', 'title': 'Home'}, {'id': 'other', 'title': 'Other'}], selectedPage='home')
    args.document['widgets'].append(dict(args.document['widgets'][0], id='other_widget', page='other', title='Hidden title'))
    result = preview_dashboard(Editor(), args)
    assert 'Hidden title' not in result['svg']
    tree = ET.fromstring(result['svg'])
    rects = list(tree.iter('{http://www.w3.org/2000/svg}rect'))
    assert rects[1].attrib['width'] == '192'
    assert rects[1].attrib['height'] == '192'
    args.page_id = 'other'
    assert 'Hidden title' in preview_dashboard(Editor(), args)['svg']


def test_preview_strips_xml_noncharacters():
    from app.mcp_dashboard import preview_dashboard
    args = arguments()
    args.document['widgets'][0]['title'] = 'Title\ufffe\uffff\x01'
    svg = preview_dashboard(Editor(), args)['svg']
    ET.fromstring(svg)
    assert '\ufffe' not in svg and '\uffff' not in svg and '\x01' not in svg


@pytest.mark.parametrize('renderer,shape', [('dial', 'circle'), ('arc', 'path'), ('bar', 'rect'),
    ('vertical', 'rect'), ('history', 'path'), ('led', 'circle'), ('segments', 'rect')])
def test_preview_draws_instrument_schematics_without_live_values(renderer, shape):
    from app.mcp_dashboard import preview_dashboard
    args = arguments()
    args.document['widgets'][0].update(renderer=renderer, w=3, h=3)
    result = preview_dashboard(Editor(), args)
    tree = ET.fromstring(result['svg'])
    assert any(n.tag.endswith('}' + shape) and n.get('data-schematic') == renderer for n in tree.iter())
    assert 'No live values' in result['svg']


def test_preview_reports_overlay_placement_without_evaluating_trigger():
    from app.mcp_dashboard import preview_dashboard
    args = arguments()
    args.document['overlays'] = [dict(args.document['widgets'][0], id='overlay', position='bottom_left', trigger='above')]
    args.document['overlayPositions'] = {'overlay': {'anchor': 'center', 'x': .2, 'y': .8}}
    result = preview_dashboard(Editor(), args)
    assert result['overlay_summary'] == [{'id': 'overlay', 'anchor': 'center', 'x': .2, 'y': .8,
                                         'trigger': 'above', 'enabled': True, 'size_percent': 100}]
    args.document = {'widgets': None}
    assert preview_dashboard(Editor(), args)['svg'] is None
