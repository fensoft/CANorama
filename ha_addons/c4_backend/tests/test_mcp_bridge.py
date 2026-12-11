import asyncio
import importlib.util
import json
from contextlib import asynccontextmanager
from pathlib import Path

import aiohttp
from aiohttp import web
from aiohttp.test_utils import TestClient, TestServer
import pytest


@asynccontextmanager
async def relay(status=200, reply=None, raw=None, challenge=None):
    path = Path(__file__).parents[1] / 'integration/c4_vts/mcp_bridge.py'
    spec = importlib.util.spec_from_file_location('mcp_bridge_test', path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    seen = []

    async def backend(request):
        seen.append({'body': await request.read(), 'headers': dict(request.headers), 'path': request.path})
        if challenge is not None:
            return web.json_response({'detail': 'private backend detail'}, status=status,
                                     headers={'WWW-Authenticate': challenge})
        if status == 302:
            return web.Response(status=302, headers={'Location': '/secret'})
        if raw is not None:
            return web.Response(body=raw, status=status, content_type='application/json')
        if status == 202:
            return web.Response(status=202)
        return web.json_response(reply if reply is not None else {'jsonrpc': '2.0', 'id': 7, 'result': {}}, status=status)

    upstream = web.Application(client_max_size=300000)
    upstream.router.add_route('*', '/api/v1/mcp', backend)
    async with TestServer(upstream) as server, aiohttp.ClientSession() as session:
        bridge = module.McpBridge(session, str(server.make_url('')))
        public = web.Application(client_max_size=300000)
        public.router.add_route('*', '/api/c4_vts/mcp', bridge.handle)
        async with TestClient(TestServer(public)) as client:
            yield client, seen, bridge


HEADERS = {'Authorization': 'Bearer mcp-dummy', 'Accept': 'application/json, text/event-stream',
           'MCP-Protocol-Version': '2025-11-25', 'Cookie': 'private=never-forward'}
REQUEST = {'jsonrpc': '2.0', 'id': 7, 'method': 'ping'}


@pytest.mark.asyncio
async def test_fixed_path_relay_preserves_rpc_and_only_protocol_headers():
    async with relay() as (client, seen, _):
        response = await client.post('/api/c4_vts/mcp', json=REQUEST, headers=HEADERS)
        assert response.status == 200 and (await response.json())['id'] == 7
        assert response.headers['Cache-Control'] == 'no-store'
        assert seen[0]['path'] == '/api/v1/mcp'
        assert json.loads(seen[0]['body']) == REQUEST
        assert seen[0]['headers']['Authorization'] == 'Bearer mcp-dummy'
        assert seen[0]['headers']['MCP-Protocol-Version'] == '2025-11-25'
        assert 'Cookie' not in seen[0]['headers']


@pytest.mark.asyncio
async def test_notification_ack_and_get_method_not_allowed():
    async with relay(status=202) as (client, _, _):
        result = await client.post('/api/c4_vts/mcp', headers=HEADERS,
                                   json={'jsonrpc': '2.0', 'method': 'notifications/initialized'})
        assert result.status == 202 and not await result.read()
        result = await client.post('/api/c4_vts/mcp', headers=HEADERS, json=REQUEST)
        assert result.status == 502  # requests must not get a notification ACK
        assert (await client.get('/api/c4_vts/mcp', headers=HEADERS)).status == 405


@pytest.mark.asyncio
@pytest.mark.parametrize('status,reply,raw', [
    (302, None, None), (200, {'jsonrpc': '2.0', 'id': 99, 'result': {}}, None),
    (200, {'ok': True}, None), (200, None, b'x' * (1024 * 1024 + 1)),
    (200, None, b'{')])
async def test_reject_redirects_false_rpc_and_oversized_replies(status, reply, raw):
    async with relay(status, reply, raw) as (client, _, _):
        response = await client.post('/api/c4_vts/mcp', json=REQUEST, headers=HEADERS)
        assert response.status == 502 and 'Location' not in response.headers


@pytest.mark.asyncio
async def test_reject_auth_origin_query_oversize_and_busy_without_forwarding():
    async with relay() as (client, seen, bridge):
        assert (await client.post('/api/c4_vts/mcp', json=REQUEST,
                                  headers={'Authorization': 'Basic invalid'})).status == 401
        assert (await client.post('/api/c4_vts/mcp', json=REQUEST,
                                  headers=[('Authorization', 'Bearer a'), ('Authorization', 'Bearer b')])).status == 401
        assert (await client.post('/api/c4_vts/mcp', json=REQUEST, headers={**HEADERS, 'Origin': 'https://evil.invalid'})).status == 403
        assert (await client.post('/api/c4_vts/mcp?token=hidden', json=REQUEST, headers=HEADERS)).status == 400
        assert (await client.post('/api/c4_vts/mcp', data=b'x' * (256 * 1024 + 1),
                                  headers={**HEADERS, 'Content-Type': 'application/json'})).status == 413
        bridge.slots = asyncio.Semaphore(0)
        assert (await client.post('/api/c4_vts/mcp', json=REQUEST, headers=HEADERS)).status == 503
        assert not seen


@pytest.mark.asyncio
async def test_native_initial_request_without_auth_reaches_backend_and_preserves_discovery_challenge():
    challenge = 'Bearer resource_metadata="https://ha.example/.well-known/oauth-protected-resource/api/c4_vts/mcp"'
    async with relay(status=401, challenge=challenge) as (client, seen, _):
        response = await client.post('/api/c4_vts/mcp', json=REQUEST)
        assert response.status == 401
        assert response.headers['WWW-Authenticate'] == challenge
        assert 'private backend detail' not in await response.text()
        assert 'Authorization' not in seen[0]['headers']


@pytest.mark.asyncio
async def test_proposal_step_up_scope_challenge_is_preserved_on_forbidden():
    challenge = 'Bearer scope="canorama.read canorama.proposals", error="insufficient_scope"'
    async with relay(status=403, challenge=challenge) as (client, _, _):
        response = await client.post('/api/c4_vts/mcp', json=REQUEST, headers=HEADERS)
        assert response.status == 403 and response.headers.get('WWW-Authenticate') == challenge


@pytest.mark.asyncio
@pytest.mark.parametrize('challenge', ['Basic realm="private"', 'Bearer ' + 'x' * 2048])
async def test_unsafe_or_unbounded_backend_challenge_is_not_forwarded(challenge):
    async with relay(status=401, challenge=challenge) as (client, _, _):
        response = await client.post('/api/c4_vts/mcp', json=REQUEST)
        assert response.status == 401 and response.headers['WWW-Authenticate'] == 'Bearer'


@pytest.mark.asyncio
async def test_backend_auth_failure_does_not_expose_its_body():
    async with relay(status=401, reply={'detail': 'do-not-leak'}) as (client, _, _):
        response = await client.post('/api/c4_vts/mcp', json=REQUEST, headers=HEADERS)
        assert response.status == 401 and 'do-not-leak' not in await response.text()
