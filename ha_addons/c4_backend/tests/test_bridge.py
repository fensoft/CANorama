import importlib.util
import asyncio
import json
from contextlib import asynccontextmanager
from pathlib import Path

import aiohttp
from aiohttp import web
from aiohttp.test_utils import TestClient, TestServer
import pytest


def bridge_class():
    path = Path(__file__).parents[1] / "integration/c4_vts/bridge.py"
    spec = importlib.util.spec_from_file_location("c4_bridge_under_test", path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module.TripBridge


def test_discovery_prefers_supervisor_private_address():
    path = Path(__file__).parents[1] / "integration/c4_vts/bridge.py"
    spec = importlib.util.spec_from_file_location("c4_discovery_under_test", path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    assert module.backend_url_from_discovery("local_c4_vts_backend", "172.30.33.7") == "http://172.30.33.7:8099"
    with pytest.raises(ValueError):
        module.backend_url_from_discovery("local_c4_vts_backend", "8.8.8.8")
    with pytest.raises(ValueError):
        module.backend_url_from_discovery("unrelated", "172.30.33.7")


@asynccontextmanager
async def relay(status=201, reply=None, receive_timeout=None, collection='trips'):
    received = []

    async def backend(request):
        received.append({"body": await request.read(), "headers": dict(request.headers)})
        if status == 302:
            return web.Response(status=302, headers={"Location": "/redirect"})
        return web.json_response(reply if reply is not None else {"id": 7, "created": status == 201}, status=status)

    app = web.Application()
    app.router.add_post('/api/v1/' + collection, backend)
    async with TestServer(app) as upstream, aiohttp.ClientSession() as session:
        bridge = bridge_class()(session, str(upstream.make_url("")), collection)
        if receive_timeout is not None:
            bridge.receive_timeout = receive_timeout
        public = web.Application(client_max_size=3 * 1024 * 1024)
        public.router.add_post('/api/c4_vts/' + collection, bridge.handle)
        async with TestClient(TestServer(public)) as client:
            yield client, received


@pytest.mark.asyncio
@pytest.mark.parametrize("status", [200, 201, 401, 409, 422, 500])
@pytest.mark.parametrize('collection', ['trips', 'captures', 'dbcs'])
async def test_forward_status_body_and_idempotency_without_extra_headers(status, collection):
    async with relay(status, collection=collection) as (client, received):
        response = await client.post('/api/c4_vts/' + collection, json={"id": 7}, headers={
            "Authorization": "Bearer test", "Idempotency-Key": "radio-7", "X-Should-Not-Forward": "private"})
        assert response.status == status
        assert (await response.json())["id"] == 7
        assert json.loads(received[0]["body"]) == {"id": 7}
        assert received[0]["headers"]["Authorization"] == "Bearer test"
        assert received[0]["headers"]["Idempotency-Key"] == "radio-7"
        assert "X-Should-Not-Forward" not in received[0]["headers"]


@pytest.mark.asyncio
async def test_missing_auth_never_contacts_backend():
    async with relay() as (client, received):
        assert (await client.post("/api/c4_vts/trips", json={"id": 7})).status == 401
        assert received == []


@pytest.mark.asyncio
@pytest.mark.parametrize("collection", ["pairing/requests", "pairing/status"])
async def test_pairing_relay_preserves_pending_and_accepted_status(collection):
    reply = {"id": "request-id", "status": "pending"}
    async with relay(201, reply, collection=collection) as (client, received):
        response = await client.post('/api/c4_vts/' + collection, json={"device_id": "phone"}, headers={"Authorization": "Bearer candidate"})
        assert response.status == 201
        assert await response.json() == reply
        assert len(received) == 1


@pytest.mark.asyncio
async def test_pairing_relay_rejects_false_ack_and_never_relays_management_routes():
    async with relay(200, {"ok": True}, collection="pairing/status") as (client, received):
        response = await client.post('/api/c4_vts/pairing/status', json={}, headers={"Authorization": "Bearer candidate"})
        assert response.status == 502
    with pytest.raises(ValueError):
        bridge_class()(None, "http://backend", "access")


@pytest.mark.asyncio
async def test_pairing_relay_limits_new_tokens_not_same_token_retries():
    async with relay(201, {"id": "request-id", "status": "pending"}, collection="pairing/requests") as (client, received):
        for index in range(8):
            response = await client.post('/api/c4_vts/pairing/requests', json={}, headers={"Authorization": f"Bearer candidate-{index}"})
            assert response.status == 201
        response = await client.post('/api/c4_vts/pairing/requests', json={}, headers={"Authorization": "Bearer candidate-8"})
        assert response.status == 429
        response = await client.post('/api/c4_vts/pairing/requests', json={}, headers={"Authorization": "Bearer candidate-7"})
        assert response.status == 201
        assert len(received) == 9


@pytest.mark.asyncio
@pytest.mark.parametrize("status,reply", [(202, {"id": 7, "created": True}),
    (200, {}), (201, {"id": 8, "created": True}), (200, {"id": 7, "created": "yes"}), (302, {})])
async def test_no_false_acknowledgment_or_redirect(status, reply):
    async with relay(status, reply) as (client, received):
        response = await client.post("/api/c4_vts/trips", json={"id": 7}, headers={"Authorization": "Bearer test"})
        assert response.status == 502
        assert len(received) == 1


@pytest.mark.asyncio
async def test_oversized_chunked_body_rejected_before_backend():
    async def chunks():
        for _ in range(33):
            yield b" " * 65536
    async with relay() as (client, received):
        response = await client.post("/api/c4_vts/trips", data=chunks(), headers={"Authorization": "Bearer test"})
        assert response.status == 413
        assert received == []


@pytest.mark.asyncio
async def test_backend_unavailable_does_not_ack():
    empty = web.Application()
    upstream = TestServer(empty)
    await upstream.start_server()
    url = str(upstream.make_url(""))
    await upstream.close()
    async with aiohttp.ClientSession() as session:
        bridge = bridge_class()(session, url)
        public = web.Application()
        public.router.add_post("/api/c4_vts/trips", bridge.handle)
        async with TestClient(TestServer(public)) as client:
            response = await client.post("/api/c4_vts/trips", json={"id": 7}, headers={"Authorization": "Bearer test"})
            assert response.status == 503


@pytest.mark.asyncio
async def test_slow_upload_deadline_releases_relay_slot():
    async def stalled():
        yield b'{'
        await asyncio.sleep(0.3)
        yield b'"id":7}'
    async with relay(receive_timeout=0.05) as (client, received):
        response = await client.post("/api/c4_vts/trips", data=stalled(), headers={"Authorization": "Bearer test"})
        assert response.status == 408
        assert received == []
        response = await client.post("/api/c4_vts/trips", json={"id": 7}, headers={"Authorization": "Bearer test"})
        assert response.status == 201
