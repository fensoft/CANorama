"""Optional interoperability test: uv run --with mcp==1.30.0 ... pytest tests/test_mcp_sdk.py."""
import httpx
import pytest

pytest.importorskip('mcp')
from mcp import ClientSession
from mcp.client.streamable_http import streamable_http_client

from app.main import create_app


@pytest.mark.asyncio
async def test_official_sdk_initializes_discovers_and_calls_tools(tmp_path):
    token = 'sdk-test-' + 'b' * 40
    from fastapi.testclient import TestClient
    from test_ownership import account
    with TestClient(create_app(tmp_path, 'test')) as setup:
        identity, _, _ = account(setup, 'sdk-phone')
    app = create_app(tmp_path, 'test', mcp_token=token, mcp_account_id=identity)
    async with httpx.AsyncClient(transport=httpx.ASGITransport(app=app),
                                 headers={'Authorization': 'Bearer ' + token}) as http:
        async with streamable_http_client('http://testserver/api/v1/mcp', http_client=http,
                                           terminate_on_close=False) as (read, write, _):
            async with ClientSession(read, write) as session:
                result = await session.initialize()
                assert result.serverInfo.name == 'canorama'
                await session.send_ping()
                tools = await session.list_tools()
                assert any(t.name == 'analyze_dump' for t in tools.tools)
                result = await session.call_tool('list_dumps', {})
                assert not result.isError and result.structuredContent['items'] == []


@pytest.mark.asyncio
async def test_official_sdk_oauth_discovery_dcr_consent_and_pkce_exchange(tmp_path):
    import json
    import re
    from urllib.parse import parse_qs, urlsplit
    from fastapi.testclient import TestClient
    from mcp.client.auth import OAuthClientProvider
    from mcp.shared.auth import OAuthClientMetadata
    from test_ownership import account
    from app.mcp_auth import RESOURCE_METADATA, SERVER_METADATA

    origin = 'https://ha.example.invalid'
    resource = origin + '/api/c4_vts/mcp'
    admin = {'Authorization': 'Bearer test', 'X-C4-MCP-Management': '1'}
    app = create_app(tmp_path, 'test')
    with TestClient(app) as setup:
        identity, _, _ = account(setup, 'sdk-phone')
        assert setup.put('/api/v1/mcp-admin', headers=admin, json={
            'enabled': True, 'account_id': identity, 'public_url': origin}).status_code == 200

    # Model HA's fixed public path mapping without an external server/network.
    async def public(scope, receive, send):
        scope = dict(scope)
        path = scope['path']
        if path == RESOURCE_METADATA:
            path = '/api/v1/mcp-oauth/resource-metadata'
        elif path == SERVER_METADATA:
            path = '/api/v1/mcp-oauth/server-metadata'
        elif path.startswith('/api/c4_vts/oauth/'):
            path = path.replace('/api/c4_vts/oauth/', '/api/v1/mcp-oauth/', 1)
        elif path == '/api/c4_vts/mcp':
            path = '/api/v1/mcp'
        scope.update(path=path, raw_path=path.encode())
        await app(scope, receive, send)

    class MemoryStorage:
        tokens = client_info = None
        async def get_tokens(self): return self.tokens
        async def set_tokens(self, tokens): self.tokens = tokens
        async def get_client_info(self): return self.client_info
        async def set_client_info(self, client_info): self.client_info = client_info

    transport = httpx.ASGITransport(app=public)
    storage = MemoryStorage()
    callback = []
    async with httpx.AsyncClient(transport=transport, base_url=origin) as browser:
        async def redirect_handler(url):
            page = await browser.get(url)
            assert page.status_code == 200, page.text
            ticket = json.loads(re.search(r'const ticket=("[^"]+")', page.text)[1])
            status = (await browser.get('/api/v1/mcp-admin', headers=admin)).json()
            pending = status['pending'][0]
            result = await browser.post('/api/v1/mcp-admin/decisions/' + pending['id'], headers=admin,
                                         json={'approved': True, 'account_id': identity})
            assert result.status_code == 204
            result = (await browser.post('/api/c4_vts/oauth/wait', json={'ticket': ticket})).json()
            query = parse_qs(urlsplit(result['redirect_uri']).query)
            callback[:] = [query['code'][0], query.get('state', [None])[0]]

        async def callback_handler():
            return tuple(callback)

        auth = OAuthClientProvider(server_url=resource, client_metadata=OAuthClientMetadata(
            redirect_uris=['http://127.0.0.1:8124/callback'], token_endpoint_auth_method='none',
            client_name='Official SDK integration'), storage=storage,
            redirect_handler=redirect_handler, callback_handler=callback_handler)
        async with httpx.AsyncClient(transport=transport, auth=auth) as http:
            async with streamable_http_client(resource, http_client=http, terminate_on_close=False) as (read, write, _):
                async with ClientSession(read, write) as session:
                    result = await session.initialize()
                    assert result.serverInfo.name == 'canorama'
                    result = await session.call_tool('list_dumps', {})
                    assert not result.isError and result.structuredContent['items'] == []
        assert storage.tokens.access_token and storage.tokens.refresh_token
