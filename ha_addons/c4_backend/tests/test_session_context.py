"""Current-account defaults come from the authenticated server scope only."""
import json

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.main import create_app
from app.ownership import account_scope
from app.pairing import Pairing, pairing_router
from app.store import Store
from test_ownership import ADMIN, account

PATH = '/api/v1/session'


def test_current_browser_account_and_resumed_token_are_minimal_and_isolated(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        account_a, _, browser_a = account(client, 'phone-a')
        account_b, _, browser_b = account(client, 'phone-b')
        first = client.get(PATH, headers=browser_a)
        assert first.status_code == 200
        assert first.json() == {'account': {'id': account_a, 'device_name': 'phone-a'}}
        assert client.get(PATH, headers=browser_b).json() == {
            'account': {'id': account_b, 'device_name': 'phone-b'}}
        # A re-created caller can use the existing browser token without guessing
        # or re-selecting an account from a list of other paired devices.
        resumed = client.get(PATH, headers=dict(browser_a))
        assert resumed.json() == first.json()
        assert resumed.headers['Cache-Control'] == 'no-store'
        assert 'token' not in resumed.text and 'digest' not in resumed.text and 'phone-b' not in resumed.text


def test_query_cannot_override_server_selected_account(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        account_a, _, browser_a = account(client, 'phone-a')
        account_b, _, _ = account(client, 'phone-b')
        response = client.get(PATH, headers=browser_a, params=[
            ('account_id', account_b), ('account_id', 'legacy'), ('owner_id', account_b), ('device_id', 'phone-b')])
        assert response.status_code == 200
        assert response.json() == {'account': {'id': account_a, 'device_name': 'phone-a'}}


def test_admin_has_no_synthetic_account(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        account(client, 'phone-a')
        account(client, 'phone-b')
        response = client.get(PATH, headers=ADMIN)
        assert response.status_code == 401
        assert 'account' not in response.json()


def test_device_mcp_invalid_and_logged_out_credentials_cannot_read_session(tmp_path):
    mcp_token = 'mcp-only-' + 'a' * 40
    with TestClient(create_app(tmp_path, 'test')) as setup:
        identity, _, _ = account(setup, 'mcp-phone')
    with TestClient(create_app(tmp_path, 'test', mcp_token=mcp_token, mcp_account_id=identity)) as client:
        _, phone, browser = account(client, 'phone-a')
        assert client.get(PATH, headers=browser).status_code == 200
        for headers in ({}, phone, {'Authorization': 'Bearer invalid'},
                        {'Authorization': 'Bearer ' + mcp_token}):
            response = client.get(PATH, headers=headers)
            assert response.status_code == 401 and 'account' not in response.json()
        # Logging out discards the browser credential; no prior ContextVar sticks
        # to a later request that supplies no credential.
        assert client.get(PATH).status_code == 401


def test_deleted_account_browser_token_does_not_fall_back_to_another_account(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as client:
        owner, _, browser = account(client, 'phone-a')
        account(client, 'phone-b')
        with Store(tmp_path).connection() as db:
            db.execute('DELETE FROM paired_accounts WHERE id=?', (owner,))
        response = client.get(PATH, headers=browser)
        assert response.status_code == 401 and 'phone-b' not in response.text


@pytest.mark.parametrize('identity', [None, '', 'legacy', 'missing-account', 'f' * 32])
def test_endpoint_itself_fails_closed_for_unscoped_or_missing_accounts(tmp_path, identity):
    # Exercise the route independent of ApiBoundary as defense in depth.
    pairing = Pairing(Store(tmp_path))
    with pairing.store.connection() as db:
        db.execute('INSERT INTO paired_accounts VALUES (?,?,?,?,?)', (
            'a' * 32, 'phone-a', 'digest-a', json.dumps({'device_name': 'Private A'}), '2026-01-01'))
    app = FastAPI()

    @app.middleware('http')
    async def scoped(request, call_next):
        with account_scope(identity):
            return await call_next(request)

    app.include_router(pairing_router(pairing))
    with TestClient(app) as client:
        response = client.get(PATH)
        assert response.status_code == 401
        assert 'Private A' not in response.text
