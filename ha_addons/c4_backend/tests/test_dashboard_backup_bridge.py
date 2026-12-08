import asyncio
import hashlib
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


PATH = "/api/c4_vts/dashboard-backups"
BACKUP_ID = "5b507d10-d496-4d27-817a-d2f02cb7fa0f"
AUTH = {"Authorization": "Bearer test"}


def bridge_module():
    spec = importlib.util.spec_from_file_location("backup_bridge_test", Path(__file__).parents[1] / "integration/c4_vts/bridge.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def envelope(document=' {"pages": ["é"], "overlays": []} \n'):
    return {"id": BACKUP_ID, "device_id": "radio_1", "name": "Dashboard",
            "document": document, "sha256": hashlib.sha256(document.encode()).hexdigest()}


@asynccontextmanager
async def relay(reply=None, status=200, content_type="application/json", receive_timeout=10, document_limit=None, envelope_limit=None):
    received = []

    async def backend(request):
        received.append((request.method, request.path, dict(request.query), dict(request.headers), await request.read()))
        value = reply
        if value is None:
            sent = json.loads(received[-1][-1])
            value = {"id": sent["id"], "sha256": sent["sha256"], "created": status == 201}
        return web.Response(body=json.dumps(value).encode(), status=status, content_type=content_type,
                            headers={"Location": "/redirect"} if status == 302 else None)

    app = web.Application(client_max_size=6 * 1024 * 1024)
    app.router.add_route("*", "/api/v1/dashboard-backups", backend)
    app.router.add_route("*", "/api/v1/dashboard-backups/{id}", backend)
    async with TestServer(app) as upstream, aiohttp.ClientSession() as session:
        module = bridge_module()
        if document_limit is not None:
            module.MAX_BACKUP_DOCUMENT = document_limit
        if envelope_limit is not None:
            module.MAX_BACKUP_BODY = envelope_limit
        bridge = module.DashboardBackupBridge(session, str(upstream.make_url("")))
        bridge.receive_timeout = receive_timeout
        public = web.Application(client_max_size=6 * 1024 * 1024)
        public.router.add_route("*", PATH, bridge.handle)
        public.router.add_route("*", PATH + "/{id}", bridge.handle)
        async with TestClient(TestServer(public)) as client:
            yield client, received, bridge


@pytest.mark.asyncio
@pytest.mark.parametrize("status", [200, 201])
async def test_upload_exact_document_and_ack(status):
    sent = envelope()
    async with relay(status=status) as (client, received, _):
        response = await client.post(PATH, json=sent, headers={**AUTH, "X-Private": "ignored"})
        assert response.status == status
        assert (await response.json())["sha256"] == sent["sha256"]
        assert response.headers["Cache-Control"] == "no-store"
        assert json.loads(received[0][-1]) == sent
        assert received[0][3]["Authorization"] == AUTH["Authorization"]
        assert "X-Private" not in received[0][3]


@pytest.mark.asyncio
async def test_list_and_download_gets_preserve_document():
    sent = envelope()
    async with relay(reply={"items": [{key: value for key, value in sent.items() if key != "document"}]}) as (client, received, _):
        response = await client.get(PATH + "?device_id=radio_1", headers=AUTH)
        assert response.status == 200
        assert len((await response.json())["items"]) == 1
        assert received[0][:3] == ("GET", "/api/v1/dashboard-backups", {"device_id": "radio_1"})
    async with relay(reply=sent) as (client, received, _):
        response = await client.get(PATH + "/" + BACKUP_ID + "?device_id=radio_1", headers=AUTH)
        assert response.status == 200
        assert (await response.json())["document"] == sent["document"]
        assert response.headers["Cache-Control"] == "no-store"
        assert received[0][1].endswith(BACKUP_ID)


@pytest.mark.asyncio
@pytest.mark.parametrize("change", [{"id": BACKUP_ID.upper()}, {"device_id": "é"}, {"name": ""},
    {"name": "x" * 81}, {"document": {}}, {"sha256": "a" * 64}, {"document": "\ud800"}])
async def test_invalid_upload_never_reaches_backend(change):
    async with relay() as (client, received, _):
        response = await client.post(PATH, json={**envelope(), **change}, headers=AUTH)
        assert response.status == 422
        assert received == []


@pytest.mark.asyncio
@pytest.mark.parametrize("suffix", ["", "?device_id=", "?device_id=é", "?device_id=a&device_id=b", "?device_id=a&other=x",
    "/not-a-uuid?device_id=a", "/" + BACKUP_ID.upper() + "?device_id=a"])
async def test_invalid_get_scope_never_reaches_backend(suffix):
    async with relay() as (client, received, _):
        response = await client.get(PATH + suffix, headers=AUTH)
        assert response.status == 400
        assert received == []


@pytest.mark.asyncio
@pytest.mark.parametrize("reply,status,content_type", [
    ({"id": BACKUP_ID, "sha256": envelope()["sha256"], "created": True}, 202, "application/json"),
    ({"id": BACKUP_ID, "sha256": "0" * 64, "created": True}, 201, "application/json"),
    ({"id": BACKUP_ID, "sha256": envelope()["sha256"], "created": 1}, 201, "application/json"),
    ({}, 302, "application/json"), ({}, 200, "text/plain")])
async def test_false_ack_or_redirect_is_not_success(reply, status, content_type):
    async with relay(reply, status, content_type) as (client, received, _):
        response = await client.post(PATH, json=envelope(), headers=AUTH)
        assert response.status == 502
        assert len(received) == 1


@pytest.mark.asyncio
@pytest.mark.parametrize("change", [{"document": "changed"}, {"device_id": "other"}, {"id": "2b507d10-d496-4d27-817a-d2f02cb7fa0f"}])
async def test_download_rejects_hash_or_scope_mismatch(change):
    async with relay({**envelope(), **change}) as (client, _, _):
        response = await client.get(PATH + "/" + BACKUP_ID + "?device_id=radio_1", headers=AUTH)
        assert response.status == 502


@pytest.mark.asyncio
async def test_limits_auth_and_busy_are_bounded():
    async with relay(document_limit=1024) as (client, received, bridge):
        assert (await client.post(PATH, json=envelope())).status == 401
        oversized = json.dumps(envelope("é" * 513), ensure_ascii=False).encode()
        assert (await client.post(PATH, data=oversized, headers={**AUTH, "Content-Type": "application/json"})).status == 422
        for _ in range(8):
            await bridge.slots.acquire()
        assert (await client.post(PATH, json=envelope(), headers=AUTH)).status == 503
        for _ in range(8):
            bridge.slots.release()
        assert received == []


@pytest.mark.asyncio
async def test_chunked_envelope_and_list_reply_size_limits():
    async def chunks():
        for _ in range(3):
            yield b" " * 512
    async with relay(envelope_limit=1024) as (client, received, _):
        assert (await client.post(PATH, data=chunks(), headers=AUTH)).status == 413
        assert received == []
    async with relay({"items": [], "padding": "x" * (256 * 1024)}) as (client, _, _):
        assert (await client.get(PATH + "?device_id=radio_1", headers=AUTH)).status == 502


@pytest.mark.asyncio
async def test_document_above_legacy_two_mib_is_accepted():
    sent = envelope("x" * (3 * 1024 * 1024))
    async with relay() as (client, received, _):
        assert (await client.post(PATH, json=sent, headers=AUTH)).status == 200
        assert json.loads(received[0][-1])["document"] == sent["document"]


@pytest.mark.asyncio
@pytest.mark.parametrize("status", [401, 403, 404, 409, 422, 500])
async def test_backend_errors_remain_errors_and_are_not_cached(status):
    async with relay({"detail": "denied"}, status) as (client, _, _):
        response = await client.get(PATH + "?device_id=radio_1", headers=AUTH)
        assert response.status == status
        assert response.headers["Cache-Control"] == "no-store"


@pytest.mark.asyncio
async def test_unavailable_backend_does_not_ack():
    server = TestServer(web.Application())
    await server.start_server()
    url = str(server.make_url(""))
    await server.close()
    async with aiohttp.ClientSession() as session:
        bridge = bridge_module().DashboardBackupBridge(session, url)
        public = web.Application()
        public.router.add_post(PATH, bridge.handle)
        async with TestClient(TestServer(public)) as client:
            response = await client.post(PATH, json=envelope(), headers=AUTH)
            assert response.status == 503
            assert response.headers["Cache-Control"] == "no-store"


@pytest.mark.asyncio
async def test_slow_upload_releases_slot_and_errors_are_no_store():
    async def slow():
        yield b"{"
        await asyncio.sleep(.2)
        yield b"}"
    async with relay(receive_timeout=.03) as (client, received, _):
        response = await client.post(PATH, data=slow(), headers=AUTH)
        assert response.status == 408
        assert response.headers["Cache-Control"] == "no-store"
        assert received == []
        assert (await client.post(PATH, json=envelope(), headers=AUTH)).status == 200


@pytest.mark.asyncio
async def test_homeassistant_view_registration_forwarding_and_unload(monkeypatch):
    http = types.ModuleType("homeassistant.components.http")
    http.HomeAssistantView = type("HomeAssistantView", (), {})
    client_module = types.ModuleType("homeassistant.helpers.aiohttp_client")
    client_module.async_get_clientsession = lambda hass: object()
    monkeypatch.setitem(sys.modules, "homeassistant.components.http", http)
    monkeypatch.setitem(sys.modules, "homeassistant.helpers.aiohttp_client", client_module)
    package = "backup_integration_under_test"
    spec = importlib.util.spec_from_file_location(package, Path(__file__).parents[1] / "integration/c4_vts/__init__.py",
                                                submodule_search_locations=[str(Path(__file__).parents[1] / "integration/c4_vts")])
    module = importlib.util.module_from_spec(spec)
    monkeypatch.setitem(sys.modules, package, module)
    spec.loader.exec_module(module)
    views = []
    hass = types.SimpleNamespace(data={}, http=types.SimpleNamespace(register_view=views.append))
    entry = types.SimpleNamespace(data={"backend_url": "http://backend"},
                                  async_on_unload=lambda callback: None, add_update_listener=lambda callback: callback)
    assert await module.async_setup(hass, {})
    view = next(view for view in views if isinstance(view, module.C4DashboardBackupView))
    assert view.url == PATH and view.extra_urls == [PATH + "/{id}"]
    assert view.requires_auth is False
    assert view.max_body_size == bridge_module().MAX_BACKUP_BODY
    assert await module.async_setup_entry(hass, entry)
    assert isinstance(hass.data[module.DOMAIN]["dashboard_backup_bridge"], module.DashboardBackupBridge)
    forwarded = []

    async def handle(request, id=None):
        forwarded.append((request, id))
        return web.Response()

    hass.data[module.DOMAIN]["dashboard_backup_bridge"] = types.SimpleNamespace(handle=handle)
    request = object()
    await view.get(request, id=BACKUP_ID)
    await view.post(request)
    assert forwarded == [(request, BACKUP_ID), (request, None)]
    assert await module.async_unload_entry(hass, entry)
    unavailable = await view.get(request, id=BACKUP_ID)
    assert unavailable.status == 503
    assert unavailable.headers["Cache-Control"] == "no-store"


def test_only_dashboard_limits_are_expanded():
    module = bridge_module()
    assert module.MAX_BACKUP_DOCUMENT == 32 * 1024 * 1024
    assert module.MAX_BACKUP_BODY == 64 * 1024 * 1024 + 64 * 1024
    assert module.MAX_BACKUP_LIST == 256 * 1024
    assert module.MAX_BODY == 2 * 1024 * 1024
