import hashlib
import json
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from app.main import create_app
from test_dbc_service import DBC
from test_ownership import account

TOKEN = 'mcp-only-' + 'a' * 40
AUTH = {'Authorization': 'Bearer ' + TOKEN, 'Accept': 'application/json, text/event-stream'}
ADMIN = {'Authorization': 'Bearer test'}
PATH = '/api/v1/mcp'


def rpc(client, method, params=None, headers=None):
    return client.post(PATH, headers=AUTH if headers is None else headers,
                       json={'jsonrpc': '2.0', 'id': 1, 'method': method, 'params': params or {}})


def call(client, name, **arguments):
    reply = rpc(client, 'tools/call', {'name': name, 'arguments': arguments})
    assert reply.status_code == 200, reply.text
    result = reply.json()['result']
    assert not result.get('isError'), result
    return result['structuredContent']


@pytest.fixture
def client(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as setup:
        identity, _, _ = account(setup, 'mcp-phone')
    with TestClient(create_app(tmp_path, 'test', mcp_token=TOKEN, mcp_account_id=identity)) as client:
        login = client.post('/api/v1/access/login', headers=ADMIN, json={'account_id': identity})
        client.data_headers = {'Authorization': 'Bearer ' + login.json()['token']}
        yield client


def project(client, headers=None):
    result = client.post('/api/v1/editor/dbcs', headers=headers or getattr(client, 'data_headers', ADMIN),
                         json={'title': 'Test DBC', 'bus': 'Confort', 'dbc_text': DBC})
    assert result.status_code == 201
    return result.json()


def dump(client, content=None, headers=None, source='vehicle'):
    content = content or ('(1.0) Confort 1A0#E803000000000000\n'
                          '(1.1) Confort 1A0#F003000000000000\n'
                          '(1.2) Confort 1A0#00\n'
                          '(1.3) Confort 777#01\n'
                          '(1.4) Confort 000001A0#00\n'
                          '(1.5) Chargeur 1A0#00\n')
    result = client.post('/api/v1/editor/dumps/import', headers=headers or getattr(client, 'data_headers', ADMIN),
                         json={'filename': 'capture.log', 'content': content,
                               'format': 'candump', 'raw_consent': True, 'source': source})
    assert result.status_code == 201, result.text
    return result.json()


def test_initialize_notifications_and_read_only_catalogue(client):
    response = rpc(client, 'initialize', {'protocolVersion': '2025-11-25', 'capabilities': {},
                                        'clientInfo': {'name': 'test', 'version': '1'}})
    assert response.status_code == 200
    assert response.json()['result']['protocolVersion'] == '2025-11-25'
    assert response.json()['result']['capabilities'] == {'tools': {'listChanged': False}}
    response = client.post(PATH, headers=AUTH, json={'jsonrpc': '2.0', 'method': 'notifications/initialized'})
    assert response.status_code == 202 and not response.content
    assert rpc(client, 'ping').json()['result'] == {}
    tools = rpc(client, 'tools/list').json()['result']['tools']
    assert {'read_dbc', 'read_dump', 'analyze_dump', 'compare_dumps', 'validate_dashboard'} <= {t['name'] for t in tools}
    assert all(t['annotations']['readOnlyHint'] == (t['name'] != 'submit_proposal') and
               not t['annotations']['destructiveHint'] for t in tools)
    assert client.get(PATH, headers=AUTH).status_code == 405


def test_dbc_pagination_and_exact_export(client):
    p = project(client)
    assert call(client, 'list_dbcs')['items'][0]['id'] == p['id']
    result = call(client, 'read_dbc', project_id=p['id'], revision=1, limit=1)
    assert result['messages'][0]['signals'][0]['dashboard_key'] == '416:Speed'
    assert result['revision'] == 1 and len(result['sha256']) == 64
    assert call(client, 'read_dbc', project_id=p['id'], offset=1)['messages'] == []
    assert call(client, 'read_dbc', project_id=p['id'], query='Speed')['total'] == 1
    exported = client.get(f"/api/v1/editor/dbcs/{p['id']}/export", headers=client.data_headers).text
    parts = []
    offset = 0
    while True:
        page = call(client, 'export_dbc', project_id=p['id'], revision=1, offset=offset, limit=100)
        parts.append(page['text'])
        if page['next_offset'] is None:
            break
        offset = page['next_offset']
    assert ''.join(parts) == exported
    assert hashlib.sha256(exported.encode()).hexdigest() == result['sha256']


def test_dump_analysis_decode_filters_and_evidence(client):
    p, d = project(client), dump(client)
    assert call(client, 'list_dumps')['items'][0]['id'] == d['id']
    page = call(client, 'read_dump', dump_id=d['id'], channel='Confort', limit=1)
    assert page['total'] == 5 and page['next_offset'] == 1
    assert page['frames'][0]['index'] == 0
    page = call(client, 'read_dump', dump_id=d['id'], channel='Confort', start_ms=1050, end_ms=1150)
    assert [f['index'] for f in page['frames']] == [1]
    decoded = call(client, 'read_dump', dump_id=d['id'], channel='Confort', project_id=p['id'], revision=1)
    assert decoded['frames'][0]['values']['Speed'] == 100
    assert [f['status'] for f in decoded['frames']] == ['decoded', 'decoded', 'dlc_mismatch', 'unknown', 'unknown']
    result = call(client, 'analyze_dump', dump_id=d['id'], channel='Confort', project_id=p['id'], revision=1)
    assert result['total'] == 3
    status = next(s for s in result['items'] if s['can_id'] == 416 and not s['extended'])
    assert status['count'] == 3 and status['dlcs'] == [1, 8]
    assert status['change_mask'][0] == 248 and status['period_ms'] == pytest.approx(100)
    assert status['dlc_mismatch_count'] == 1
    assert status['evidence_indices'] == [0, 1, 2]
    assert result['dbc']['revision'] == 1 and result['source'] == 'vehicle'
    mismatch = rpc(client, 'tools/call', {'name': 'read_dump', 'arguments': {
        'dump_id': d['id'], 'channel': 'Chargeur', 'project_id': p['id']}}).json()['result']
    assert mismatch['isError']


def test_comparison_keeps_buses_and_frame_formats_separate(client):
    left = dump(client)
    right = dump(client, '(2.0) Confort 1A0#0000000000000000\n(2.1) Confort 123#00\n')
    result = call(client, 'compare_dumps', left_id=left['id'], right_id=right['id'])
    assert result['total'] == 5
    assert len([r for r in result['items'] if r['can_id'] == 416]) == 3
    assert any(r['state'] == 'added' and r['can_id'] == 291 for r in result['items'])


def test_dashboard_checks_references_types_and_overlaps_without_writing(client):
    p = project(client)
    fingerprint = call(client, 'read_dbc', project_id=p['id'])['sha256']
    document = {'format': 'CANorama.dashboard', 'version': 2, 'columns': 8, 'rows': 5,
                'pages': [{'id': 'home', 'title': 'Conduite'}], 'selectedPage': 'home',
                'widgets': [{'id': 'speed', 'type': 'digital', 'x': 0, 'y': 0, 'w': 2, 'h': 2,
                             'source': {'key': 'dbc', 'dbc': fingerprint, 'bus': 'Confort', 'signal': '416:Speed'}}],
                'overlays': []}
    args = {'project_id': p['id'], 'revision': 1, 'document': document}
    assert call(client, 'validate_dashboard', **args)['valid']
    document['widgets'][0]['source']['signal'] = '416:Invented'
    assert not call(client, 'validate_dashboard', **args)['valid']
    document['widgets'][0]['source']['signal'] = '416:Speed'
    document['widgets'].append({**document['widgets'][0], 'id': 'duplicate'})
    assert not call(client, 'validate_dashboard', **args)['valid']
    document['widgets'] = [{**document['widgets'][0], 'type': 'invented'}]
    assert not call(client, 'validate_dashboard', **args)['valid']
    assert call(client, 'dashboard_catalogue')['columns'] == 8


def test_dedicated_mcp_token_never_grants_write_access_and_device_tokens_do_not_read(client):
    _, device, browser = account(client, 'phone-a')
    for headers in ({}, ADMIN, device, browser):
        assert rpc(client, 'tools/list', headers=headers).status_code == 401
    assert client.get('/api/v1/editor/dbcs', headers=AUTH).status_code == 401
    assert client.post('/api/v1/editor/dbcs', headers=AUTH, json={}).status_code == 401
    assert client.post('/api/v1/pairing/requests', headers=AUTH, json={'device_id': 'ai', 'device_name': 'AI'}).status_code == 401
    assert rpc(client, 'tools/list', headers={**AUTH, 'Origin': 'https://evil.invalid'}).status_code == 403
    assert rpc(client, 'ping', headers={**AUTH, 'MCP-Protocol-Version': 'bad'}).status_code == 400


def test_account_scope_covers_frames_analysis_and_both_comparison_sides(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as admin:
        identity, _, browser = account(admin, 'phone-a')
        _, _, other = account(admin, 'phone-b')
        own, foreign = dump(admin, headers=browser), dump(admin, headers=other)
    with TestClient(create_app(tmp_path, 'test', mcp_token=TOKEN, mcp_account_id=identity)) as client:
        assert [d['id'] for d in call(client, 'list_dumps')['items']] == [own['id']]
        for name, args in [('read_dump', {'dump_id': foreign['id']}),
                           ('analyze_dump', {'dump_id': foreign['id']}),
                           ('compare_dumps', {'left_id': own['id'], 'right_id': foreign['id']}),
                           ('compare_dumps', {'left_id': foreign['id'], 'right_id': own['id']})]:
            result = rpc(client, 'tools/call', {'name': name, 'arguments': args}).json()['result']
            assert result['isError'] and 'capture.log' not in json.dumps(result)


def test_protocol_errors_and_bounded_arguments(client):
    assert rpc(client, 'invented').json()['error']['code'] == -32601
    assert client.post(PATH, headers={**AUTH, 'Content-Type': 'application/json'}, content='[').json()['error']['code'] == -32700
    assert client.post(PATH, headers=AUTH, json=[]).json()['error']['code'] == -32600
    for args in ({'limit': 100000}, {'limit': True}, {'owner_id': 'foreign'}, {'offset': -1}):
        assert rpc(client, 'tools/call', {'name': 'list_dumps', 'arguments': args}).json()['error']['code'] == -32602
    response = client.post(PATH, headers={**AUTH, 'Content-Type': 'application/json'},
                           content=b' ' * (256 * 1024 + 1))
    assert response.status_code == 413


def test_disabled_and_invalid_configuration(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        assert rpc(client, 'tools/list').status_code == 404
    for token, account_id in [('short', 'legacy'), (TOKEN, ''), ('test', 'legacy'), (TOKEN, '*'), (TOKEN, 'legacy')]:
        with pytest.raises(ValueError):
            create_app(tmp_path, 'test', mcp_token=token, mcp_account_id=account_id)


def test_packaged_catalogue_tracks_android_sources():
    from export_dashboard_catalogue import catalogue
    from app.mcp_tools import CATALOGUE
    assert CATALOGUE == catalogue()


def test_revision_pinning_and_extended_android_keys(client):
    p = project(client)
    changed = json.loads(json.dumps(p['definition']))
    changed['messages'][0]['signals'][0]['scale'] = 0.2
    assert client.put('/api/v1/editor/dbcs/' + p['id'], headers=client.data_headers,
                      json={'base_revision': 1, 'definition': changed}).status_code == 200
    old = call(client, 'read_dbc', project_id=p['id'], revision=1)
    new = call(client, 'read_dbc', project_id=p['id'])
    assert old['revision'] == 1 and new['revision'] == 2 and old['sha256'] != new['sha256']
    extended = DBC.replace('BO_ 416 ', 'BO_ 2147484064 ')
    result = client.post('/api/v1/editor/dbcs', headers=client.data_headers,
                         json={'title': 'Extended', 'bus': 'Confort', 'dbc_text': extended}).json()
    message = call(client, 'read_dbc', project_id=result['id'])['messages'][0]
    assert message['extended'] and message['signals'][0]['dashboard_key'] == '2147484064:Speed'


def test_markers_are_paginated_even_without_frames(client):
    content = 'session,horodatage_ms,bus,type,donnees\ns1,100,Confort,marker,start\ns1,200,Confort,marker,stop\n'
    result = client.post('/api/v1/editor/dumps/import', headers=client.data_headers,
                         json={'filename': 'markers.csv', 'content': content,
                               'format': 'android_csv', 'raw_consent': True, 'source': 'simulation'}).json()
    first = call(client, 'read_dump', dump_id=result['id'], limit=1)
    assert first['total'] == 0 and first['marker_total'] == 2 and first['marker_next_offset'] == 1
    last = call(client, 'read_dump', dump_id=result['id'], limit=1, offset=1)
    assert last['markers'][0]['text'] == 'stop' and last['marker_next_offset'] is None


def test_capture_annotations_are_scoped_and_paginated(client):
    from test_ownership import capture
    assert client.post('/api/v1/captures', headers=client.data_headers, json=capture('mcp-phone')).status_code == 201
    for text in ('observation one', 'observation two'):
        assert client.post('/api/v1/captures/mcp-phone/71/annotations', headers=client.data_headers,
                           json={'text': text, 'confidence': 'observation'}).status_code == 201
    d = call(client, 'list_dumps')['items'][0]
    result = call(client, 'read_dump', dump_id=d['id'], limit=1)
    assert result['annotation_total'] == 2 and result['annotation_next_offset'] == 1
    assert result['annotations'][0]['text'] == 'observation one'


def test_removed_account_and_reused_android_token_cannot_authenticate(tmp_path):
    import sqlite3
    with TestClient(create_app(tmp_path, 'test')) as client:
        identity, device, _ = account(client, 'phone-a')
    token = device['Authorization'].removeprefix('Bearer ')
    with TestClient(create_app(tmp_path, 'test', mcp_token=token, mcp_account_id=identity)) as client:
        assert rpc(client, 'ping', headers={**AUTH, 'Authorization': 'Bearer ' + token}).status_code == 401
    with TestClient(create_app(tmp_path, 'test', mcp_token=TOKEN, mcp_account_id=identity)) as client:
        assert rpc(client, 'ping').status_code == 200
        with sqlite3.connect(tmp_path / 'c4.sqlite3') as db:
            db.execute('DELETE FROM paired_accounts WHERE id=?', (identity,))
        assert rpc(client, 'ping').status_code == 401


def test_mcp_options_reach_runner_and_reject_shared_secret(tmp_path, monkeypatch):
    from app.runner import load_options
    path = tmp_path / 'options.json'
    monkeypatch.setenv('C4_OPTIONS_FILE', str(path))
    monkeypatch.delenv('C4_API_TOKEN', raising=False)
    path.write_text(json.dumps({'api_token': 'test', 'mcp_token': TOKEN, 'mcp_account_id': 'a' * 32}))
    assert load_options()['mcp_token'] == TOKEN
    path.write_text(json.dumps({'api_token': TOKEN, 'mcp_token': TOKEN, 'mcp_account_id': 'a' * 32}))
    with pytest.raises(ValueError):
        load_options()


def test_retired_bootstrap_options_do_not_break_addon_startup(tmp_path, monkeypatch):
    from app.runner import load_options
    path = tmp_path/'options.json'
    path.write_text(json.dumps({'api_token':'test','mcp_token':TOKEN,'mcp_account_id':'legacy'}))
    monkeypatch.setenv('C4_OPTIONS_FILE',str(path))
    monkeypatch.delenv('C4_API_TOKEN',raising=False)
    options=load_options()
    assert options['mcp_token']=='' and options['mcp_account_id']==''
    with TestClient(create_app(tmp_path,'test',mcp_token=TOKEN,mcp_account_id='f'*32)) as client:
        assert client.get('/health').status_code==200
        assert rpc(client,'ping').status_code==404


def test_signals_can_be_read_individually_without_large_parent_messages(client):
    p = project(client)
    result = call(client, 'read_dbc', project_id=p['id'], include_signals=False)
    assert 'signals' not in result['messages'][0] and result['messages'][0]['signal_count'] == 2
    first = call(client, 'read_signals', project_id=p['id'], limit=1)
    second = call(client, 'read_signals', project_id=p['id'], limit=1, offset=first['next_offset'])
    assert first['items'][0]['dashboard_key'] == '416:Speed'
    assert second['items'][0]['name'] == 'Signed' and second['next_offset'] is None


@pytest.mark.asyncio
async def test_backend_bounds_slow_mcp_uploads(tmp_path, monkeypatch):
    import asyncio
    import httpx
    import app.main as main
    monkeypatch.setattr(main, 'MCP_RECEIVE_TIMEOUT', 0.01, raising=False)

    async def slow_body():
        yield b'{'
        await asyncio.sleep(0.05)
        yield b'}'

    with TestClient(create_app(tmp_path, 'test')) as setup:
        identity, _, _ = account(setup, 'mcp-phone')
    app = create_app(tmp_path, 'test', mcp_token=TOKEN, mcp_account_id=identity)
    async with httpx.AsyncClient(transport=httpx.ASGITransport(app=app), base_url='http://test') as client:
        response = await client.post(PATH, headers={**AUTH, 'Content-Type': 'application/json'}, content=slow_body())
        assert response.status_code == 408


@pytest.mark.parametrize('bad_source', [
    {'key': [], 'signal': '416:Speed'},
    {'key': 'dbc', 'signal': []},
    {'key': 'dbc', 'signal': '416:Speed', 'guardSignal': ['416:Speed']},
    {'key': 'dbc', 'signal': '416:Speed', 'bounded': 'yes'},
    {'key': 'dbc', 'signal': '416:Speed', 'bounded': True, 'min': 10},
    {'key': 'dbc', 'signal': '416:Speed', 'bounded': True, 'max': -1},
])
def test_malformed_dashboard_sources_are_validation_errors_not_server_faults(client, bad_source):
    p = project(client)
    fingerprint = call(client, 'read_dbc', project_id=p['id'])['sha256']
    source = {'dbc': fingerprint, 'bus': 'Confort', **bad_source}
    document = {'format': 'CANorama.dashboard', 'version': 1, 'columns': 8, 'rows': 5,
                'widgets': [{'id': 'w', 'type': 'digital', 'source': source}], 'overlays': []}
    assert not call(client, 'validate_dashboard', project_id=p['id'], document=document)['valid']


def test_dashboard_never_maps_lsconf_to_either_android_bus_implicitly(client):
    p = client.post('/api/v1/editor/dbcs', headers=client.data_headers,
                    json={'title': 'Unmapped reference', 'bus': 'LS.CONF', 'dbc_text': DBC}).json()
    fingerprint = call(client, 'read_dbc', project_id=p['id'])['sha256']
    for bus in ('Confort', 'Chargeur CD'):
        document = {'format': 'CANorama.dashboard', 'version': 1, 'columns': 8, 'rows': 5,
                    'widgets': [{'id': 'w', 'type': 'digital', 'source': {
                        'key': 'dbc', 'dbc': fingerprint, 'bus': bus, 'signal': '416:Speed'}}], 'overlays': []}
        assert not call(client, 'validate_dashboard', project_id=p['id'], document=document)['valid']


def test_favorite_extra_fields_cannot_bypass_dbc_reference_checks(client):
    p = project(client)
    document = {'format': 'CANorama.dashboard', 'version': 3, 'columns': 8, 'rows': 5,
                'widgets': [], 'overlays': [], 'sections': ['favorites'],
                'favoriteSignals': [{'dbc': '0' * 64, 'bus': 'Confort', 'signal': '416:Invented',
                                     'name': 'Invalide', 'key': 'speed'}]}
    assert not call(client, 'validate_dashboard', project_id=p['id'], document=document)['valid']


def test_condition_tree_syntax_and_all_embedded_dbc_references_are_validated(client):
    p = project(client)
    fingerprint = call(client, 'read_dbc', project_id=p['id'])['sha256']
    source = {'key': 'dbc', 'dbc': fingerprint, 'bus': 'Confort', 'signal': '416:Speed'}
    leaf = {'source': source, 'op': 'gt', 'values': [10]}
    widget = {'id': 'w', 'type': 'digital', 'source': source,
              'condition': json.dumps({'all': [leaf, {'any': [leaf]}]})}
    document = {'format': 'CANorama.dashboard', 'version': 1, 'columns': 8, 'rows': 5,
                'widgets': [widget], 'overlays': []}
    assert call(client, 'validate_dashboard', project_id=p['id'], document=document)['valid']
    deep = leaf
    for _ in range(10):
        deep = {'all': [deep]}
    for condition in ('not JSON', '{}', None, json.dumps(deep),
                      json.dumps({'source': {**source, 'signal': '416:Invented'}, 'op': 'known'}),
                      json.dumps({'source': {**source, 'dbc': '0' * 64}, 'op': 'eq', 'values': [1]}),
                      json.dumps({'all': []}), json.dumps({**leaf, 'values': []})):
        widget['condition'] = condition
        assert not call(client, 'validate_dashboard', project_id=p['id'], document=document)['valid']
