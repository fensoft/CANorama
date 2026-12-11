"""Explicit multi-account grants remain bounded to HA-approved paired devices."""
import json
from urllib.parse import parse_qs, urlsplit

import pytest
from fastapi.testclient import TestClient

from app.main import create_app
from app.mcp_auth import McpManager, digest
from app.pairing import DeviceInfo
from test_mcp_auth import service, register, CHALLENGE, VERIFIER, RESOURCE, REDIRECT, ADMIN, URL
from test_ownership import account


def extra(manager, name='phone-b'):
    pending, _ = manager.pairing.submit('token-' + name + 'a' * 40,
        DeviceInfo(device_id=name, device_name=name).model_dump())
    return manager.pairing.decide(pending['id'], True)['id']


def consent(manager, primary, selected=None, injected=None):
    cid = register(manager)
    params = dict(client_id=cid, redirect_uri=REDIRECT, response_type='code', resource=RESOURCE,
                  code_challenge=CHALLENGE, code_challenge_method='S256')
    if injected:
        params.update(account_id=injected[0], account_ids=injected)
    pending = manager.begin_authorization(params)
    assert manager.poll(pending['ticket'])['status'] == 'pending'
    assert 'account_ids' not in manager.pending()[0]
    manager.decide(pending['id'], True, primary, account_ids=selected)
    code = parse_qs(urlsplit(manager.poll(pending['ticket'])['redirect_uri']).query)['code'][0]
    return cid, code


def exchange(manager, cid, code, **extra):
    return manager.exchange(dict(grant_type='authorization_code', client_id=cid, code=code,
        redirect_uri=REDIRECT, code_verifier=VERIFIER, resource=RESOURCE, **extra))


def test_rejecting_oauth_request_does_not_require_device_selection(tmp_path, monkeypatch):
    manager, _, _ = service(tmp_path, monkeypatch)
    cid = register(manager)
    pending = manager.begin_authorization(dict(client_id=cid, redirect_uri=REDIRECT,
        response_type='code', resource=RESOURCE, code_challenge=CHALLENGE,
        code_challenge_method='S256'))
    manager.decide(pending['id'], False)
    with manager.store.connection() as db:
        row=db.execute('SELECT status,owner_id FROM mcp_oauth_pending WHERE id=?',(pending['id'],)).fetchone()
        assert row['status']=='denied' and row['owner_id'] is None
        assert db.execute('SELECT COUNT(*) FROM mcp_credentials').fetchone()[0]==0


def test_old_single_credentials_migrate_without_default_widening(tmp_path, monkeypatch):
    manager, own, _ = service(tmp_path, monkeypatch)
    other = extra(manager)
    old = manager.issue_manual('Existing', own)
    with manager.store.connection() as db:
        # Reconstruct the actual pre-upgrade schema, preserving token digest/id.
        db.execute('ALTER TABLE mcp_credentials DROP COLUMN account_ids')
    restarted = McpManager(manager.store, manager.pairing, clock=manager.clock)
    assert restarted.authorization(old['token'])['account_ids'] == [own]
    restarted.configure(True, None, URL, account_ids=[own, other])
    assert restarted.settings()['account_ids'] == [own, other]
    assert restarted.authorization(old['token'])['account_ids'] == [own]
    assert restarted.tokens()[0]['account_ids'] == [own]


def test_manual_multi_grant_metadata_restart_and_every_member_revalidation(tmp_path, monkeypatch):
    manager, own, _ = service(tmp_path, monkeypatch)
    other = extra(manager)
    grant = manager.issue_manual('Both', account_ids=[other, own])
    assert grant['account_id'] == other and grant['account_ids'] == [other, own]
    restarted = McpManager(manager.store, manager.pairing, clock=manager.clock)
    assert restarted.authorization(grant['token'])['account_ids'] == [other, own]
    assert restarted.tokens()[0]['account_ids'] == [other, own]
    with manager.store.connection() as db:
        db.execute('DELETE FROM paired_accounts WHERE id=?', (own,))
    assert restarted.authorization(grant['token']) is None


@pytest.mark.parametrize('bad', [[], ['legacy'], [''], ['f' * 32], [None], 'all', ['*']])
def test_invalid_explicit_account_sets_cannot_issue_or_configure(tmp_path, monkeypatch, bad):
    manager, own, _ = service(tmp_path, monkeypatch)
    with pytest.raises(ValueError):
        manager.issue_manual('Invalid', own, account_ids=bad)
    with pytest.raises(ValueError):
        manager.configure(True, own, URL, account_ids=bad)


def test_duplicate_and_oversized_sets_fail_without_modifying_grant(tmp_path, monkeypatch):
    manager, own, _ = service(tmp_path, monkeypatch)
    grant = manager.issue_manual('Own', own)
    for selected in ([own, own], [own] * 17):
        with pytest.raises(ValueError):
            manager.update_accounts(grant['id'], selected)
    assert manager.authorization(grant['token'])['account_ids'] == [own]


def test_oauth_admin_selection_and_refresh_ignore_public_account_widening(tmp_path, monkeypatch):
    manager, own, _ = service(tmp_path, monkeypatch)
    other = extra(manager)
    third = extra(manager, 'phone-c')
    cid, code = consent(manager, own, [own, other], injected=[third])
    grant = exchange(manager, cid, code, account_ids=[third], account_id=third)
    assert manager.authorization(grant['access_token'])['account_ids'] == [own, other]
    manager.configure(True, third, URL)
    rotated = manager.exchange(dict(grant_type='refresh_token', client_id=cid,
        refresh_token=grant['refresh_token'], resource=RESOURCE, account_ids=[third]))
    assert manager.authorization(rotated['access_token'])['account_ids'] == [own, other]
    with manager.store.connection() as db:
        db.execute('DELETE FROM paired_accounts WHERE id=?', (other,))
    assert manager.authorization(rotated['access_token']) is None
    with pytest.raises(ValueError):
        manager.exchange(dict(grant_type='refresh_token', client_id=cid,
            refresh_token=rotated['refresh_token'], resource=RESOURCE))


def test_existing_oauth_family_edit_preserves_audience_revocation_and_rotation(tmp_path, monkeypatch):
    manager, own, _ = service(tmp_path, monkeypatch)
    other = extra(manager)
    cid, code = consent(manager, own)
    grant = exchange(manager, cid, code)
    with manager.store.connection() as db:
        access_id = db.execute('SELECT id FROM mcp_credentials WHERE digest=?', (digest(grant['access_token']),)).fetchone()[0]
    changed = manager.update_accounts(access_id, [other, own])
    assert changed['account_ids'] == [other, own]
    assert manager.authorization(grant['access_token'])['owner'] == other
    rotated = manager.exchange(dict(grant_type='refresh_token', client_id=cid,
        refresh_token=grant['refresh_token'], resource=RESOURCE))
    assert manager.authorization(rotated['access_token'])['account_ids'] == [other, own]
    assert manager.authorization(grant['access_token']) is None
    manager.update_accounts(access_id, [own])
    assert manager.authorization(rotated['access_token'])['account_ids'] == [own]
    with manager.store.connection() as db:
        rows = db.execute('SELECT account_ids,resource FROM mcp_credentials').fetchall()
        assert all(json.loads(row['account_ids']) == [own] and row['resource'] == RESOURCE for row in rows)
    manager.revoke(access_id)
    manager.update_accounts(access_id, [own, other])
    assert manager.authorization(rotated['access_token']) is None
    with pytest.raises(ValueError):
        manager.update_accounts('configured', [own, other])


def test_multi_grant_management_requires_privileged_plane(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        own, device, browser = account(client, 'phone-a')
        other, _, _ = account(client, 'phone-b')
        configured = client.put('/api/v1/mcp-admin', headers=ADMIN,
            json=dict(enabled=True, public_url=URL, account_ids=[own, other]))
        assert configured.status_code == 200 and configured.json()['account_id'] == own
        issued = client.post('/api/v1/mcp-admin/tokens', headers=ADMIN,
            json=dict(label='Both', account_ids=[own, other]))
        assert issued.status_code == 201
        grant = issued.json()
        path = '/api/v1/mcp-admin/tokens/' + grant['id'] + '/accounts'
        mcp = {'Authorization': 'Bearer ' + grant['token']}
        for headers in ({}, device, browser, mcp):
            assert client.put(path, headers=headers, json={'account_ids': [other]}).status_code == 401
        assert client.put(path, headers={'Authorization': 'Bearer test'},
                          json={'account_ids': [other]}).status_code == 403
        edited = client.put(path, headers=ADMIN, json={'account_ids': [other]})
        assert edited.status_code == 200 and edited.json()['account_ids'] == [other]
        listing = client.get('/api/v1/mcp-admin', headers=ADMIN).json()['tokens']
        assert listing[0]['account_ids'] == [other]


@pytest.mark.parametrize('stored', ['null', '[]', '{}', '"all"', '[null]', 'not-json'])
def test_corrupt_explicit_lists_never_fall_back_to_primary(tmp_path, monkeypatch, stored):
    manager, own, _ = service(tmp_path, monkeypatch)
    grant = manager.issue_manual('Own', own)
    with manager.store.connection() as db:
        db.execute('UPDATE mcp_credentials SET account_ids=? WHERE id=?', (stored, grant['id']))
    assert manager.authorization(grant['token']) is None


def test_old_oauth_code_and_refresh_keep_single_account_after_upgrade(tmp_path, monkeypatch):
    manager, own, _ = service(tmp_path, monkeypatch)
    other = extra(manager)
    cid, code = consent(manager, own)
    with manager.store.connection() as db:
        row = db.execute('SELECT body FROM mcp_oauth_codes WHERE digest=?', (digest(code),)).fetchone()
        body = json.loads(row['body'])
        body.pop('account_ids')
        db.execute('UPDATE mcp_oauth_codes SET body=? WHERE digest=?', (json.dumps(body), digest(code)))
    manager.configure(True, None, URL, account_ids=[own, other])
    grant = exchange(manager, cid, code)
    assert manager.authorization(grant['access_token'])['account_ids'] == [own]
    with manager.store.connection() as db:
        db.execute('UPDATE mcp_credentials SET account_ids=NULL')
    rotated = manager.exchange(dict(grant_type='refresh_token', client_id=cid,
        refresh_token=grant['refresh_token'], resource=RESOURCE))
    assert manager.authorization(rotated['access_token'])['account_ids'] == [own]


def test_configured_single_account_does_not_follow_managed_defaults(tmp_path, monkeypatch):
    manager, own, _ = service(tmp_path, monkeypatch)
    other = extra(manager)
    configured = 'configured-' + 'b' * 40
    configured_manager = McpManager(manager.store, manager.pairing, configured, own, clock=manager.clock)
    configured_manager.configure(True, None, URL, account_ids=[other, own])
    assert configured_manager.authorization(configured)['account_ids'] == [own]
    assert configured_manager.authorization(configured)['owner'] == own


def test_startup_cleanup_keeps_paired_multi_grants_and_codes(tmp_path, monkeypatch):
    from app.data_cleanup import purge_unowned_data
    manager, own, _ = service(tmp_path, monkeypatch)
    other = extra(manager)
    manual = manager.issue_manual('Both', account_ids=[own, other])
    cid, code = consent(manager, own, [own, other])
    purge_unowned_data(manager.store)
    restarted = McpManager(manager.store, manager.pairing, clock=manager.clock)
    assert restarted.authorization(manual['token'])['account_ids'] == [own, other]
    grant = exchange(restarted, cid, code)
    assert restarted.authorization(grant['access_token'])['account_ids'] == [own, other]


def test_admin_can_disable_without_selected_accounts_but_cannot_issue_empty(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        initial = client.get('/api/v1/mcp-admin', headers=ADMIN).json()['settings']
        assert initial['account_selection_configured'] is False
        response = client.put('/api/v1/mcp-admin', headers=ADMIN,
                              json=dict(enabled=False, account_ids=[], public_url=''))
        assert response.status_code == 200 and response.json()['account_ids'] == []
        assert response.json()['account_selection_configured'] is True
        assert client.put('/api/v1/mcp-admin', headers=ADMIN,
                          json=dict(enabled=True, account_ids=[], public_url=URL)).status_code == 422
        assert client.post('/api/v1/mcp-admin/tokens', headers=ADMIN,
                           json=dict(label='No account', account_ids=[])).status_code == 422



def test_http_consent_selection_is_privileged_and_primary_follows_explicit_list(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        own, device, browser = account(client, 'phone-a')
        other, _, _ = account(client, 'phone-b')
        assert client.put('/api/v1/mcp-admin', headers=ADMIN,
            json=dict(enabled=True, account_id=own, public_url=URL)).status_code == 200
        registration = client.post('/api/v1/mcp-oauth/register',
            json={'redirect_uris': [REDIRECT]}).json()
        # Work through the real admin route for consent; the public request does
        # not get to select its account set even when it supplies those fields.
        from app.store import Store
        from app.pairing import Pairing
        manager_store = Store(tmp_path)
        manager = McpManager(manager_store, Pairing(manager_store))
        pending = manager.begin_authorization(dict(client_id=registration['client_id'],
            redirect_uri=REDIRECT, response_type='code', resource=RESOURCE,
            code_challenge=CHALLENGE, code_challenge_method='S256', account_ids=[own]))
        path = '/api/v1/mcp-admin/decisions/' + pending['id']
        payload = dict(approved=True, account_id=own, account_ids=[other, own])
        for headers in ({}, device, browser):
            assert client.post(path, headers=headers, json=payload).status_code == 401
        assert client.post(path, headers=ADMIN, json=payload).status_code == 204
        code = parse_qs(urlsplit(manager.poll(pending['ticket'])['redirect_uri']).query)['code'][0]
        grant = exchange(manager, registration['client_id'], code)
        assert manager.authorization(grant['access_token'])['owner'] == other
        assert manager.authorization(grant['access_token'])['account_ids'] == [other, own]
        with manager_store.connection() as db:
            db.execute('DELETE FROM paired_accounts WHERE id=?', (own,))
        listing = client.get('/api/v1/mcp-admin', headers=ADMIN)
        assert listing.status_code == 200
        assert listing.json()['tokens'][0]['account_ids'] == [other, own]
        assert manager.authorization(grant['access_token']) is None
