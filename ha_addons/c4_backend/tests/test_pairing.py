import hashlib
import json

import pytest
from fastapi.testclient import TestClient

from app.main import create_app

ADMIN = {"Authorization": "Bearer test"}
DEVICE = {"device_id": "phone-123", "device_name": "Téléphone de test",
          "manufacturer": "Google", "model": "Pixel", "android_version": "16",
          "app_version": "1.0"}
TRIP = {"device_id": "phone-123", "id": 7, "started": 1796166000000,
        "ended": 1796169600000, "distance_km": 50.0, "fuel_litres": 3.5, "complete": True}


def bearer(index=0):
    return {"Authorization": "Bearer " + hashlib.sha256(f"pairing-fixture-{index}".encode()).hexdigest()}


def request_pairing(client, index=0):
    response = client.post("/api/v1/pairing/requests", headers=bearer(index), json=DEVICE)
    assert response.status_code == 201
    return response.json()["id"]


def test_approval_is_required_and_only_accepted_accounts_survive_restart(tmp_path):
    with TestClient(create_app(tmp_path, "test")) as client:
        request_id = request_pairing(client)
        assert client.get("/api/v1/trips", headers=bearer()).status_code == 401
        assert client.post("/api/v1/pairing/status", headers=bearer()).json()["status"] == "pending"
        assert client.post(f"/api/v1/access/requests/{request_id}/accept", headers=bearer()).status_code == 401
        response = client.post(f"/api/v1/access/requests/{request_id}/accept", headers=ADMIN)
        assert response.status_code == 200
        account = response.json()
        assert account["device_name"] == DEVICE["device_name"]
        assert client.post("/api/v1/pairing/status", headers=bearer()).json()["status"] == "accepted"
        assert client.post("/api/v1/trips", headers=bearer(), json=TRIP).status_code == 201
        request_pairing(client, 1)
    with TestClient(create_app(tmp_path, "test")) as client:
        listing = client.get("/api/v1/access", headers=ADMIN).json()
        assert listing["requests"] == []
        assert listing["accounts"][0]["id"] == account["id"]
        assert client.post("/api/v1/trips", headers=bearer(), json=TRIP).status_code == 200
        assert client.post("/api/v1/pairing/status", headers=bearer(1)).status_code == 404
    raw_token = bearer()["Authorization"][7:].encode()
    for path in tmp_path.rglob("*"):
        if path.is_file():
            assert raw_token not in path.read_bytes()


def test_last_ten_requests_are_volatile_idempotent_and_can_be_rejected(tmp_path):
    with TestClient(create_app(tmp_path, "test")) as client:
        first = request_pairing(client)
        for i in range(1, 11):
            request_pairing(client, i)
        listing = client.get("/api/v1/access", headers=ADMIN).json()
        assert len(listing["requests"]) == 10
        assert first not in [r["id"] for r in listing["requests"]]
        assert client.post("/api/v1/pairing/status", headers=bearer()).status_code == 404
        again = client.post("/api/v1/pairing/requests", headers=bearer(10), json=DEVICE)
        assert again.status_code == 200
        assert len(client.get("/api/v1/access", headers=ADMIN).json()["requests"]) == 10
        last = again.json()["id"]
        assert client.post(f"/api/v1/access/requests/{last}/reject", headers=ADMIN).status_code == 200
        assert client.post("/api/v1/pairing/status", headers=bearer(10)).json()["status"] == "rejected"
        assert client.get("/api/v1/trips", headers=bearer(10)).status_code == 401
        assert client.post(f"/api/v1/access/requests/{last}/accept", headers=ADMIN).status_code == 409
        assert client.get("/api/v1/access", headers=ADMIN).json()["accounts"] == []
    assert DEVICE["device_name"].encode() not in (tmp_path / "c4.sqlite3").read_bytes()
    assert DEVICE["device_id"].encode() not in (tmp_path / "c4.sqlite3").read_bytes()


def test_ingress_selection_needs_real_proxy_and_never_exposes_android_token(tmp_path):
    app = create_app(tmp_path, "test")
    with TestClient(app) as client:
        request_id = request_pairing(client)
        account = client.post(f"/api/v1/access/requests/{request_id}/accept", headers=ADMIN).json()
        spoof = {"X-Ingress-Path": "/api/hassio_ingress/fake", "X-Remote-User-Id": "admin"}
        assert client.get("/api/v1/access", headers=spoof).status_code == 401
        assert client.post("/api/v1/access/login", headers=spoof, json={"account_id": account["id"]}).status_code == 401
        assert client.get("/api/v1/access", headers=bearer()).status_code == 401
    with TestClient(app, client=("172.30.32.2", 10000)) as ingress:
        headers = {"X-Ingress-Path": "/api/hassio_ingress/verified"}
        listing = ingress.get("/api/v1/access", headers=headers)
        assert listing.status_code == 200
        assert "token" not in listing.text
        login = ingress.post("/api/v1/access/login", headers=headers, json={"account_id": account["id"]})
        assert login.status_code == 200
        token = login.json()["token"]
        assert token != bearer()["Authorization"][7:]
        assert ingress.get("/api/v1/trips", headers={"Authorization": "Bearer " + token}).status_code == 200
    with TestClient(app) as direct:
        browser = {"Authorization": "Bearer " + token}
        assert direct.get("/api/v1/access", headers=browser).status_code == 401
        assert direct.post("/api/v1/access/login", headers=browser, json={"account_id": account["id"]}).status_code == 401


def test_pairing_validation_expiry_and_no_cache(tmp_path, monkeypatch):
    from app import pairing
    now = [1000.0]
    monkeypatch.setattr(pairing.time, "monotonic", lambda: now[0])
    with TestClient(create_app(tmp_path, "test")) as client:
        assert client.post("/api/v1/pairing/requests", headers=ADMIN, json=DEVICE).status_code == 422
        assert client.post("/api/v1/pairing/requests", headers=bearer(), json={**DEVICE, "device_name": "x" * 257}).status_code == 422
        request_pairing(client)
        listing = client.get("/api/v1/access", headers=ADMIN)
        assert listing.headers["cache-control"] == "no-store"
        now[0] += 601
        assert client.get("/api/v1/access", headers=ADMIN).json()["requests"] == []
        assert client.post("/api/v1/pairing/status", headers=bearer()).status_code == 404


def test_device_tokens_only_upload_own_data_and_superseded_request_is_rejected(tmp_path):
    with TestClient(create_app(tmp_path, "test")) as client:
        request_id = request_pairing(client)
        client.post(f"/api/v1/access/requests/{request_id}/accept", headers=ADMIN)
        assert client.get("/api/v1/trips", headers=bearer()).status_code == 401
        assert client.get("/api/v1/editor/dbcs", headers=bearer()).status_code == 401
        assert client.post("/api/v1/trips", headers=bearer(), json={**TRIP, "device_id": "another-device"}).status_code == 403
        assert client.post("/api/v1/trips", headers=bearer(), json=TRIP).status_code == 201
        second = request_pairing(client, 1)
        client.post(f"/api/v1/access/requests/{second}/accept", headers=ADMIN)
        assert len(client.get("/api/v1/access", headers=ADMIN).json()["accounts"]) == 1
        assert client.post("/api/v1/pairing/status", headers=bearer()).json()["status"] == "rejected"


def test_candidate_flood_is_limited_but_existing_status_and_retry_still_work(tmp_path):
    with TestClient(create_app(tmp_path, "test")) as client:
        for index in range(30):
            request_pairing(client, index)
        assert client.post("/api/v1/pairing/requests", headers=bearer(30), json=DEVICE).status_code == 429
        assert client.post("/api/v1/pairing/requests", headers=bearer(29), json=DEVICE).status_code == 200
        assert client.post("/api/v1/pairing/status", headers=bearer(29)).json()["status"] == "pending"
