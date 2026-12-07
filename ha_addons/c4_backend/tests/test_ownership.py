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
        assert client.get('/api/v1/captures', headers=ADMIN).json() == []
        forged = client.post('/api/v1/trips', headers=other, json={**TRIP, 'id': 99, 'device_id': 'phone-a'})
        assert forged.status_code == 403


def test_migration_is_atomic_idempotent_and_preserves_files_and_recovery(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        identity, emulator, browser = account(client, 'emulator')
        _, phone, other = account(client, 'phone')
        for headers, device in [(ADMIN, 'legacy'), (emulator, 'emulator'), (phone, 'phone')]:
            assert client.post('/api/v1/trips', headers=headers, json={**TRIP, 'device_id': device}).status_code == 201
        client.post('/api/v1/captures', headers=phone, json=capture('phone'))
        client.post('/api/v1/editor/dumps/import', headers=ADMIN, json=DUMP)
        files = {str(p.relative_to(tmp_path)): p.read_bytes() for p in (tmp_path / 'editor/dumps').iterdir()}
        files.update({str(p.relative_to(tmp_path)): p.read_bytes() for p in (tmp_path / 'captures').iterdir()})
        totals = client.get('/api/v1/access/ownership', headers=ADMIN).json()['totals']
        assert totals == {'trips': 3, 'captures': 1, 'dumps': 2}
        payload = {'account_id': identity, 'operation_id': 'a' * 32, 'expected_totals': totals}
        assert client.post('/api/v1/access/migrate', headers=phone, json=payload).status_code == 401
        wrong = client.post('/api/v1/access/migrate', headers=ADMIN, json={**payload, 'expected_totals': {**totals, 'trips': 999}})
        assert wrong.status_code == 409
        result = client.post('/api/v1/access/migrate', headers=ADMIN, json=payload)
        assert result.status_code == 200, result.text
        assert result.json()['totals'] == totals
        assert len(client.get('/api/v1/trips', headers=browser).json()) == 3
        assert client.get('/api/v1/trips', headers=other).json() == []
        assert client.get('/api/v1/trips', headers=ADMIN).json() == []
        assert len(client.get('/api/v1/editor/dumps', headers=browser).json()) == 2
        assert client.get('/api/v1/editor/dumps', headers=other).json() == []
        assert client.post('/api/v1/trips', headers=phone, json={**TRIP, 'device_id': 'phone'}).status_code == 200
        for name, content in files.items():
            assert (tmp_path / name).read_bytes() == content
        assert list((tmp_path / 'ownership_backups').glob('*.sqlite3'))
        assert client.post('/api/v1/trips', headers=phone, json={**TRIP, 'id': 8, 'device_id': 'phone'}).status_code == 201
        assert client.post('/api/v1/access/migrate', headers=ADMIN, json=payload).json() == result.json()
        assert len(client.get('/api/v1/trips', headers=other).json()) == 1
    with TestClient(create_app(tmp_path, 'test')) as client:
        login = client.post('/api/v1/access/login', headers=ADMIN, json={'account_id': identity}).json()
        browser = {'Authorization': 'Bearer ' + login['token']}
        assert len(client.get('/api/v1/trips', headers=browser).json()) == 3
        assert len(client.get('/api/v1/editor/dumps', headers=browser).json()) == 2
        with sqlite3.connect(tmp_path / 'c4.sqlite3') as db:
            assert db.execute('SELECT COUNT(*) FROM records').fetchone()[0] == 5


def test_partial_capture_migrated_to_emulator_can_finish_without_mixing_new_batches(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        target, _, browser = account(client, 'emulator')
        _, phone, other = account(client, 'phone')
        first = {**capture('phone', 100), 'session_id': 9, 'upload_id': 100, 'chunk_index': 0, 'chunk_count': 2}
        second = {**first, 'id': 101, 'chunk_index': 1}
        assert client.post('/api/v1/captures', headers=phone, json=first).status_code == 201
        totals = client.get('/api/v1/access/ownership', headers=ADMIN).json()['totals']
        assert client.post('/api/v1/access/migrate', headers=ADMIN, json={
            'account_id': target, 'operation_id': 'b' * 32, 'expected_totals': totals}).status_code == 200
        assert client.post('/api/v1/captures', headers=phone, json=first).status_code == 200
        assert client.post('/api/v1/captures', headers=phone, json=second).status_code == 201
        dump = client.get('/api/v1/editor/dumps', headers=browser).json()[0]
        assert dump['origin']['complete'] and dump['origin']['received_chunks'] == 2
        assert client.get('/api/v1/editor/dumps', headers=other).json() == []
        fresh = {**first, 'id': 200, 'upload_id': 200}
        assert client.post('/api/v1/captures', headers=phone, json=fresh).status_code == 201
        assert len(client.get('/api/v1/editor/dumps', headers=other).json()) == 1
        assert client.delete('/api/v1/editor/dumps/' + dump['id'], headers=browser).status_code == 204
        assert len(client.get('/api/v1/captures', headers=other).json()) == 1
    with TestClient(create_app(tmp_path, 'test')) as client:
        assert client.get('/health').status_code == 200
