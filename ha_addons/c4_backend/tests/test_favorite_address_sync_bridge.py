import copy
import json

import aiohttp
from aiohttp import web
from aiohttp.test_utils import TestClient, TestServer
from contextlib import asynccontextmanager
import pytest

from test_dashboard_backup_bridge import bridge_module
from test_favorite_address_bridge import AUTH, VALID
from test_favorite_address_sync import operation

PATH = '/api/c4_vts/favorite-addresses/sync'


@asynccontextmanager
async def relay(reply=None, status=200, content_type='application/json'):
    received = []
    async def backend(request):
        sent = await request.json()
        received.append((request.method, dict(request.query), dict(request.headers), sent))
        result = reply if reply is not None else {'operation_id':sent['operation_id'], 'snapshot':{**VALID,'device_id':sent['device_id']}}
        return web.Response(body=json.dumps(result).encode(), status=status, content_type=content_type)
    app = web.Application()
    app.router.add_route('*', '/api/v1/favorite-addresses/sync', backend)
    async with TestServer(app) as upstream, aiohttp.ClientSession() as session:
        bridge = bridge_module().FavoriteAddressesBridge(session, str(upstream.make_url('')))
        public = web.Application()
        public.router.add_route('*', PATH, bridge.handle_sync)
        async with TestClient(TestServer(public)) as client:
            yield client, received, bridge


@pytest.mark.asyncio
async def test_sync_posts_exact_envelope_and_validates_ack():
    sent = operation()
    async with relay() as (c, received, _):
        r = await c.post(PATH, headers={**AUTH,'X-Private':'ignored'}, json=sent)
        assert r.status == 200 and (await r.json())['operation_id'] == sent['operation_id']
        assert r.headers['Cache-Control'] == 'no-store'
        assert received[0][0:2] == ('POST', {})
        assert received[0][3] == sent
        assert received[0][2]['Authorization'] == 'Bearer test'
        assert 'X-Private' not in received[0][2]


@pytest.mark.asyncio
@pytest.mark.parametrize('bad', [{'device_id':'x/y'}, {'operation_id':'BAD'}, {'id':'BAD'}, {'action':'replace'}, {'action':'remove'}, {'value':None}, {'value':{'name':'---','address':'Paris','enabled':True}}, {'value':{'name':'Garage','address':'geo:1,2','enabled':True}}])
async def test_sync_invalid_envelope_never_forwarded(bad):
    async with relay() as (c, received, _):
        r = await c.post(PATH, headers=AUTH, json={**operation(), **bad})
        assert r.status == 422 and received == []


@pytest.mark.asyncio
async def test_sync_header_query_method_and_size_limits():
    async with relay() as (c, received, _):
        assert (await c.post(PATH, json=operation())).status == 401
        assert (await c.get(PATH, headers=AUTH)).status == 405
        assert (await c.post(PATH+'?device_id=phone-a', headers=AUTH, json=operation())).status == 400
        assert (await c.post(PATH, headers=AUTH, data=b'{}')).status == 415
        assert (await c.post(PATH, headers={**AUTH,'Content-Type':'application/json'}, data=b'x'*8193)).status == 413
        assert received == []


@pytest.mark.asyncio
@pytest.mark.parametrize('change', [lambda v:v.update(operation_id='other'), lambda v:v['snapshot'].update(device_id='other'), lambda v:v['snapshot'].update(revision=True), lambda v:v.update(extra=True), lambda v:v['snapshot'].update(items=[{}])])
async def test_sync_rejects_malformed_or_wrong_identity_ack(change):
    sent = operation()
    ack = {'operation_id':sent['operation_id'], 'snapshot':copy.deepcopy(VALID)}
    ack['snapshot']['device_id'] = sent['device_id']
    change(ack)
    async with relay(reply=ack) as (c, _, _):
        assert (await c.post(PATH, headers=AUTH, json=sent)).status == 502


@pytest.mark.asyncio
@pytest.mark.parametrize('status', [201,204,302])
async def test_sync_rejects_wrong_status_and_redirects(status):
    async with relay(status=status) as (c, _, _):
        assert (await c.post(PATH, headers=AUTH, json=operation())).status == 502


@pytest.mark.asyncio
async def test_sync_response_bounded_and_errors_preserved():
    async with relay(reply={'payload':'x'*(1024*1024)}) as (c, _, _):
        assert (await c.post(PATH, headers=AUTH, json=operation())).status == 502
    async with relay(status=409) as (c, _, _):
        assert (await c.post(PATH, headers=AUTH, json=operation())).status == 409
