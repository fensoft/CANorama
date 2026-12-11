import uuid

from fastapi.testclient import TestClient

from app.main import create_app
from test_ownership import account
from test_mcp import project, dump
from test_mcp_auth import ADMIN, URL


def setup(client):
    identity, _, browser = account(client, 'phone-a')
    other, _, foreign = account(client, 'phone-b')
    client.put('/api/v1/mcp-admin', headers=ADMIN, json={'enabled': True, 'account_id': identity, 'public_url': URL})
    result = client.post('/api/v1/mcp-admin/tokens', headers=ADMIN,
                         json={'label': 'Drafts', 'account_id': identity})
    auth = {'Authorization': 'Bearer ' + result.json()['token'], 'Accept': 'application/json, text/event-stream'}
    return identity, other, browser, foreign, auth


def test_mcp_draft_is_reviewable_and_only_ha_accept_creates_a_copy(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        identity, other, browser, foreign, auth = setup(client)
        p = project(client, headers=browser)
        document = {'format': 'CANorama.dashboard', 'version': 1, 'columns': 8, 'rows': 5,
                    'widgets': [{'id': 'clock', 'type': 'clock', 'x': 0, 'y': 0, 'w': 2, 'h': 1}], 'overlays': []}
        arguments = {'request_id': str(uuid.uuid4()), 'title': 'Horloge proposée', 'kind': 'dashboard',
                     'rationale': 'Proposition de configuration sans mesure inventée.',
                     'project_id': p['id'], 'revision': 1, 'document': document}
        result = client.post('/api/v1/mcp', headers=auth, json={'jsonrpc': '2.0', 'id': 1,
            'method': 'tools/call', 'params': {'name': 'submit_proposal', 'arguments': arguments}})
        assert result.status_code == 200 and not result.json()['result']['isError']
        proposal_id = result.json()['result']['structuredContent']['id']
        root = '/api/v1/mcp-admin/research/accounts/' + identity
        assert client.get(root + '/proposals', headers=browser).status_code == 401
        proposals = client.get(root + '/proposals', headers=ADMIN)
        assert proposals.status_code == 200 and proposals.json()['items'][0]['status'] == 'pending'
        detail = client.get(root + '/proposals/' + proposal_id, headers=ADMIN).json()
        assert detail['rationale'] == arguments['rationale'] and detail['payload']['document'] == document
        assert isinstance(detail['comparison']['items'], list)
        wrong_scope = '/api/v1/mcp-admin/research/accounts/' + other + '/proposals/' + proposal_id
        assert client.get(wrong_scope, headers=ADMIN).status_code == 404
        accepted = client.post(root + '/proposals/' + proposal_id + '/decision', headers=ADMIN, json={'decision': 'accept'})
        assert accepted.status_code == 200 and accepted.json()['artifact']['kind'] == 'dashboard_backup'
        replay = client.post(root + '/proposals/' + proposal_id + '/decision', headers=ADMIN, json={'decision': 'accept'})
        assert replay.json() == accepted.json()
        assert not accepted.json()['android_replaced']
        assert len(client.get('/api/v1/editor/dbcs', headers=browser).json()) == 1


def test_scoped_coverage_api_lists_only_selected_account_dumps_and_snapshot_hash(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        identity, other, browser, foreign, auth = setup(client)
        p = project(client, headers=browser)
        own, wrong = dump(client, headers=browser), dump(client, headers=foreign)
        root = '/api/v1/mcp-admin/research/accounts/' + identity
        items = client.get(root + '/dumps', headers=ADMIN).json()['items']
        assert [d['id'] for d in items] == [own['id']]
        payload = {'project_id': p['id'], 'revision': 1, 'channel': 'Confort', 'dump_ids': [own['id']]}
        result = client.post(root + '/coverage', headers=ADMIN, json=payload)
        assert result.status_code == 200 and result.json()['summary']['unknown_signatures'] == 2
        assert len(result.json()['snapshot_hash']) == 64
        signals = client.post(root + '/coverage', headers=ADMIN, json={**payload, 'section': 'signals'}).json()
        assert signals['snapshot_hash'] == result.json()['snapshot_hash']
        assert client.post(root + '/coverage', headers=ADMIN, json={**payload, 'dump_ids': [wrong['id']]}).status_code == 404


def test_research_selection_rejects_unassigned_and_missing_accounts(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        setup(client)
        for identity in ('legacy', 'f' * 32):
            root = '/api/v1/mcp-admin/research/accounts/' + identity
            assert client.get(root + '/proposals', headers=ADMIN).status_code == 422
            assert client.get(root + '/dumps', headers=ADMIN).status_code == 422
