import pytest
from fastapi.testclient import TestClient
from paired_client import paired_session
from test_dbc_service import DBC

PREFIX = '/api/v1/editor/'


@pytest.fixture
def client(tmp_path):
    from app.main import create_app
    with TestClient(create_app(tmp_path, 'test')) as client:
        paired_session(client, 'android-save')
        client.headers.update(client.browser_headers)
        yield client


def create(client):
    response = client.post(PREFIX + 'dbcs', json={'title': 'Confort', 'bus': 'confort', 'dbc_text': DBC})
    assert response.status_code == 201, response.text
    return response.json()


def test_project_history_conflict_restore_and_export(client):
    project = create(client)
    url = PREFIX + 'dbcs/' + project['id']
    definition = project['definition']
    definition['messages'][0]['signals'][0]['scale'] = 0.2
    saved = client.put(url, json={'base_revision': 1, 'definition': definition})
    assert saved.status_code == 200, saved.text
    assert saved.json()['revision'] == 2
    assert client.put(url, json={'base_revision': 1, 'definition': definition}).status_code == 409
    assert len(client.get(url + '/history').json()) == 2
    restored = client.post(url + '/restore', json={'base_revision': 2, 'revision': 1})
    assert restored.json()['revision'] == 3
    assert restored.json()['definition']['messages'][0]['signals'][0]['scale'] == 0.1
    assert 'Speed' in client.get(url + '/export').text
    assert len(client.get(url + '/archive').json()['history']) == 3


def test_dump_preview_is_draft_channel_specific_and_pinned(client):
    project = create(client)
    response = client.post(PREFIX + 'dumps/import', json={'filename': 'capture.log', 'format': 'candump',
        'content': '(1.0) can0 1A0#E803000000000000\n(1.1) can1 1A0#F401000000000000\n',
        'raw_consent': True, 'source': 'simulation'})
    assert response.status_code == 201, response.text
    dump = response.json()
    project['definition']['messages'][0]['signals'][0]['scale'] = 0.2
    request = {'project_id': project['id'], 'base_revision': 1, 'definition': project['definition'],
        'dump_id': dump['id'], 'channel': 'can0', 'frame_id': 416, 'extended': False}
    preview = client.post(PREFIX + 'preview', json=request)
    assert preview.status_code == 200, preview.text
    assert preview.json()['rows'][0]['values']['Speed'] == 200
    assert preview.json()['total'] == 1
    assert client.get(PREFIX + 'dbcs/' + project['id']).json()['revision'] == 1
    link = client.post(PREFIX + f"dumps/{dump['id']}/link", json={'project_id': project['id'], 'revision': 1, 'channel': 'can0'})
    assert link.status_code == 200, link.text
    assert client.get(PREFIX + f"dumps/{dump['id']}").json()['links'][0]['revision'] == 1
    frames = client.get(PREFIX + f"dumps/{dump['id']}/frames", params={'channel': 'can1', 'limit': 1}).json()
    assert frames['total'] == 1 and frames['rows'][0]['data'].startswith('F401')
    assert client.delete(PREFIX + f"dumps/{dump['id']}").status_code == 204
    assert client.get(PREFIX + f"dumps/{dump['id']}").status_code == 404


def test_editor_auth_consent_and_validation(client):
    assert client.get(PREFIX + 'dbcs', headers={'Authorization': 'Bearer wrong'}).status_code == 401
    bad = client.post(PREFIX + 'dumps/import', json={'filename': 'x', 'content': 'bad', 'raw_consent': False})
    assert bad.status_code == 422
    project = create(client)
    project['definition']['messages'][0]['signals'][0]['length'] = 64
    assert client.put(PREFIX + 'dbcs/' + project['id'], json={'base_revision': 1, 'definition': project['definition']}).status_code == 422


def test_synchronized_capture_opens_as_dump_with_consent(client):
    capture = {'device_id': 'android-save', 'id': 42, 'started': 1000, 'ended': 2000,
               'raw_consent': True, 'frames': [], 'source': 'simulation',
               'raw_entries': [{'time': 1000, 'bus': 'Confort', 'kind': 'frame', 'body': '0x1A0 · 4 · 01 00 00 00'},
                               {'time': 1500, 'bus': 'Confort', 'kind': 'marker', 'body': 'Contact'}]}
    assert client.post('/api/v1/captures', headers=client.device_headers, json=capture).status_code == 201
    result = client.post(PREFIX + 'dumps/from-capture', json={'device_id': 'android-save', 'id': 42, 'raw_consent': True})
    assert result.status_code == 201, result.text
    assert result.json()['frame_count'] == 1 and result.json()['marker_count'] == 1
    assert result.json()['source'] == 'simulation'


def test_marker_only_dump_is_paginated(client):
    response = client.post(PREFIX + 'dumps/import', json={'filename': 'markers.csv', 'format': 'android_csv',
        'content': 'session,horodatage_ms,bus,type,donnees\n' + '\n'.join(f's,{i},can0,marker,Note' for i in range(500)),
        'raw_consent': True})
    assert response.status_code == 201
    identity = response.json()['id']
    first = client.get(PREFIX + f'dumps/{identity}/frames', params={'channel': 'can0', 'limit': 200}).json()
    assert first['total'] == 0 and first['marker_total'] == 500
    assert len(first['markers']) == 200 and first['has_more']
    last = client.get(PREFIX + f'dumps/{identity}/frames', params={'channel': 'can0', 'limit': 200, 'offset': 400}).json()
    assert len(last['markers']) == 100 and not last['has_more']


def test_dump_import_has_own_body_limit(client):
    # A malformed large dump reaches format validation rather than the old 2MiB
    # request boundary; all other API routes retain their original limit.
    body = {'filename': 'large.log', 'content': 'x' * (2 * 1024 * 1024), 'raw_consent': True}
    assert client.post(PREFIX + 'dumps/import', json=body).status_code == 422
    assert client.post(PREFIX + 'dbcs', json=body).status_code == 413


def capture_chunk(number=0, **changes):
    return {'device_id': 'android-save', 'id': 100 + number, 'started': 1000, 'ended': 2000,
            'raw_consent': True, 'frames': [], 'source': 'simulation', 'session_id': 9,
            'upload_id': 100, 'chunk_index': number, 'chunk_count': 2,
            'raw_entries': [{'time': 1000 + number * 100, 'bus': 'confort', 'kind': 'frame',
                             'body': '0x1A0 · 8 · E8 03 00 00 00 00 00 00'}], **changes}


def test_android_save_is_listed_automatically_grouped_and_idempotent(client):
    assert client.post('/api/v1/captures', headers=client.device_headers, json=capture_chunk()).status_code == 201
    dumps = client.get(PREFIX + 'dumps').json()
    assert len(dumps) == 1 and dumps[0]['frame_count'] == 1
    assert not dumps[0]['origin']['complete']
    identity = dumps[0]['id']
    assert client.post('/api/v1/captures', headers=client.device_headers, json=capture_chunk(1)).status_code == 201
    assert client.post('/api/v1/captures', headers=client.device_headers, json=capture_chunk(1)).status_code == 200
    dumps = client.get(PREFIX + 'dumps').json()
    assert len(dumps) == 1 and dumps[0]['id'] == identity and dumps[0]['frame_count'] == 2
    assert dumps[0]['origin']['complete'] and dumps[0]['origin']['received_chunks'] == 2
    assert client.delete(PREFIX + 'dumps/' + identity).status_code == 204
    assert client.post('/api/v1/captures', headers=client.device_headers, json=capture_chunk(1)).status_code == 200
    assert client.get(PREFIX + 'dumps').json() == []


def test_chunk_metadata_conflicts_never_acknowledge_or_merge(client):
    assert client.post('/api/v1/captures', headers=client.device_headers, json=capture_chunk()).status_code == 201
    for update in [{'chunk_count': 3}, {'session_id': 8}, {'chunk_index': 0}]:
        assert client.post('/api/v1/captures', headers=client.device_headers, json=capture_chunk(1, **update)).status_code == 409
    assert client.get(PREFIX + 'dumps').json()[0]['frame_count'] == 1


def test_saved_dbc_decodes_received_dumps_and_tracks_saved_revisions(client):
    project = create(client)
    assert client.post('/api/v1/captures', headers=client.device_headers, json=capture_chunk()).status_code == 201
    identity = client.get(PREFIX + 'dumps').json()[0]['id']
    url = PREFIX + f'dumps/{identity}/decode'
    decoded = client.post(url, json={'channel': 'confort'})
    assert decoded.status_code == 200, decoded.text
    assert decoded.json()['dbc']['revision'] == 1
    assert decoded.json()['rows'][0]['values']['Speed'] == 100
    project['definition']['messages'][0]['signals'][0]['scale'] = 0.2
    client.put(PREFIX + 'dbcs/' + project['id'], json={'base_revision': 1, 'definition': project['definition']})
    assert client.post(url, json={'channel': 'confort'}).json()['rows'][0]['values']['Speed'] == 200
    assert client.post(url, json={'channel': 'confort'}).json()['dbc']['revision'] == 2


def test_decoder_requires_explicit_choice_when_bus_is_ambiguous(client):
    first, second = create(client), create(client)
    client.post('/api/v1/captures', headers=client.device_headers, json=capture_chunk())
    identity = client.get(PREFIX + 'dumps').json()[0]['id']
    assert client.post(PREFIX + f'dumps/{identity}/decode', json={'channel': 'confort'}).status_code == 422
    binding = client.put(PREFIX + 'decoder', json={'channel': 'confort', 'project_id': second['id']})
    assert binding.status_code == 200, binding.text
    assert binding.json()['explicit']
    assert client.post(PREFIX + f'dumps/{identity}/decode', json={'channel': 'confort'}).json()['dbc']['project_id'] == second['id']


def test_automatic_dump_recovers_after_interrupted_index_and_deletes_sources(tmp_path):
    from app.main import create_app
    from app.models import Capture
    from app.store import Store
    payload = Capture.model_validate(capture_chunk()).model_dump()
    from app.ownership import account_scope
    with TestClient(create_app(tmp_path, 'test')) as setup:
        owner, _, _ = paired_session(setup, 'android-save')
    # Simulate an attributed durable capture commit followed by process interruption.
    with account_scope(owner):
        Store(tmp_path).put('capture', payload)
    with TestClient(create_app(tmp_path, 'test')) as client:
        paired_session(client, 'android-save')
        client.headers.update(client.browser_headers)
        dumps = client.get(PREFIX + 'dumps').json()
        assert len(dumps) == 1 and dumps[0]['frame_count'] == 1
        assert client.delete('/api/v1/captures/android-save/100').status_code == 204
        assert client.get(PREFIX + 'dumps').json() == []
        assert client.get('/api/v1/captures').json() == []
        assert not list((tmp_path / 'captures').glob('*.json'))
    with TestClient(create_app(tmp_path, 'test')) as client:
        paired_session(client, 'android-save')
        client.headers.update(client.browser_headers)
        assert client.get(PREFIX + 'dumps').json() == []
        assert client.post('/api/v1/captures', headers=client.device_headers, json=capture_chunk()).status_code == 200
        assert client.get('/api/v1/captures').json() == []


def test_saved_decoder_exposes_unknown_ids_and_dlc_errors(client):
    create(client)
    entries = [
        {'time': 1000, 'bus': 'confort', 'kind': 'frame', 'body': '0x1A0 · 1 · FF'},
        {'time': 1100, 'bus': 'confort', 'kind': 'frame', 'body': '0x1FF · 1 · FF'},
        {'time': 1200, 'bus': 'other', 'kind': 'frame', 'body': '0x1A0 · 8 · E8 03 00 00 00 00 00 00'}]
    client.post('/api/v1/captures', headers=client.device_headers, json=capture_chunk(raw_entries=entries))
    identity = client.get(PREFIX + 'dumps').json()[0]['id']
    result = client.post(PREFIX + f'dumps/{identity}/decode', json={'channel': 'confort'}).json()
    assert result['total'] == 2
    assert result['rows'][0]['status'] == 'error' and not result['rows'][0]['values']
    assert result['rows'][1]['status'] == 'unknown'
    assert client.post(PREFIX + f'dumps/{identity}/decode', json={'channel': 'other'}).status_code == 422


def test_delete_between_capture_commit_and_dump_index_prevents_replay(client, monkeypatch):
    from app.editor_store import EditorStore
    def interrupted(*args, **kwargs):
        raise OSError('Interrupted index')
    with monkeypatch.context() as patch:
        patch.setattr(EditorStore, 'receive_capture', interrupted)
        with pytest.raises(OSError):
            client.post('/api/v1/captures', headers=client.device_headers, json=capture_chunk())
    assert client.delete('/api/v1/captures/android-save/100').status_code == 204
    assert client.post('/api/v1/captures', headers=client.device_headers, json=capture_chunk()).status_code == 200
    assert client.get('/api/v1/captures').json() == []
    assert client.get(PREFIX + 'dumps').json() == []


def test_persistence_restart_and_locked_dump_deletion(tmp_path, monkeypatch):
    from app.main import create_app
    from pathlib import Path
    with TestClient(create_app(tmp_path, 'test')) as client:
        paired_session(client, 'android-save')
        client.headers.update(client.browser_headers)
        project = create(client)
        dump = client.post(PREFIX + 'dumps/import', json={'filename': 'dump.log', 'content': '(1) can0 123#FF',
            'format': 'auto', 'raw_consent': True, 'source': 'unverified'}).json()
        original = Path.unlink
        def locked(path, *args, **kwargs):
            if path.name == dump['id'] + '.txt':
                raise PermissionError('locked')
            return original(path, *args, **kwargs)
        with monkeypatch.context() as patch:
            patch.setattr(Path, 'unlink', locked)
            assert client.delete(PREFIX + 'dumps/' + dump['id']).status_code == 503
            assert client.get(PREFIX + 'dumps').json() == []
    with TestClient(create_app(tmp_path, 'test')) as client:
        paired_session(client, 'android-save')
        client.headers.update(client.browser_headers)
        assert client.get(PREFIX + 'dbcs/' + project['id']).status_code == 200
        assert client.get(PREFIX + 'dumps/' + dump['id']).status_code == 404
    assert not list((tmp_path / 'editor' / 'dumps').glob('*'))
