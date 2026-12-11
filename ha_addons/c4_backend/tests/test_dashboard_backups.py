import hashlib
import json
import uuid

import pytest
from fastapi.testclient import TestClient
from paired_client import paired_session

from app.main import create_app
from test_pairing import ADMIN, bearer, request_pairing

PATH = '/api/v1/dashboard-backups'


def test_favorites_only_cloud_roundtrip(tmp_path):
    root = json.loads(backup()['document'])
    root.update(version=3, sections=['favorites'], widgets=[], overlays=[],
                favoriteSignals=[{'dbc': 'a'*64, 'bus': 'Confort',
                                  'signal': '182:SPEED', 'name': 'Ma vitesse'}])
    root.pop('pages'); root.pop('selectedPage')
    document = json.dumps(root, ensure_ascii=False)
    payload = {**backup(), 'document': document,
               'sha256': hashlib.sha256(document.encode()).hexdigest()}
    with TestClient(create_app(tmp_path, 'test')) as client:
        _, phone, browser = paired_session(client, 'phone-123')
        created = client.post(PATH, headers=browser, json=payload)
        assert created.status_code == 201, created.text
        items = client.get(PATH, headers=browser, params={'device_id': 'phone-123'}).json()['items']
        assert items[0]['sections'] == ['favorites']
        saved = client.get(PATH+'/'+payload['id'], headers=browser, params={'device_id':'phone-123'})
        assert saved.json()['document'] == document


@pytest.mark.parametrize('favorites', [None, {}, [{'dbc':'a'*64,'bus':'invalid','signal':'x','name':'X'}],
    [{'dbc':'bad','bus':'Confort','signal':'x','name':'X'}],
    [{'dbc':'a'*64,'bus':'Confort','signal':'x','name':' '}],
    [{'dbc':'a'*64,'bus':'Confort','signal':'x','name':'X'}]*2])
def test_reject_invalid_favorites(favorites):
    from app.dashboard_backups import document_sections
    root = json.loads(backup()['document'])
    root.update(version=3, sections=['pages','overlays','favorites'], favoriteSignals=favorites)
    with pytest.raises(ValueError):
        document_sections(json.dumps(root))


def backup(**changes):
    document = json.dumps({'format': 'CANorama.dashboard', 'version': 2, 'columns': 8,
                           'rows': 5, 'pages': [{'id': 'home', 'name': 'Accueil'}],
                           'selectedPage': 'home', 'widgets': [], 'overlays': [],
                           'future': {'retain': 'é\\n'}}, ensure_ascii=False, indent=2)
    return dict(id=str(uuid.uuid4()), device_id='phone-123', name='Tableau été', document=document,
                sha256=hashlib.sha256(document.encode()).hexdigest(), **changes)


def accept(client):
    identifier = request_pairing(client)
    assert client.post(f'/api/v1/access/requests/{identifier}/accept', headers=ADMIN).status_code == 200


def test_snapshot_device_authorization_exact_replay_and_restart(tmp_path):
    payload = backup()
    with TestClient(create_app(tmp_path, 'test')) as client:
        pending = request_pairing(client)
        assert client.post(PATH, headers=bearer(), json=payload).status_code == 401
        assert client.post(f'/api/v1/access/requests/{pending}/accept', headers=ADMIN).status_code == 200
        for headers in ({}, {'Authorization': 'Bearer wrong'}):
            assert client.get(PATH, headers=headers, params={'device_id': 'phone-123'}).status_code == 401
        created = client.post(PATH, headers=bearer(), json=payload)
        assert created.status_code == 201
        assert created.json() == {'id': payload['id'], 'sha256': payload['sha256'], 'created': True}
        assert client.post(PATH, headers=bearer(), json=payload).json()['created'] is False
        assert client.post(PATH, headers=bearer(), json={**payload, 'name': 'changed'}).status_code == 409
        changed = payload['document'] + '\n'
        assert client.post(PATH, headers=bearer(), json={**payload, 'document':changed,
            'sha256':hashlib.sha256(changed.encode()).hexdigest()}).status_code == 409
        assert client.post(PATH, headers=bearer(), json={**payload, 'device_id': 'other'}).status_code == 403
        for path in (PATH, PATH + '/' + payload['id']):
            assert client.get(path, headers=bearer(), params={'device_id': 'other'}).status_code == 403
            assert client.get(path, headers=bearer(), params=[('device_id','phone-123'), ('device_id','other')]).status_code == 403
        assert client.get('/api/v1/trips', headers=bearer()).status_code == 401
        assert client.delete(PATH + '/' + payload['id'], headers=bearer()).status_code == 401
    with TestClient(create_app(tmp_path, 'test')) as client:
        items = client.get(PATH, headers=bearer(), params={'device_id': 'phone-123'}).json()['items']
        assert len(items) == 1
        item = items[0]
        assert item['size'] == len(payload['document'].encode())
        assert item['sections'] == ['pages', 'overlays']
        assert item['created_at'].endswith('Z')
        account_id = client.get('/api/v1/access', headers=ADMIN).json()['accounts'][0]['id']
        login = client.post('/api/v1/access/login', headers=ADMIN, json={'account_id': account_id})
        browser = {'Authorization': 'Bearer ' + login.json()['token']}
        assert client.get(PATH, headers=ADMIN, params={'device_id':'phone-123'}).status_code == 401
        for headers in (bearer(), browser):
            response = client.get(PATH + '/' + payload['id'], headers=headers, params={'device_id':'phone-123'})
            assert response.status_code == 200
            assert response.json()['document'] == payload['document']
            assert response.headers['cache-control'] == 'no-store'


@pytest.mark.parametrize('change', [
    {'sha256': '0'*64}, {'sha256': 'A'*64}, {'id': 'invalid'}, {'name': ''}, {'name': 'x'*81},
    {'document': '[]'}, {'document': '{"format":"wrong"}'}, {'document': '{'},
    {'document': '{"format":"CANorama.dashboard","version":true}'},
])
def test_invalid_snapshot(tmp_path, change):
    with TestClient(create_app(tmp_path, 'test')) as client:
        _, phone, browser = paired_session(client, 'phone-123')
        payload = {**backup(), **change}
        assert client.post(PATH, headers=browser, json=payload).status_code == 422


def test_document_validation_limits_and_listing(tmp_path, monkeypatch):
    with TestClient(create_app(tmp_path, 'test')) as client:
        _, phone, browser = paired_session(client, 'phone-123')
        for edits in ({'sections': []}, {'sections':['pages','pages']}, {'rows':4},
                      {'widgets':{}}, {'pages':[]}, {'widgets':[{'x':8}]},
                      {'widgets':[{'id':'w'}]}, {'overlayPositions':{'ghost':None}},
                      {'overlays':[{'id':'o','type':'speed'}], 'overlayPositions':{'o':{'anchor':'top_right','x':2,'y':0}}},
                      {'sections':['overlays'], 'widgets':[{}]}):
            payload = backup()
            root = json.loads(payload['document']); root.update(edits)
            payload['document'] = json.dumps(root)
            payload['sha256'] = hashlib.sha256(payload['document'].encode()).hexdigest()
            assert client.post(PATH, headers=browser, json=payload).status_code == 422
        # Exercise the actual boundary branches without allocating a 64 MiB request.
        with monkeypatch.context() as limits:
            limits.setattr('app.dashboard_backups.MAX_DOCUMENT', 1024)
            limits.setattr('app.main.MAX_ENVELOPE', 4096)
            payload = backup(); payload['document'] += ' ' * 1024
            payload['sha256'] = hashlib.sha256(payload['document'].encode()).hexdigest()
            assert client.post(PATH, headers=browser, json=payload).status_code == 422
            assert client.post(PATH, headers=browser, content=b'x'*4097).status_code == 413
        # A document above the general 2MiB JSON-envelope limit remains accepted.
        payload = backup(); root = json.loads(payload['document'])
        root['padding'] = 'x'*(3*1024*1024); payload['document'] = json.dumps(root)
        payload['sha256'] = hashlib.sha256(payload['document'].encode()).hexdigest()
        assert len(payload['document'].encode()) > 2*1024*1024
        assert client.post(PATH, headers=browser, json=payload).status_code == 201
        for _ in range(101):
            assert client.post(PATH, headers=browser, json=backup()).status_code == 201
        listing = client.get(PATH, headers=browser, params={'device_id':'phone-123'})
        assert len(listing.json()['items']) == 100
        assert len(listing.content) < 256*1024
        assert client.get(PATH, headers=browser).status_code == 403
        assert client.get(PATH+'/not-uuid', headers=browser, params={'device_id':'phone-123'}).status_code == 422
        assert client.get(PATH+'/'+str(uuid.uuid4()), headers=browser, params={'device_id':'phone-123'}).status_code == 404


def test_legacy_and_partial_documents_keep_exact_bytes(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        _, phone, browser = paired_session(client, 'phone-123')
        for root, sections in [
            ({'format':'CANorama.dashboard','version':1,'columns':8,'rows':5,'widgets':[], 'overlays':[]}, ['pages','overlays']),
            ({'format':'CANorama.dashboard','version':2,'columns':8,'rows':5,'widgets':[], 'overlays':[], 'sections':['overlays']}, ['overlays']),
        ]:
            payload = backup(); payload['document'] = '\ufeff' + json.dumps(root) + '\n'
            payload['sha256'] = hashlib.sha256(payload['document'].encode()).hexdigest()
            assert client.post(PATH, headers=browser, json=payload).status_code == 201
            assert client.get(PATH+'/'+payload['id'], headers=browser, params={'device_id':'other'}).status_code == 403
            assert client.get(PATH+'/'+payload['id'], headers=browser, params={'device_id':'phone-123'}).json()['document'] == payload['document']
            assert client.get(PATH, headers=browser, params={'device_id':'phone-123'}).json()['items'][0]['sections'] == sections


def test_browser_accounts_only_access_their_own_device_backups(tmp_path):
    from test_ownership import account
    with TestClient(create_app(tmp_path, 'test')) as client:
        _, _, browser_a = account(client, 'phone-a')
        _, _, browser_b = account(client, 'phone-b')
        payload = {**backup(), 'device_id':'phone-a'}
        assert client.post(PATH, headers=browser_a, json=payload).status_code == 201
        assert client.post(PATH, headers=browser_b, json=payload).status_code == 403
        for path in (PATH, PATH+'/'+payload['id']):
            assert client.get(path, headers=browser_a, params={'device_id':'phone-a'}).status_code == 200
            assert client.get(path, headers=browser_b, params={'device_id':'phone-a'}).status_code == 403
            assert client.get(path, headers=browser_a, params={'device_id':'phone-b'}).status_code == 403
            assert client.get(path, headers=ADMIN, params={'device_id':'phone-a'}).status_code == 401


def test_full_64_page_capacity_and_recovered_metadata(tmp_path):
    from app.dashboard_backups import document_sections
    root = json.loads(backup()['document'])
    root['pages'] = [{'id': f'page-{page}', 'title': f'Page {page}'} for page in range(64)]
    root['selectedPage'] = 'page-0'
    root['widgets'] = [
        {'id': f'w-{page}-{cell}', 'type': 'digital', 'page': f'page-{page}',
         'x': cell % 8, 'y': cell // 8, 'w': 1, 'h': 1}
        for page in range(64) for cell in range(40)
    ]
    assert len(root['widgets']) == 2560
    document = json.dumps(root)
    payload = {**backup(), 'document': document, 'sha256': hashlib.sha256(document.encode()).hexdigest()}
    with TestClient(create_app(tmp_path, 'test')) as client:
        _, phone, browser = paired_session(client, 'phone-123')
        response = client.post(PATH, headers=browser, json=payload)
        assert response.status_code == 201, response.text
        saved = client.get(PATH+'/'+payload['id'], headers=browser, params={'device_id':'phone-123'})
        assert saved.json()['document'] == document
    # Recovery metadata remains exportable, but cannot bypass the widget cap.
    root['pages'].extend({'id': f'page-{n}', 'title': 'Recovered'} for n in range(64, 2624))
    assert document_sections(json.dumps(root)) == ['pages', 'overlays']
    root['widgets'].append({'id': 'overflow', 'type': 'digital', 'page': 'page-64'})
    with pytest.raises(ValueError):
        document_sections(json.dumps(root))
    root['widgets'].pop()
    root['pages'].append({'id': 'page-overflow'})
    with pytest.raises(ValueError):
        document_sections(json.dumps(root))


def test_display_only_limit_constants_match_android():
    from app.dashboard_backups import MAX_DOCUMENT, MAX_ENVELOPE
    from app.main import MAX_BODY
    assert MAX_DOCUMENT == 32 * 1024 * 1024
    assert MAX_ENVELOPE == 64 * 1024 * 1024 + 64 * 1024
    assert MAX_BODY == 2 * 1024 * 1024
    from pathlib import Path
    android = Path(__file__).parents[3] / 'android/app/src/com/fensoft/c4'
    assert 'WIRE_LIMIT=64*1024*1024+64*1024' in (android / 'DashboardCloudClient.java').read_text(encoding='utf-8')
    assert 'MAX_BYTES=32*1024*1024' in (android / 'DashboardBackup.java').read_text(encoding='utf-8')
