import copy
import asyncio
import importlib.util
import sys
import types
from contextlib import asynccontextmanager
from pathlib import Path

import aiohttp
from aiohttp import web
from aiohttp.test_utils import TestClient, TestServer
from multidict import MultiDict
import pytest

from test_dashboard_backup_bridge import bridge_module

PATH = '/api/c4_vts/favorite-addresses'
AUTH = {'Authorization': 'Bearer test'}
VALID = {'device_id':'radio_1', 'revision':1, 'items':[{'id':'5b507d10-d496-4d27-817a-d2f02cb7fa0f', 'name':'Home', 'address':'Place de Paris', 'enabled':True, 'updated_at':'2026-12-09T14:00:00+00:00'}]}


@asynccontextmanager
async def relay(reply=None, status=200, content_type='application/json'):
    received = []
    async def backend(request):
        received.append((request.method, dict(request.query), dict(request.headers)))
        if content_type != 'application/json':
            return web.Response(text='hello', content_type=content_type)
        return web.json_response(reply if reply is not None else VALID, status=status)
    app = web.Application()
    app.router.add_route('*', '/api/v1/favorite-addresses', backend)
    async with TestServer(app) as upstream, aiohttp.ClientSession() as session:
        bridge = bridge_module().FavoriteAddressesBridge(session, str(upstream.make_url('')))
        public = web.Application()
        public.router.add_route('*', PATH, bridge.handle)
        async with TestClient(TestServer(public)) as client:
            yield client, received, bridge


@pytest.mark.asyncio
async def test_valid_list_and_forward_only_c4_auth():
    async with relay() as (c, received, _):
        r = await c.get(PATH+'?device_id=radio_1', headers={**AUTH, 'X-Private':'ignored'})
        assert r.status == 200 and await r.json() == VALID
        assert r.headers['Cache-Control'] == 'no-store'
        assert received[0][0:2] == ('GET', {'device_id':'radio_1'})
        assert received[0][2]['Authorization'] == 'Bearer test'
        assert 'X-Private' not in received[0][2]


@pytest.mark.asyncio
@pytest.mark.parametrize('method,query,headers,body,status', [
    ('POST','?device_id=radio_1',AUTH,None,405), ('GET','',AUTH,None,400),
    ('GET','?device_id=x&device_id=y',AUTH,None,400), ('GET','?device_id=x&extra=y',AUTH,None,400),
    ('GET','?device_id=radio_1',{},None,401), ('GET','?device_id=radio_1',AUTH,b'x',400),
    ('GET','?device_id=radio_1',[('Authorization','Bearer test'),('Authorization','Bearer test')],None,401)])
async def test_reject_before_upstream(method, query, headers, body, status):
    async with relay() as (c, received, _):
        r = await c.request(method, PATH+query, headers=headers, data=body)
        assert r.status == status and received == []


@pytest.mark.asyncio
@pytest.mark.parametrize('change', [
    lambda v: v.update(device_id='other'), lambda v: v.update(revision=True),
    lambda v: v.update(revision=-1), lambda v: v.update(items=v['items']*201),
    lambda v: v['items'][0].update(id='bad'), lambda v: v['items'][0].update(enabled=1),
    lambda v: v['items'][0].update(address='geo:1,2'), lambda v: v['items'][0].update(updated_at='yesterday'),
    lambda v: v['items'][0].update(name='A\u200bB'), lambda v: v['items'][0].update(address='Rue\u200bParis'),
    lambda v: v['items'][0].update(name='a\nb'), lambda v: v.update(items=v['items']*2)])
async def test_reject_invalid_success_schema(change):
    value = copy.deepcopy(VALID)
    change(value)
    async with relay(reply=value) as (c, _, _):
        assert (await c.get(PATH+'?device_id=radio_1', headers=AUTH)).status == 502


@pytest.mark.asyncio
@pytest.mark.parametrize('status', [201,204,302])
async def test_reject_wrong_success_and_redirect(status):
    async with relay(status=status) as (c, _, _):
        assert (await c.get(PATH+'?device_id=radio_1', headers=AUTH)).status == 502


@pytest.mark.asyncio
async def test_bounded_reply_and_busy():
    async with relay(reply={'payload':'x'*(1024*1024)}) as (c, _, bridge):
        assert (await c.get(PATH+'?device_id=radio_1', headers=AUTH)).status == 502
        for _ in range(8): await bridge.slots.acquire()
        assert (await c.get(PATH+'?device_id=radio_1', headers=AUTH)).status == 503


@pytest.mark.asyncio
async def test_error_content_type_and_request_timeout():
    async with relay(status=401) as (c, _, _):
        r = await c.get(PATH+'?device_id=radio_1', headers=AUTH)
        assert r.status == 401 and r.headers['Cache-Control'] == 'no-store'
    async with relay(content_type='text/html') as (c, _, _):
        assert (await c.get(PATH+'?device_id=radio_1', headers=AUTH)).status == 502
    async with relay() as (c, received, bridge):
        bridge.receive_timeout = 0.02
        async def slow(_):
            await asyncio.sleep(0.1)
            yield b'x'
        request = types.SimpleNamespace(method='GET', headers=MultiDict(AUTH),
                                        query=MultiDict({'device_id':'radio_1'}),
                                        content=types.SimpleNamespace(iter_chunked=slow))
        assert (await bridge.handle(request)).status == 408
        assert received == []


@pytest.mark.asyncio
async def test_homeassistant_get_only_registration_and_unload(monkeypatch):
    http = types.ModuleType('homeassistant.components.http')
    http.HomeAssistantView = type('HomeAssistantView', (), {})
    client_module = types.ModuleType('homeassistant.helpers.aiohttp_client')
    client_module.async_get_clientsession = lambda hass: object()
    monkeypatch.setitem(sys.modules, 'homeassistant.components.http', http)
    monkeypatch.setitem(sys.modules, 'homeassistant.helpers.aiohttp_client', client_module)
    package = 'favorite_integration_under_test'
    folder = Path(__file__).parents[1] / 'integration/c4_vts'
    spec = importlib.util.spec_from_file_location(package, folder / '__init__.py', submodule_search_locations=[str(folder)])
    module = importlib.util.module_from_spec(spec)
    monkeypatch.setitem(sys.modules, package, module)
    spec.loader.exec_module(module)
    views = []
    hass = types.SimpleNamespace(data={}, http=types.SimpleNamespace(register_view=views.append))
    entry = types.SimpleNamespace(data={'backend_url':'http://backend'}, async_on_unload=lambda callback: None, add_update_listener=lambda callback: callback)
    assert await module.async_setup(hass, {})
    view = next(v for v in views if isinstance(v, module.C4FavoriteAddressesView))
    assert view.url == PATH and view.requires_auth is False
    assert not hasattr(view, 'post') and not hasattr(view, 'put') and not hasattr(view, 'delete')
    assert await module.async_setup_entry(hass, entry)
    sync_view = next(v for v in views if isinstance(v, module.C4FavoriteAddressesSyncView))
    assert sync_view.url == PATH + '/sync' and sync_view.requires_auth is False
    assert sync_view.max_body_size == 8192
    assert not hasattr(sync_view, 'get') and not hasattr(sync_view, 'put') and not hasattr(sync_view, 'delete')
    assert isinstance(hass.data[module.DOMAIN]['favorite_addresses_bridge'], module.FavoriteAddressesBridge)
    forwarded = []
    async def handle(request):
        forwarded.append(request)
        return web.Response()
    hass.data[module.DOMAIN]['favorite_addresses_bridge'] = types.SimpleNamespace(handle=handle, handle_sync=handle)
    await view.get('request')
    assert forwarded == ['request']
    await sync_view.post('sync-request')
    assert forwarded == ['request', 'sync-request']
    assert await module.async_unload_entry(hass, entry)
    r = await view.get('request')
    assert r.status == 503 and r.headers['Cache-Control'] == 'no-store'
    r = await sync_view.post('request')
    assert r.status == 503 and r.headers['Cache-Control'] == 'no-store'
