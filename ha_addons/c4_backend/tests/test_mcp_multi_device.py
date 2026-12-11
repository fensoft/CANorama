"""Private MCP reads and dashboard evidence never union device ownership."""
import pytest
from fastapi.testclient import TestClient

from app import ownership
from app.can_dumps import parse_dump
from app.mcp_tools import CanTools
from app.main import create_app
from app.mcp_auth import McpManager
from app.pairing import Pairing
from app.store import Store
from test_ownership import account
from test_mcp import dump
from test_mcp_proposals import setup, request, OWNER, FOREIGN, snapshot


def captures(editor):
    text = '(0.0) Confort 100#00\n(0.1) Chargeur 100#01\n'
    result = []
    for identity in (OWNER, FOREIGN):
        with ownership.account_scope(identity):
            result.append(editor.import_dump('synthetic.log', text, parse_dump(text), 'simulation')['id'])
    return result


def test_private_dispatch_requires_one_granted_account_and_restores_scope(setup):
    editor, _, _, _ = setup
    first, second = captures(editor)
    tools = CanTools(editor)
    with ownership.account_scope(OWNER), ownership.mcp_grant_scope([OWNER, FOREIGN]):
        with pytest.raises(ValueError, match='account_id'):
            tools.call('list_dumps', {})
        for identity, dump_id in ((OWNER, first), (FOREIGN, second)):
            result = tools.call('list_dumps', {'account_id': identity})
            assert result['account_id'] == identity
            assert [item['id'] for item in result['items']] == [dump_id]
        with pytest.raises(KeyError):
            tools.call('read_dump', {'account_id': OWNER, 'dump_id': second})
        with pytest.raises(ValueError, match='account_id'):
            tools.call('list_dumps', {'account_id': 'c' * 32})
        assert ownership.owner_id.get() == OWNER
        assert tools.call('list_dbcs', {})['total'] == 1
    with ownership.account_scope(OWNER):
        assert tools.call('list_dumps', {})['account_id'] == OWNER
        with pytest.raises(ValueError):
            tools.call('list_dumps', {'account_id': FOREIGN})


def test_account_catalogue_is_paginated_grant_only_and_has_selectors(setup):
    editor, _, _, _ = setup
    tools = CanTools(editor)
    with ownership.account_scope(OWNER), ownership.mcp_grant_scope([FOREIGN]):
        result = tools.call('list_accounts', {'limit': 1})
        assert result['total'] == 1 and result['next_offset'] is None
        assert result['items'] == [{'account_id': FOREIGN, 'device_id': 'synthetic-b', 'name': 'synthetic-b'}]
    catalogue = {item['name']: item for item in tools.catalogue()}
    assert 'account_id' in catalogue['read_dump']['inputSchema']['properties']
    assert 'account_id' not in catalogue['read_dbc']['inputSchema']['properties']


@pytest.mark.parametrize('selector', [None, '', 1, [], 'invalid', 'c' * 32])
def test_invalid_explicit_selector_never_falls_back_to_singleton(setup, selector):
    editor, _, _, _ = setup
    with ownership.account_scope(OWNER), ownership.mcp_grant_scope([OWNER]):
        with pytest.raises(ValueError, match='account_id'):
            CanTools(editor).call('list_dumps', {'account_id': selector})


def test_dashboard_cross_device_evidence_is_explicit_scoped_and_keeps_target(setup):
    editor, proposals, _, project = setup
    _, second = captures(editor)
    tools = CanTools(editor)
    body = request(project, 'dashboard', evidence=[dict(account_id=FOREIGN, dump_id=second,
                   channel='Confort', indices=[0], frame_id=256, extended=False)])
    with ownership.account_scope(OWNER), ownership.mcp_grant_scope([OWNER, FOREIGN]):
        saved = tools.call('submit_proposal', body | {'account_id': OWNER})
        review = tools.call('read_proposal', {'account_id': OWNER, 'proposal_id': saved['id']})
        assert review['account_id'] == OWNER
        assert review['evidence_snapshots'][0]['account_id'] == FOREIGN
        assert review['proposal']['evidence'][0]['account_id'] == FOREIGN
        assert proposals.list()['total'] == 1
        with pytest.raises(ValueError, match='channel'):
            tools.call('submit_proposal', request(project, 'dashboard', evidence=[dict(
                account_id=FOREIGN, dump_id=second, channel='Confort', indices=[1])]) | {'account_id': OWNER})
        with pytest.raises(KeyError):
            tools.call('submit_proposal', request(project, 'dashboard', base_backup_id=snapshot(editor, FOREIGN)) | {'account_id': OWNER})
    with ownership.account_scope(OWNER):
        with pytest.raises(ValueError, match='account'):
            tools.call('submit_proposal', body)
    with ownership.account_scope(OWNER), ownership.mcp_grant_scope([OWNER]):
        with pytest.raises(ValueError, match='account'):
            tools.call('submit_proposal', body)


def test_http_grant_selects_only_allowed_devices_and_changes_apply_next_call(tmp_path):
    admin = {'Authorization': 'Bearer test', 'X-C4-MCP-Management': '1'}
    with TestClient(create_app(tmp_path, 'test')) as client:
        devices = [account(client, name) for name in ('paired-a', 'paired-b', 'paired-c')]
        ids = [entry[0] for entry in devices]
        dumps = [dump(client, headers=entry[2])['id'] for entry in devices]
        configured = client.put('/api/v1/mcp-admin', headers=admin, json={
            'enabled': True, 'account_ids': ids[:2], 'public_url': 'https://canorama.example'})
        assert configured.status_code == 200, configured.text
        store = Store(tmp_path)
        manager = McpManager(store, Pairing(store))
        grant = manager.issue_manual('two devices', account_ids=ids[:2])
        other = manager.issue_manual('separate family', account_ids=[ids[2]])

        def rpc(name, arguments=None, token=grant['token']):
            return client.post('/api/v1/mcp', headers={
                'Authorization': 'Bearer ' + token, 'Accept': 'application/json, text/event-stream'},
                json={'jsonrpc': '2.0', 'id': 1, 'method': 'tools/call',
                      'params': {'name': name, 'arguments': arguments or {}}})

        response = rpc('list_accounts')
        assert response.status_code == 200, response.text
        listing = response.json()['result']['structuredContent']
        assert {item['account_id'] for item in listing['items']} == set(ids[:2])
        assert {item['device_id'] for item in listing['items']} == {'paired-a', 'paired-b'}
        assert rpc('list_accounts', token='absent').status_code == 401
        assert rpc('list_dumps').json()['result']['isError']
        assert rpc('list_dumps', {'account_id': ids[2]}).json()['result']['isError']
        assert rpc('list_dumps', {'account_id': ids[0]}, other['token']).json()['result']['isError']
        for identity, capture in zip(ids[:2], dumps[:2]):
            listing = rpc('list_dumps', {'account_id': identity}).json()['result']['structuredContent']
            assert listing['account_id'] == identity
            assert [item['id'] for item in listing['items']] == [capture]
        assert rpc('read_dump', {'account_id': ids[0], 'dump_id': dumps[1]}).json()['result']['isError']
        manager.update_accounts(grant['id'], [ids[1]])
        assert rpc('list_dumps', {'account_id': ids[0]}).json()['result']['isError']
        assert rpc('list_dumps').json()['result']['structuredContent']['account_id'] == ids[1]
        with store.connection() as db:
            db.execute('DELETE FROM paired_accounts WHERE id=?', (ids[1],))
        assert rpc('list_accounts').status_code == 401
