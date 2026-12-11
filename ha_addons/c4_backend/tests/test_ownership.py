import hashlib
import sqlite3

from fastapi.testclient import TestClient

from app.main import create_app
from test_dbc_service import DBC

ADMIN = {'Authorization': 'Bearer test'}
TRIP = {'id': 7, 'started': 1000, 'ended': 2000, 'distance_km': 1,
        'fuel_litres': 0.1, 'complete': True}
DUMP = {'filename': 'capture.log', 'format': 'candump', 'content': '(1.0) can0 1A0#E803000000000000\n',
        'raw_consent': True, 'source': 'simulation'}


def account(client, device):
    auth = {'Authorization': 'Bearer ' + hashlib.sha256(device.encode()).hexdigest()}
    pending = client.post('/api/v1/pairing/requests', headers=auth,
                          json={'device_id': device, 'device_name': device}).json()
    result = client.post('/api/v1/access/requests/' + pending['id'] + '/accept', headers=ADMIN)
    assert result.status_code == 200
    identity = result.json()['id']
    login = client.post('/api/v1/access/login', headers=ADMIN, json={'account_id': identity})
    return identity, auth, {'Authorization': 'Bearer ' + login.json()['token']}


def capture(device, local_id=71):
    return {'device_id': device, 'id': local_id, 'started': 1000, 'ended': 2000,
            'source': 'simulation', 'raw_consent': True, 'frames': [],
            'raw_entries': [{'time': 1100, 'bus': 'Confort', 'kind': 'frame', 'body': '0x1A0 · 4 · 01 00 00 00'}]}


def test_accounts_cannot_read_export_or_mutate_each_others_data(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        _, phone, browser = account(client, 'phone-a')
        _, other_phone, other = account(client, 'phone-b')
        assert client.post('/api/v1/trips', headers=phone, json={**TRIP, 'device_id': 'phone-a'}).status_code == 201
        assert client.post('/api/v1/trips', headers=other_phone, json={**TRIP, 'device_id': 'phone-b'}).status_code == 201
        assert client.post('/api/v1/captures', headers=phone, json=capture('phone-a')).status_code == 201
        assert client.post('/api/v1/captures/phone-a/71/annotations', headers=browser, json={'text': 'own', 'confidence': 'observation'}).status_code == 201
        imported = client.post('/api/v1/editor/dumps/import', headers=browser, json=DUMP)
        assert imported.status_code == 201
        identity = imported.json()['id']
        assert [t['device_id'] for t in client.get('/api/v1/trips', headers=browser).json()] == ['phone-a']
        assert [t['device_id'] for t in client.get('/api/v1/trips', headers=other).json()] == ['phone-b']
        assert len(client.get('/api/v1/editor/dumps', headers=browser).json()) == 2
        assert client.get('/api/v1/editor/dumps', headers=other).json() == []
        exported = client.get('/api/v1/export', headers=other).json()
        assert len(exported['trips']) == 1 and exported['trips'][0]['device_id'] == 'phone-b'
        assert exported['captures'] == [] and exported['annotations'] == []
        for suffix in ['', '/source', '/frames?channel=can0']:
            assert client.get('/api/v1/editor/dumps/' + identity + suffix, headers=other).status_code == 404
        assert client.delete('/api/v1/editor/dumps/' + identity, headers=other).status_code == 404
        assert client.delete('/api/v1/trips/phone-a/7', headers=other).status_code == 404
        assert client.delete('/api/v1/captures/phone-a/71', headers=other).status_code == 404
        assert client.post('/api/v1/captures/phone-a/71/annotations', headers=other, json={'text': 'foreign', 'confidence': 'observation'}).status_code == 404
        assert client.post('/api/v1/editor/dumps/from-capture', headers=other, json={'device_id': 'phone-a', 'id': 71, 'raw_consent': True}).status_code == 404
        project = client.post('/api/v1/editor/dbcs', headers=browser, json={'title': 'Shared', 'bus': 'can0', 'dbc_text': DBC}).json()
        preview = {'project_id': project['id'], 'base_revision': 1, 'definition': project['definition'], 'dump_id': identity,
                   'channel': 'can0', 'frame_id': 416, 'extended': False}
        assert client.post('/api/v1/editor/preview', headers=other, json=preview).status_code == 404
        assert client.post('/api/v1/editor/dumps/' + identity + '/decode', headers=other, json={'channel': 'can0'}).status_code == 404
        assert client.post('/api/v1/editor/dumps/' + identity + '/link', headers=other,
                           json={'project_id': project['id'], 'revision': 1, 'channel': 'can0'}).status_code == 404
        assert client.get('/api/v1/editor/dumps/' + identity, headers=browser).status_code == 200
        assert client.get('/api/v1/captures', headers=ADMIN).status_code == 401
        forged = client.post('/api/v1/trips', headers=other, json={**TRIP, 'id': 99, 'device_id': 'phone-a'})
        assert forged.status_code == 403


def test_retired_account_routes_and_global_data_scope_are_unavailable(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        account(client, 'phone-a')
        for path in ['/api/v1/access/ownership', '/api/v1/access/migrate']:
            assert client.get(path, headers=ADMIN).status_code == 404
            assert client.post(path, headers=ADMIN, json={}).status_code == 404
        for path in ['/api/v1/session', '/api/v1/trips', '/api/v1/captures', '/api/v1/editor/dumps', '/api/v1/export']:
            assert client.get(path, headers=ADMIN).status_code == 401
        assert client.post('/api/v1/trips', headers=ADMIN, json={**TRIP,'device_id':'phone-a'}).status_code == 401


def test_existing_paired_capture_continuations_and_acknowledgements_survive_restart(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        target, _, browser = account(client, 'emulator')
        producer, phone, other = account(client, 'phone')
        first = {**capture('phone',100),'session_id':9,'upload_id':100,'chunk_index':0,'chunk_count':2}
        second = {**first,'id':101,'chunk_index':1}
        assert client.post('/api/v1/captures',headers=phone,json=first).status_code == 201
        # A pre-existing assigned batch can still finish from its accepted producer.
        with sqlite3.connect(tmp_path/'c4.sqlite3') as db:
            db.execute('UPDATE records SET owner_id=?',(target,))
            db.execute('UPDATE editor_dumps SET owner_id=?',(target,))
            db.execute('INSERT INTO migrated_record_producers VALUES (?,?,?,?)',('capture','phone',100,producer))
            db.execute('INSERT INTO migrated_capture_groups VALUES (?,?,?,?)',('phone',100,producer,target))
        assert client.post('/api/v1/captures',headers=phone,json=first).status_code == 200
        assert client.post('/api/v1/captures',headers=phone,json=second).status_code == 201
        dump = client.get('/api/v1/editor/dumps',headers=browser).json()[0]
        assert dump['origin']['complete'] and dump['origin']['received_chunks'] == 2
        assert client.get('/api/v1/editor/dumps',headers=other).json() == []
    with TestClient(create_app(tmp_path,'test')) as client:
        browser={'Authorization':'Bearer '+client.post('/api/v1/access/login',headers=ADMIN,json={'account_id':target}).json()['token']}
        assert len(client.get('/api/v1/editor/dumps',headers=browser).json()) == 1
        assert client.post('/api/v1/captures',headers=phone,json=first).status_code == 200
