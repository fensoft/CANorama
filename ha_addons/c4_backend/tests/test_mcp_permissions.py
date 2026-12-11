"""Every paired MCP grant may save drafts; only the HA management plane decides."""
import uuid

import pytest
from fastapi.testclient import TestClient

from app.main import create_app
from app.mcp_auth import McpManager, digest, scopes
from app.ownership import account_scope
from app.pairing import Pairing
from app.store import Store
from app.editor_store import EditorStore
from app.mcp_proposals import ProposalStore
from test_mcp import project
from test_mcp_auth import (service, register, authorize, VERIFIER, CHALLENGE,
                           RESOURCE, REDIRECT, ADMIN, URL)
from test_ownership import account


@pytest.mark.parametrize('kind', ['manual', 'oauth', 'configured', 'previous-manual', 'previous-oauth'])
def test_existing_read_grants_save_only_pending_owned_drafts(tmp_path, kind):
    configured = 'configured-' + 'a' * 40
    with TestClient(create_app(tmp_path, 'test')) as setup:
        identity, _, _ = account(setup, 'phone-a')
        foreign, _, _ = account(setup, 'phone-b')
        source = project(setup)
    options = dict(mcp_token=configured, mcp_account_id=identity) if kind == 'configured' else {}
    with TestClient(create_app(tmp_path, 'test', **options)) as client:
        store = Store(tmp_path)
        manager = McpManager(store, Pairing(store), **(
            dict(bootstrap_token=configured, bootstrap_account_id=identity) if kind == 'configured' else {}))
        assert client.put('/api/v1/mcp-admin', headers=ADMIN, json={
            'enabled': True, 'account_id': identity, 'public_url': URL}).status_code == 200
        if 'oauth' in kind:
            cid = register(manager)
            code = authorize(manager, identity, cid)
            grant = manager.exchange(dict(grant_type='authorization_code', client_id=cid,
                code=code, redirect_uri=REDIRECT, code_verifier=VERIFIER, resource=RESOURCE))
            token = grant['access_token']
        elif kind == 'configured':
            token = configured
        else:
            token = manager.issue_manual('Existing read credential', identity)['token']
        if kind.startswith('previous-'):
            with store.connection() as db:
                db.execute('UPDATE mcp_credentials SET scopes=? WHERE digest=?',
                           ('canorama.read canorama.proposals', digest(token)))
        assert manager.authorization(token)['scopes'] == ['canorama.read']
        headers = {'Authorization': 'Bearer ' + token, 'Accept': 'application/json, text/event-stream'}
        def rpc(auth, method, params):
            return client.post('/api/v1/mcp', headers=auth,
                json={'jsonrpc': '2.0', 'id': 1, 'method': method, 'params': params})
        args = dict(request_id=str(uuid.uuid4()), title='Pending draft', rationale='Human review required',
                    kind='dashboard', project_id=source['id'], revision=1,
                    document=dict(format='CANorama.dashboard', version=1, columns=8, rows=5,
                                  widgets=[], overlays=[]))
        params = dict(name='submit_proposal', arguments=args)
        with store.connection() as db:
            baseline = tuple(db.execute('SELECT COUNT(*) FROM ' + table).fetchone()[0]
                             for table in ('dbc_revisions', 'dashboard_backups'))
        assert rpc({}, 'tools/call', params).status_code == 401
        response = rpc(headers, 'tools/call', params)
        assert response.status_code == 200, response.text
        result = response.json()['result']
        assert not result['isError'], result
        proposal = result['structuredContent']
        assert proposal['id'] and proposal['status'] == 'pending'
        replay = rpc(headers, 'tools/call', params).json()['result']['structuredContent']
        assert replay['id'] == proposal['id'] and not replay['created']
        path = '/api/v1/mcp-admin/research/accounts/' + identity + '/proposals/' + proposal['id']
        assert client.post(path + '/decision', headers={**headers, 'X-C4-MCP-Management': '1'},
                           json={'decision': 'accept'}).status_code == 401
        assert client.get(path, headers=ADMIN).json()['status'] == 'pending'
        proposals = ProposalStore(EditorStore(store))
        with account_scope(foreign):
            assert proposals.list()['total'] == 0
            with pytest.raises(KeyError):
                proposals.read(proposal['id'])
        with store.connection() as db:
            assert tuple(db.execute('SELECT COUNT(*) FROM ' + table).fetchone()[0]
                         for table in ('dbc_revisions', 'dashboard_backups')) == baseline
            assert db.execute('SELECT COUNT(*) FROM mcp_proposals').fetchone()[0] == 1
            credential = db.execute('SELECT id FROM mcp_credentials WHERE digest=?', (digest(token),)).fetchone()
        manager.revoke('configured' if kind == 'configured' else credential['id'])
        assert rpc(headers, 'tools/call', params).status_code == 401


@pytest.mark.parametrize('requested', ['canorama.read', 'canorama.read canorama.proposals'])
def test_old_scope_alias_normalizes_through_consent_and_refresh(tmp_path, monkeypatch, requested):
    manager, identity, _ = service(tmp_path, monkeypatch)
    cid = register(manager)
    pending = manager.begin_authorization(dict(client_id=cid, redirect_uri=REDIRECT,
        response_type='code', resource=RESOURCE, code_challenge=CHALLENGE,
        code_challenge_method='S256', scope=requested))
    assert manager.poll(pending['ticket'])['status'] == 'pending'
    # Compatibility includes a pending consent created before this change.
    with manager.store.connection() as db:
        import json
        row = db.execute('SELECT body FROM mcp_oauth_pending WHERE id=?', (pending['id'],)).fetchone()
        body = json.loads(row['body']) | {'scope': requested}
        db.execute('UPDATE mcp_oauth_pending SET body=? WHERE id=?', (json.dumps(body), pending['id']))
    manager.decide(pending['id'], True, identity)
    from urllib.parse import parse_qs, urlsplit
    code = parse_qs(urlsplit(manager.poll(pending['ticket'])['redirect_uri']).query)['code'][0]
    grant = manager.exchange(dict(grant_type='authorization_code', client_id=cid, code=code,
        redirect_uri=REDIRECT, code_verifier=VERIFIER, resource=RESOURCE, scope=requested))
    assert grant['scope'] == 'canorama.read'
    with manager.store.connection() as db:
        db.execute('UPDATE mcp_credentials SET scopes=? WHERE digest=?', (requested, digest(grant['refresh_token'])))
    refreshed = manager.exchange(dict(grant_type='refresh_token', client_id=cid,
        refresh_token=grant['refresh_token'], resource=RESOURCE, scope=requested))
    assert refreshed['scope'] == 'canorama.read'
    assert manager.authorization(refreshed['access_token'])['owner'] == identity
    assert manager.metadata()['scopes_supported'] == ['canorama.read']


@pytest.mark.parametrize('value', ['', 'canorama.proposals', 'arbitrary', 'canorama.read arbitrary'])
def test_scope_compatibility_does_not_accept_unknown_or_missing_read_scope(value):
    with pytest.raises(ValueError, match='invalid_scope'):
        scopes(value)
