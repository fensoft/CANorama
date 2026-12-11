import base64
import hashlib
import sqlite3

import pytest
from fastapi.testclient import TestClient

from app.main import create_app
from app.store import Store
from app.pairing import Pairing, DeviceInfo
from test_ownership import account

ADMIN = {'Authorization': 'Bearer test', 'X-C4-MCP-Management': '1'}
URL = 'https://ha.example.invalid'
RESOURCE = URL + '/api/c4_vts/mcp'
REDIRECT = 'http://127.0.0.1:8124/callback'
VERIFIER = 'v' * 64
CHALLENGE = base64.urlsafe_b64encode(hashlib.sha256(VERIFIER.encode()).digest()).decode().rstrip('=')


def service(tmp_path, monkeypatch):
    from app.mcp_auth import McpManager
    store = Store(tmp_path)
    pairing = Pairing(store)
    clock = [1000.0]
    manager = McpManager(store, pairing, clock=lambda: clock[0])
    # Produce accepted account through the existing actual pairing implementation.
    token = 'phone-token-' + 'a' * 40
    pending, _ = pairing.submit(token, DeviceInfo(device_id='phone', device_name='Phone').model_dump())
    accepted = pairing.decide(pending['id'], True)
    identity = accepted['id']
    manager.configure(True, identity, URL)
    return manager, identity, clock


def register(manager):
    return manager.register({'client_name': 'Test client', 'redirect_uris': [REDIRECT],
                             'token_endpoint_auth_method': 'none'})['client_id']


def authorize(manager, identity, client_id):
    pending = manager.begin_authorization({'client_id': client_id, 'redirect_uri': REDIRECT,
        'response_type': 'code', 'state': 'opaque-client-state', 'scope': 'canorama.read',
        'resource': RESOURCE, 'code_challenge': CHALLENGE, 'code_challenge_method': 'S256'})
    manager.decide(pending['id'], True, identity)
    redirect = manager.poll(pending['ticket'])['redirect_uri']
    from urllib.parse import urlsplit, parse_qs
    query = parse_qs(urlsplit(redirect).query)
    assert query['state'] == ['opaque-client-state']
    return query['code'][0]


def test_manual_tokens_persist_are_hashed_read_only_and_revocable(tmp_path, monkeypatch):
    manager, identity, clock = service(tmp_path, monkeypatch)
    result = manager.issue_manual('Codex', identity)
    assert manager.resolve(result['token']) == identity
    assert result['token'] not in (tmp_path / 'c4.sqlite3').read_bytes().decode('latin1')
    from app.mcp_auth import McpManager
    again = McpManager(manager.store, manager.pairing, clock=lambda: clock[0])
    assert again.resolve(result['token']) == identity
    assert all('token' not in row for row in manager.tokens())
    manager.revoke(result['id'])
    assert again.resolve(result['token']) is None
    other = manager.issue_manual('Other', identity)
    manager.configure(False, identity, URL)
    assert manager.resolve(other['token']) is None


def test_oauth_code_pkce_audience_state_replay_and_refresh_rotation(tmp_path, monkeypatch):
    manager, identity, clock = service(tmp_path, monkeypatch)
    client_id = register(manager)
    code = authorize(manager, identity, client_id)
    form = {'grant_type': 'authorization_code', 'code': code, 'client_id': client_id,
            'redirect_uri': REDIRECT, 'code_verifier': VERIFIER, 'resource': RESOURCE}
    for bad in ({'code_verifier': 'x' * 64}, {'resource': URL + '/other'},
                {'redirect_uri': 'http://127.0.0.1:8124/other'}, {'client_id': 'foreign'}):
        with pytest.raises(ValueError):
            manager.exchange({**form, **bad})
    tokens = manager.exchange(form)
    assert manager.resolve(tokens['access_token']) == identity
    assert manager.resolve(tokens['refresh_token']) is None
    with pytest.raises(ValueError):
        manager.exchange(form)
    refresh = {'grant_type': 'refresh_token', 'client_id': client_id,
               'refresh_token': tokens['refresh_token'], 'resource': RESOURCE}
    rotated = manager.exchange(refresh)
    assert rotated['refresh_token'] != tokens['refresh_token']
    assert manager.resolve(rotated['access_token']) == identity
    with pytest.raises(ValueError):
        manager.exchange(refresh)
    manager.revoke_value(rotated['refresh_token'], client_id)
    assert manager.resolve(rotated['access_token']) is None


def test_oauth_never_accepts_redirect_wildcards_weak_pkce_or_foreign_resource(tmp_path, monkeypatch):
    manager, identity, _ = service(tmp_path, monkeypatch)
    for redirect in ('https://app.invalid/*', 'https://user:pass@app.invalid/cb',
                     'http://public.invalid/cb', 'javascript:alert(1)', 'https://app.invalid/cb#fragment'):
        with pytest.raises(ValueError):
            manager.register({'redirect_uris': [redirect]})
    client_id = register(manager)
    params = {'client_id': client_id, 'redirect_uri': REDIRECT, 'response_type': 'code',
              'resource': RESOURCE, 'code_challenge': CHALLENGE, 'code_challenge_method': 'S256'}
    for bad in ({'code_challenge_method': 'plain'}, {'code_challenge': 'short'},
                {'resource': 'https://else.invalid/mcp'}, {'scope': 'write'},
                {'redirect_uri': 'http://127.0.0.1:8125/callback'}):
        with pytest.raises(ValueError):
            manager.begin_authorization({**params, **bad})


def test_expiry_denial_and_deleted_account(tmp_path, monkeypatch):
    manager, identity, clock = service(tmp_path, monkeypatch)
    issued = manager.issue_manual('expires', identity)
    clock[0] += 91 * 86400
    assert manager.resolve(issued['token']) is None
    clock[0] = 1000
    client_id = register(manager)
    pending = manager.begin_authorization({'client_id': client_id, 'redirect_uri': REDIRECT,
        'response_type': 'code', 'resource': RESOURCE, 'code_challenge': CHALLENGE, 'code_challenge_method': 'S256'})
    manager.decide(pending['id'], False, identity)
    assert 'access_denied' in manager.poll(pending['ticket'])['redirect_uri']
    issued = manager.issue_manual('deleted', identity)
    with manager.store.connection() as db:
        db.execute('DELETE FROM paired_accounts WHERE id=?', (identity,))
    assert manager.resolve(issued['token']) is None


def test_admin_settings_cannot_be_changed_with_browser_device_or_mcp_tokens(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        identity, device, browser = account(client, 'phone-a')
        for headers in ({}, device, browser):
            assert client.get('/api/v1/mcp-admin', headers=headers).status_code == 401
        assert client.get('/api/v1/mcp-admin', headers=ADMIN).status_code == 200
        assert client.put('/api/v1/mcp-admin', headers=ADMIN, json={
            'enabled': True, 'account_id': identity, 'public_url': URL}).status_code == 200
        issued = client.post('/api/v1/mcp-admin/tokens', headers=ADMIN,
                              json={'account_id': identity, 'label': 'Test'}).json()
        mcp = {'Authorization': 'Bearer ' + issued['token'], 'Accept': 'application/json, text/event-stream'}
        assert client.post('/api/v1/mcp', headers=mcp, json={
            'jsonrpc': '2.0', 'id': 1, 'method': 'ping'}).status_code == 200
        assert client.get('/api/v1/mcp-admin', headers=mcp).status_code == 401
        assert client.post('/api/v1/editor/dbcs', headers=mcp, json={}).status_code == 401
        assert client.put('/api/v1/mcp-admin', headers={'Authorization': 'Bearer test'}, json={
            'enabled': False, 'account_id': identity, 'public_url': URL}).status_code == 403


def test_http_oauth_discovery_consent_exchange_and_own_data_only(tmp_path):
    import re
    from urllib.parse import urlsplit, parse_qs
    with TestClient(create_app(tmp_path, 'test')) as client:
        identity, _, browser = account(client, 'phone-a')
        assert client.put('/api/v1/mcp-admin', headers=ADMIN, json={
            'enabled': True, 'account_id': identity, 'public_url': URL}).status_code == 200
        unauth = client.post('/api/v1/mcp', json={'jsonrpc': '2.0', 'id': 1, 'method': 'ping'})
        assert unauth.status_code == 401 and 'resource_metadata="https://' in unauth.headers['WWW-Authenticate']
        resource = client.get('/api/v1/mcp-oauth/resource-metadata').json()
        metadata = client.get('/api/v1/mcp-oauth/server-metadata').json()
        assert resource['resource'] == RESOURCE
        assert metadata['code_challenge_methods_supported'] == ['S256']
        registration = client.post('/api/v1/mcp-oauth/register', json={
            'client_name': '<script>not executable</script>', 'redirect_uris': [REDIRECT]})
        assert registration.status_code == 201
        cid = registration.json()['client_id']
        params = {'client_id': cid, 'redirect_uri': REDIRECT, 'response_type': 'code',
                  'resource': RESOURCE, 'state': 'client-state', 'code_challenge': CHALLENGE,
                  'code_challenge_method': 'S256'}
        page = client.get('/api/v1/mcp-oauth/authorize', params=params)
        assert page.status_code == 200 and '<script>not executable</script>' not in page.text
        assert "frame-ancestors 'none'" in page.headers['Content-Security-Policy']
        ticket = re.search(r'const ticket=("[^"]+")', page.text)[1]
        import json
        ticket = json.loads(ticket)
        assert client.post('/api/v1/mcp-oauth/wait', json={'ticket': ticket}).json()['status'] == 'pending'
        pending = client.get('/api/v1/mcp-admin', headers=ADMIN).json()['pending'][0]
        assert client.post('/api/v1/mcp-admin/decisions/' + pending['id'], headers=browser,
                           json={'approved': True, 'account_id': identity}).status_code == 401
        assert client.post('/api/v1/mcp-admin/decisions/' + pending['id'], headers=ADMIN,
                           json={'approved': True, 'account_id': identity}).status_code == 204
        result = client.post('/api/v1/mcp-oauth/wait', json={'ticket': ticket}).json()
        code = parse_qs(urlsplit(result['redirect_uri']).query)['code'][0]
        tokens = client.post('/api/v1/mcp-oauth/token', data={
            'grant_type': 'authorization_code', 'code': code, 'client_id': cid,
            'redirect_uri': REDIRECT, 'code_verifier': VERIFIER, 'resource': RESOURCE})
        assert tokens.status_code == 200 and tokens.headers['Cache-Control'].endswith('no-store')
        auth = {'Authorization': 'Bearer ' + tokens.json()['access_token'],
                'Accept': 'application/json, text/event-stream'}
        result = client.post('/api/v1/mcp', headers=auth,
            json={'jsonrpc': '2.0', 'id': 1, 'method': 'tools/call', 'params': {'name': 'list_dashboard_backups'}})
        assert result.status_code == 200 and not result.json()['result']['isError']


def test_local_export_import_is_explicit_owned_and_preserves_exact_text(tmp_path):
    import json
    document = json.dumps({'format': 'CANorama.dashboard', 'version': 1, 'columns': 8, 'rows': 5,
                           'widgets': [], 'overlays': []}, indent=2) + '\n'
    with TestClient(create_app(tmp_path, 'test')) as client:
        identity, _, _ = account(client, 'phone-a')
        other, _, _ = account(client, 'phone-b')
        client.put('/api/v1/mcp-admin', headers=ADMIN, json={'enabled': True, 'account_id': identity, 'public_url': URL})
        imported = client.post('/api/v1/mcp-admin/backups/import', headers=ADMIN,
                               json={'account_id': identity, 'name': 'Local export', 'document': document})
        assert imported.status_code == 201
        replay = client.post('/api/v1/mcp-admin/backups/import', headers=ADMIN,
                             json={'account_id': identity, 'name': 'Local export', 'document': document})
        assert replay.status_code == 200 and replay.json()['id'] == imported.json()['id']
        assert not replay.json()['created']
        own = client.post('/api/v1/mcp-admin/tokens', headers=ADMIN, json={'account_id': identity, 'label': 'Own'}).json()['token']
        foreign = client.post('/api/v1/mcp-admin/tokens', headers=ADMIN, json={'account_id': other, 'label': 'Other'}).json()['token']
        def read(token, name, args):
            return client.post('/api/v1/mcp', headers={'Authorization': 'Bearer ' + token,
                'Accept': 'application/json, text/event-stream'}, json={'jsonrpc': '2.0', 'id': 1,
                'method': 'tools/call', 'params': {'name': name, 'arguments': args}}).json()['result']
        assert read(own, 'read_dashboard_backup', {'backup_id': imported.json()['id']})['structuredContent']['text'] == document
        assert read(foreign, 'read_dashboard_backup', {'backup_id': imported.json()['id']})['isError']


def test_refresh_reuse_revokes_the_rotated_family(tmp_path, monkeypatch):
    manager, identity, _ = service(tmp_path, monkeypatch)
    cid = register(manager)
    code = authorize(manager, identity, cid)
    tokens = manager.exchange({'grant_type': 'authorization_code', 'client_id': cid,
        'code': code, 'redirect_uri': REDIRECT, 'code_verifier': VERIFIER, 'resource': RESOURCE})
    form = {'grant_type': 'refresh_token', 'client_id': cid, 'refresh_token': tokens['refresh_token'], 'resource': RESOURCE}
    rotated = manager.exchange(form)
    with pytest.raises(ValueError):
        manager.exchange(form)
    assert manager.resolve(rotated['access_token']) is None


def test_unapproved_registration_flood_cannot_permanently_fill_client_store(tmp_path, monkeypatch):
    manager, identity, clock = service(tmp_path, monkeypatch)
    approved_id = register(manager)
    code = authorize(manager, identity, approved_id)
    manager.exchange({'grant_type': 'authorization_code', 'client_id': approved_id,
        'code': code, 'redirect_uri': REDIRECT, 'code_verifier': VERIFIER, 'resource': RESOURCE})
    monkeypatch.setattr(manager, '_rate', lambda *_: None)
    for _ in range(140):
        register(manager)
    assert len(manager.clients()) <= 128
    assert any(c['client_id'] == approved_id for c in manager.clients())
    newcomer = register(manager)
    assert newcomer != approved_id


@pytest.mark.parametrize('identity', ['', 'legacy', 'f' * 32, None])
def test_unassigned_and_missing_accounts_cannot_receive_mcp_grants(tmp_path, monkeypatch, identity):
    manager, _, _ = service(tmp_path, monkeypatch)
    with pytest.raises(ValueError):
        manager.configure(True, identity, URL)
    with pytest.raises(ValueError):
        manager.issue_manual('Unassigned', identity)
    from app.mcp_auth import McpManager
    with pytest.raises(ValueError):
        McpManager(manager.store, manager.pairing, 'configured-' + 'a' * 40, identity)


@pytest.mark.parametrize('identity', ['', 'legacy', 'f' * 32])
def test_stale_unassigned_credentials_fail_closed_without_owner_fallback(tmp_path, monkeypatch, identity):
    manager, owner, _ = service(tmp_path, monkeypatch)
    grant = manager.issue_manual('Stale', owner)
    with manager.store.connection() as db:
        db.execute('UPDATE mcp_credentials SET owner_id=? WHERE id=?', (identity, grant['id']))
    assert manager.authorization(grant['token']) is None
    assert manager.resolve(grant['token']) is None
