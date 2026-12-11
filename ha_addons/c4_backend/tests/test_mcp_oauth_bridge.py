import asyncio
import importlib.util
import json
import sys
import types
from contextlib import asynccontextmanager
from pathlib import Path

import aiohttp
from aiohttp import web
from aiohttp.test_utils import TestClient, TestServer
import pytest
from yarl import URL


PUBLIC = '/api/c4_vts/oauth/'
RESOURCE = '/.well-known/oauth-protected-resource/api/c4_vts/mcp'
SERVER = '/.well-known/oauth-authorization-server/api/c4_vts/oauth'
NONCE = 'nonceForTesting1234567890'
CSP = ("default-src 'none'; script-src 'nonce-" + NONCE + "'; style-src 'unsafe-inline'; "
       "connect-src 'self'; img-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'")


@pytest.mark.asyncio
async def test_successful_empty_oauth_revocation_response_is_relayed():
    async with relay(raw=b'') as (client, _, _):
        response = await client.post(PUBLIC + 'revoke', data={'token': 'dummy', 'client_id': 'client'})
        assert response.status == 200 and not await response.read()


def bridge_module():
    path = Path(__file__).parents[1] / 'integration/c4_vts/oauth_bridge.py'
    assert path.exists(), 'OAuth fixed-path relay is missing'
    spec = importlib.util.spec_from_file_location('oauth_bridge_test', path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


@asynccontextmanager
async def relay(status=200, raw=None, content_type='application/json', headers=None):
    module = bridge_module()
    seen = []

    async def backend(request):
        seen.append({'path': request.path, 'query': request.rel_url.raw_query_string,
                     'body': await request.read(), 'headers': dict(request.headers), 'method': request.method})
        return web.Response(body=raw if raw is not None else b'{"ok":true}', status=status,
                            content_type=content_type, headers=headers)

    upstream = web.Application()
    upstream.router.add_route('*', '/{tail:.*}', backend)
    async with TestServer(upstream) as server, aiohttp.ClientSession() as session:
        bridge = module.OAuthBridge(session, str(server.make_url('')))
        public = web.Application(client_max_size=32 * 1024)
        public.router.add_route('*', '/{tail:.*}', bridge.handle)
        async with TestClient(TestServer(public)) as client:
            yield client, seen, bridge


@pytest.mark.asyncio
@pytest.mark.parametrize('public,target', [(RESOURCE, 'resource-metadata'), (SERVER, 'server-metadata')])
async def test_fixed_wellknown_metadata_maps_without_credentials(public, target):
    async with relay(headers={'Set-Cookie': 'backend-secret=x', 'Access-Control-Allow-Credentials': 'true'}) as (client, seen, _):
        response = await client.get(public, headers={'Cookie': 'ha=x', 'Authorization': 'Bearer HA-private'})
        assert response.status == 200 and await response.json() == {'ok': True}
        assert seen[0]['path'] == '/api/v1/mcp-oauth/' + target
        assert not {'Cookie', 'Authorization'} & seen[0]['headers'].keys()
        assert 'Set-Cookie' not in response.headers
        assert 'Access-Control-Allow-Credentials' not in response.headers
        assert response.headers['Access-Control-Allow-Origin'] == '*'
        assert response.headers['Cache-Control'] == 'no-store'


@pytest.mark.asyncio
@pytest.mark.parametrize('endpoint,body,kind', [('register', '{"client_name":"Codex"}', 'application/json'),
    ('wait', '{"ticket":"opaque"}', 'application/json'),
    ('token', 'grant_type=authorization_code&code=opaque', 'application/x-www-form-urlencoded'),
    ('revoke', 'token=opaque', 'application/x-www-form-urlencoded')])
async def test_public_post_maps_exact_body_and_no_management_auth(endpoint, body, kind):
    async with relay() as (client, seen, _):
        response = await client.post(PUBLIC + endpoint, data=body.encode(), headers={
            'Content-Type': kind, 'Authorization': 'Bearer HA-private', 'Cookie': 'ha=x',
            'Origin': 'https://ha.example', 'X-Ingress-Path': '/not-trusted'})
        assert response.status == 200
        assert seen[0]['path'] == '/api/v1/mcp-oauth/' + endpoint
        assert seen[0]['body'] == body.encode()
        assert not {'Cookie', 'Authorization', 'X-Ingress-Path'} & seen[0]['headers'].keys()
        assert ('Origin' in seen[0]['headers']) == (endpoint == 'wait')


@pytest.mark.asyncio
async def test_authorize_preserves_query_and_only_nonce_html_security_headers():
    html = ('<!doctype html><script nonce="' + NONCE + '">/* inert test */</script>').encode()
    async with relay(raw=html, content_type='text/html', headers={'Content-Security-Policy': CSP,
                     'Set-Cookie': 'private=x', 'Location': 'https://evil.invalid'}) as (client, seen, _):
        query = 'client_id=client&state=a%2Bb%2Fc&redirect_uri=http://127.0.0.1:8080/callback'
        response = await client.get(URL(PUBLIC + 'authorize?' + query, encoded=True),
                                    headers={'Origin': 'https://ha.example'})
        assert response.status == 200 and await response.read() == html
        assert seen[0]['query'] == query and seen[0]['method'] == 'GET'
        assert seen[0]['headers']['Origin'] == 'https://ha.example'
        assert response.headers['Content-Security-Policy'] == CSP
        assert response.headers['Referrer-Policy'] == 'no-referrer'
        assert 'Set-Cookie' not in response.headers and 'Location' not in response.headers
        assert 'Access-Control-Allow-Origin' not in response.headers


@pytest.mark.asyncio
@pytest.mark.parametrize('path,method,body,kind,status', [
    (PUBLIC + 'manage', 'POST', b'{}', 'application/json', 404),
    ('/api/v1/mcp-oauth/authorize', 'GET', b'', 'application/json', 404),
    (PUBLIC + 'authorize', 'POST', b'{}', 'application/json', 405),
    (PUBLIC + 'token', 'GET', b'', 'application/json', 405),
    (PUBLIC + 'authorize?state=a&state=b', 'GET', b'', 'application/json', 400),
    (RESOURCE + '?secret=hidden', 'GET', b'', 'application/json', 400),
    (PUBLIC + 'wait?secret=hidden', 'POST', b'{}', 'application/json', 400),
    (PUBLIC + 'register', 'POST', b'{}', 'text/plain', 415),
    (PUBLIC + 'token', 'POST', b'{}', 'application/json', 415),
    (PUBLIC + 'register', 'POST', b'x' * (16 * 1024 + 1), 'application/json', 413),
])
async def test_rejects_nonfixed_paths_methods_queries_types_and_oversize(path, method, body, kind, status):
    async with relay() as (client, seen, _):
        response = await client.request(method, path, data=body, headers={'Content-Type': kind})
        assert response.status == status
        assert not seen


@pytest.mark.asyncio
@pytest.mark.parametrize('status,raw,kind,headers', [
    (302, b'', 'text/html', {'Location': 'https://evil.invalid'}),
    (200, b'x' * (128 * 1024 + 1), 'application/json', {}),
    (200, b'{', 'application/json', {}),
    (200, b'<script>unsafe</script>', 'text/html', {}),
])
async def test_rejects_backend_redirects_unbounded_or_invalid_json(status, raw, kind, headers):
    async with relay(status=status, raw=raw, content_type=kind, headers=headers) as (client, _, _):
        response = await client.get(RESOURCE, allow_redirects=False)
        assert response.status == 502 and 'Location' not in response.headers


@pytest.mark.asyncio
async def test_rejects_authorize_html_without_matching_nonce_csp():
    async with relay(raw=b'<script>unsafe</script>', content_type='text/html',
                     headers={'Content-Security-Policy': CSP}) as (client, _, _):
        assert (await client.get(PUBLIC + 'authorize?client_id=a')).status == 502


@pytest.mark.asyncio
@pytest.mark.parametrize('policy', ["default-src *", CSP + "; script-src 'unsafe-inline'", 'x' * 4096])
async def test_rejects_untrusted_backend_html_policy(policy):
    html = ('<script nonce="' + NONCE + '">/* test */</script>').encode()
    async with relay(raw=html, content_type='text/html',
                     headers={'Content-Security-Policy': policy}) as (client, _, _):
        assert (await client.get(PUBLIC + 'authorize')).status == 502


@pytest.mark.asyncio
async def test_receive_timeout_releases_slot_without_forwarding():
    async def slow_body():
        yield b'{'
        await asyncio.sleep(.2)
        yield b'}'

    async with relay() as (client, seen, bridge):
        bridge.receive_timeout = .01
        response = await client.post(PUBLIC + 'register', data=slow_body(),
                                     headers={'Content-Type': 'application/json'})
        assert response.status == 408 and not seen
        response = await client.post(PUBLIC + 'register', json={})
        assert response.status == 200 and len(seen) == 1


@pytest.mark.asyncio
async def test_backend_transport_failure_is_generic_and_private_errors_are_not_exposed():
    async with relay(status=500, raw=b'{"detail":"private"}') as (client, _, bridge):
        response = await client.get(RESOURCE)
        assert response.status == 503 and 'private' not in await response.text()

        def disconnected(*args, **kwargs):
            raise aiohttp.ClientConnectionError('private backend address')

        bridge.session = types.SimpleNamespace(request=disconnected)
        response = await client.get(RESOURCE)
        assert response.status == 503 and 'private' not in await response.text()


@pytest.mark.asyncio
async def test_options_are_local_bounded_and_do_not_enable_credentials():
    async with relay() as (client, seen, bridge):
        for path in (RESOURCE, SERVER, PUBLIC + 'register', PUBLIC + 'token'):
            response = await client.options(path, headers={'Origin': 'https://client.example'})
            assert response.status == 204
            assert response.headers['Access-Control-Allow-Origin'] == '*'
            assert response.headers['Access-Control-Allow-Headers'] == 'Content-Type'
            assert 'Access-Control-Allow-Credentials' not in response.headers
        assert (await client.options(PUBLIC + 'authorize')).status == 405
        bridge.slots = asyncio.Semaphore(0)
        assert (await client.get(RESOURCE)).status == 503
        assert not seen


@pytest.mark.asyncio
async def test_homeassistant_registers_only_public_fixed_views_and_unloads(monkeypatch):
    http = types.ModuleType('homeassistant.components.http')
    http.HomeAssistantView = type('HomeAssistantView', (), {})
    client_module = types.ModuleType('homeassistant.helpers.aiohttp_client')
    client_module.async_get_clientsession = lambda hass: object()
    monkeypatch.setitem(sys.modules, 'homeassistant.components.http', http)
    monkeypatch.setitem(sys.modules, 'homeassistant.helpers.aiohttp_client', client_module)
    package = 'oauth_integration_under_test'
    folder = Path(__file__).parents[1] / 'integration/c4_vts'
    spec = importlib.util.spec_from_file_location(package, folder / '__init__.py', submodule_search_locations=[str(folder)])
    module = importlib.util.module_from_spec(spec)
    monkeypatch.setitem(sys.modules, package, module)
    spec.loader.exec_module(module)
    views = []
    app = web.Application()
    async def preflight(request):
        return web.Response(status=204)
    def register_view(view):
        # HA installs its own CORS/preflight handler. Registering OPTIONS on
        # the view duplicates that route and prevents integration startup.
        for path in [view.url, *getattr(view, 'extra_urls', [])]:
            for method in ('get', 'post', 'delete', 'options'):
                handler = getattr(view, method, None)
                if handler:
                    app.router.add_route(method.upper(), path, handler)
            app.router.add_route('OPTIONS', path, preflight)
        views.append(view)
    hass = types.SimpleNamespace(data={}, http=types.SimpleNamespace(register_view=register_view))
    entry = types.SimpleNamespace(data={'backend_url': 'http://backend'}, async_on_unload=lambda cb: None,
                                  add_update_listener=lambda cb: cb)
    assert await module.async_setup(hass, {})
    oauth_views = [v for v in views if isinstance(v, module.C4OAuthView)]
    expected = {RESOURCE, SERVER} | {PUBLIC + key for key in ('register', 'authorize', 'wait', 'token', 'revoke')}
    assert {v.url for v in oauth_views} == expected
    assert all(v.requires_auth is False and v.max_body_size == 16 * 1024 for v in oauth_views)
    assert await module.async_setup_entry(hass, entry)
    assert isinstance(hass.data[module.DOMAIN]['oauth_bridge'], module.OAuthBridge)
    forwarded = []

    async def handle(request):
        forwarded.append(request)
        return web.Response()

    hass.data[module.DOMAIN]['oauth_bridge'] = types.SimpleNamespace(handle=handle)
    for view in oauth_views:
        await view.get('get')
        await view.post('post')
    assert forwarded == ['get', 'post'] * 7
    assert await module.async_unload_entry(hass, entry)
    assert (await oauth_views[0].get('get')).status == 503
