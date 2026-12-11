import hashlib
from pathlib import Path

import pytest
from fastapi.testclient import TestClient
from paired_client import paired_session
from test_dbc_service import DBC


@pytest.fixture
def client(tmp_path):
    from app.main import create_app
    with TestClient(create_app(tmp_path, 'test')) as client:
        paired_session(client, 'android-dbc')
        client.headers.update(client.browser_headers)
        yield client


def upload(text=DBC, **changes):
    return {'device_id': 'android-dbc', 'id': 1, 'title': 'C4 I 2004', 'bus': 'LS.CONF',
            'source': 'PSA-RE B5/c4 reference candidate', 'dbc_text': text,
            'sha256': hashlib.sha256(text.encode('utf-8')).hexdigest(), **changes}


@pytest.mark.parametrize('channel', ['Confort', 'confort', 'LS.CONF', 'Chargeur CD'])
def test_generated_dbc_is_available_and_decodes_online(client, channel):
    payload = upload()
    response = client.post('/api/v1/dbcs', headers=client.device_headers, json=payload)
    assert response.status_code == 201, response.text
    ack = response.json()
    assert ack['id'] == 1 and ack['sha256'] == payload['sha256'] and ack['created'] is True
    projects = client.get('/api/v1/editor/dbcs').json()
    assert len(projects) == 1 and projects[0]['id'] == ack['project_id']
    assert projects[0]['bus'] == 'Confort' and projects[0]['confidence'] == 'candidate'
    dump = client.post('/api/v1/editor/dumps/import', json={'filename': 'x.csv',
        'content': f'session,horodatage_ms,bus,type,donnees\ns,1000,{channel},frame,0x1A0 · 8 · E8 03 00 00 00 00 00 00\n', 'raw_consent': True}).json()
    decoded = client.post('/api/v1/editor/dumps/' + dump['id'] + '/decode', json={'channel': channel})
    assert decoded.status_code == 200, decoded.text
    assert decoded.json()['rows'][0]['values']['Speed'] == 100
    assert client.get('/api/v1/editor/dbcs/' + ack['project_id'] + '/export').status_code == 200


def test_retries_do_not_duplicate_or_overwrite_editor_changes(client):
    payload = upload()
    first = client.post('/api/v1/dbcs', headers=client.device_headers, json=payload).json()
    project = client.get('/api/v1/editor/dbcs/' + first['project_id']).json()
    project['definition']['messages'][0]['signals'][0]['scale'] = 0.2
    assert client.put('/api/v1/editor/dbcs/' + first['project_id'],
        json={'base_revision': 1, 'definition': project['definition']}).status_code == 200
    for candidate in (payload, upload(id=2)):
        response = client.post('/api/v1/dbcs', headers=client.device_headers, json=candidate)
        assert response.status_code == 200, response.text
        assert response.json()['project_id'] == first['project_id'] and not response.json()['created']
    current = client.get('/api/v1/editor/dbcs/' + first['project_id']).json()
    assert current['revision'] == 2 and current['definition']['messages'][0]['signals'][0]['scale'] == 0.2
    assert len(client.get('/api/v1/editor/dbcs').json()) == 1
    assert client.post('/api/v1/dbcs', headers=client.device_headers, json=upload(title='Changed metadata')).status_code == 409


def test_ack_retry_does_not_repeat_large_dbc_parsing(client, monkeypatch):
    payload = upload()
    first = client.post('/api/v1/dbcs', headers=client.device_headers, json=payload)
    assert first.status_code == 201

    def expensive_parser(*args, **kwargs):
        raise AssertionError('An already committed identical upload must be acknowledged without reparsing')

    monkeypatch.setattr('app.dbc_uploads.load_dbc', expensive_parser)
    monkeypatch.setattr('app.dbc_uploads.import_dbc', expensive_parser)
    repeated = client.post('/api/v1/dbcs', headers=client.device_headers, json=payload)
    assert repeated.status_code == 200 and repeated.json()['created'] is False
    assert repeated.json()['project_id'] == first.json()['project_id']


def test_upload_auth_digest_and_parser_failure_leave_no_project(client):
    assert client.post('/api/v1/dbcs', json=upload(), headers={'Authorization': 'Bearer wrong'}).status_code == 401
    assert client.post('/api/v1/dbcs', headers=client.device_headers, json=upload(sha256='0' * 64)).status_code == 422
    assert client.post('/api/v1/dbcs', headers=client.device_headers, json=upload(text='not a dbc')).status_code == 422
    assert client.get('/api/v1/editor/dbcs').json() == []


def test_upload_never_changes_explicit_decoder_selection(client):
    old = client.post('/api/v1/editor/dbcs', json={'title': 'Edited reference', 'bus': 'Confort', 'dbc_text': DBC}).json()
    assert client.put('/api/v1/editor/decoder', json={'channel': 'Confort', 'project_id': old['id']}).status_code == 200
    assert client.post('/api/v1/dbcs', headers=client.device_headers, json=upload()).status_code == 201
    bindings = client.get('/api/v1/editor/decoder').json()['bindings']
    assert next(b for b in bindings if b['channel'] == 'Confort')['project_id'] == old['id']


def test_real_generated_b5_fits_backend_editor_models(client):
    path = Path(__file__).parents[3] / 'android/app/assets/dbc/comfort-embedded.dbc'
    text = path.read_text(encoding='utf-8')
    response = client.post('/api/v1/dbcs', headers=client.device_headers, json=upload(text))
    assert response.status_code == 201, response.text
    project = client.get('/api/v1/editor/dbcs/' + response.json()['project_id']).json()
    assert len(project['definition']['messages']) == 298
    assert sum(len(m['signals']) for m in project['definition']['messages']) == 2745
