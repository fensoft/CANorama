import json

import pytest
from fastapi.testclient import TestClient
from paired_client import paired_session


TOKEN = "test-access-token-at-least-32-characters"
AUTH = {"Authorization": f"Bearer {TOKEN}"}
TRIP = {"device_id": "radio-123", "id": 7, "started": 1796166000000,
        "ended": 1796169600000, "distance_km": 50.0,
        "fuel_litres": 3.5, "complete": True}


@pytest.fixture
def client(tmp_path):
    from app.main import create_app
    with TestClient(create_app(tmp_path, TOKEN)) as c:
        paired_session(c, "radio-123", TOKEN)
        yield c


def post_trip(client, trip=None, **kwargs):
    return client.post("/api/v1/trips", json=trip or TRIP, headers=client.device_headers, **kwargs)


def test_refuses_missing_or_weak_secret(tmp_path):
    from app.main import create_app
    for token in ("", "short", " " * 40):
        with pytest.raises(ValueError):
            create_app(tmp_path, token)


def test_explicit_test_token_is_accepted_but_authentication_stays_required(tmp_path):
    from app.main import create_app
    with TestClient(create_app(tmp_path, "test")) as client:
        assert client.get("/api/v1/access", headers={"Authorization": "Bearer test"}).status_code == 200
        assert client.get("/api/v1/trips", headers={"Authorization": "Bearer test"}).status_code == 401
        assert client.get("/api/v1/trips").status_code == 401
        assert client.get("/api/v1/trips", headers={"Authorization": "Bearer wrong"}).status_code == 401


def test_private_routes_need_token_even_with_ingress_headers(client):
    assert client.get("/health").status_code == 200
    for headers in ({}, {"Authorization": "Bearer wrong"},
                    {"X-Ingress-Path": "/foo", "X-Remote-User-Id": "admin"},
                    {"Authorization": "Bearer é".encode().decode("latin1")}):
        # httpx headers must be encoded to carry a non-ASCII credential.
        encoded = {k: v.encode("utf-8") for k, v in headers.items()}
        assert client.get("/api/v1/trips", headers=encoded).status_code == 401
    assert client.get("/api/v1/trips", headers=client.browser_headers).json() == []


def test_android_trip_contract_and_derived_values(client):
    headers = {**client.device_headers, "Idempotency-Key": "radio-123-7"}
    first = client.post("/api/v1/trips", json=TRIP, headers=headers)
    assert first.status_code == 201
    result = client.get("/api/v1/trips", headers=client.browser_headers).json()[0]
    assert result["distance_km"] == 50
    assert result["duration_seconds"] == 3600
    assert result["average_speed_kmh"] == 50
    assert result["consumption_l_per_100km"] == 7
    assert result["source"] == "simulation"


def test_duplicate_survives_restart_and_changed_data_conflicts(client, tmp_path):
    from app.main import create_app
    assert post_trip(client).status_code == 201
    with TestClient(create_app(tmp_path, TOKEN)) as restarted:
        paired_session(restarted, "radio-123", TOKEN)
        assert post_trip(restarted).status_code == 200
        assert post_trip(restarted, {**TRIP, "distance_km": 99}).status_code == 409
        assert len(restarted.get("/api/v1/trips", headers=restarted.browser_headers).json()) == 1


def test_key_must_match_android_identity(client):
    r = client.post("/api/v1/trips", json=TRIP,
                    headers={**client.device_headers, "Idempotency-Key": "another-record"})
    assert r.status_code == 409


@pytest.mark.parametrize("changes", [
    {"distance_km": -1}, {"fuel_litres": -1}, {"ended": TRIP["started"] - 1},
    {"device_id": "../../evil"}, {"device_id": "wild+card"}, {"id": 0},
    {"started": True}, {"complete": "true"}, {"id": 1.1},
    {"vin": "private"}, {"source": "invented"},
])
def test_invalid_trips_are_rejected(client, changes):
    if "device_id" in changes:
        from pydantic import ValidationError
        from app.models import Trip
        with pytest.raises(ValidationError):
            Trip.model_validate({**TRIP, **changes})
    expected = 403 if "device_id" in changes else 422
    assert post_trip(client, {**TRIP, **changes}).status_code == expected


def test_non_finite_numbers_rejected(client):
    body = json.dumps({**TRIP, "distance_km": float("inf")})
    assert client.post("/api/v1/trips", content=body,
                       headers={**client.device_headers, "Content-Type": "application/json"}).status_code == 422


def test_absurd_finite_measurements_rejected(client):
    assert post_trip(client, {**TRIP, "distance_km": 1e308}).status_code == 422


def test_subnormal_distance_does_not_break_json_responses(client):
    assert post_trip(client, {**TRIP, "distance_km": 5e-324}).status_code == 201
    result = client.get("/api/v1/trips", headers=client.browser_headers).json()[0]
    assert result["consumption_l_per_100km"] is None


def test_incomplete_or_zero_trip_has_no_derived_measurements(client):
    post_trip(client, {**TRIP, "complete": False})
    post_trip(client, {**TRIP, "id": 8, "distance_km": 0, "ended": TRIP["started"]})
    for trip in client.get("/api/v1/trips", headers=client.browser_headers).json():
        assert trip["consumption_l_per_100km"] is None
        assert trip["average_speed_kmh"] is None


def test_body_limit_applies_to_chunked_requests(client):
    chunks = (b" " * 65536 for _ in range(33))
    assert client.post("/api/v1/trips", content=chunks, headers=client.device_headers).status_code == 413


def test_export_and_delete_trip(client):
    post_trip(client)
    assert client.get("/api/v1/export", headers=client.browser_headers).json()["trips"][0]["id"] == 7
    assert client.delete("/api/v1/trips/radio-123/7", headers=client.browser_headers).status_code == 204
    assert client.get("/api/v1/trips", headers=client.browser_headers).json() == []
    assert client.delete("/api/v1/trips/radio-123/7", headers=client.browser_headers).status_code == 404


def capture(**changes):
    return {"device_id": "radio-123", "id": 3, "started": TRIP["started"],
            "ended": TRIP["ended"], "frames": [
                {"bus": "Confort", "can_id": 416, "extended": False,
                 "count": 100, "dlc": 4, "period_ms": 100.0}], **changes}


def test_capture_statistics_annotations_and_raw_consent(client, tmp_path):
    raw = capture(frames=[{"bus": "Confort", "can_id": 416, "extended": False,
                          "count": 100, "dlc": 4, "samples": ["01020304"]}])
    assert client.post("/api/v1/captures", json=raw, headers=client.device_headers).status_code == 422
    assert client.post("/api/v1/captures", json={**raw, "raw_consent": True},
                       headers=client.device_headers).status_code == 201
    assert client.post("/api/v1/captures", json={**raw, "raw_consent": True},
                       headers=client.device_headers).status_code == 200
    annotation = {"text": "Bouton volume observé", "confidence": "candidate"}
    assert client.post("/api/v1/captures/radio-123/3/annotations", json=annotation,
                       headers=client.browser_headers).status_code == 201
    exported = client.get("/api/v1/export", headers=client.browser_headers).json()
    assert exported["captures"][0]["frames"][0]["samples"] == ["01020304"]
    assert exported["annotations"][0]["text"] == annotation["text"]
    assert list((tmp_path / "captures").glob("*.json"))
    assert client.delete("/api/v1/captures/radio-123/3", headers=client.browser_headers).status_code == 204
    assert client.get("/api/v1/export", headers=client.browser_headers).json()["annotations"] == []
    assert list((tmp_path / "captures").glob("*.json")) == []


@pytest.mark.parametrize("frame", [
    {"can_id": 2048}, {"can_id": -1}, {"dlc": 9}, {"count": 0},
    {"samples": ["GG"]}, {"samples": ["00"], "dlc": 4}, {"period_ms": -1},
])
def test_invalid_can_statistics(client, frame):
    payload = capture(raw_consent=True)
    payload["frames"][0].update(frame)
    assert client.post("/api/v1/captures", json=payload, headers=client.device_headers).status_code == 422


def test_annotation_needs_existing_capture(client):
    assert client.post("/api/v1/captures/radio-123/9/annotations",
                       json={"text": "test"}, headers=client.browser_headers).status_code == 404


def test_capture_unlink_failure_returns_retryable_error(client, tmp_path, monkeypatch):
    from pathlib import Path
    client.post("/api/v1/captures", json=capture(), headers=client.device_headers)
    unlink = Path.unlink

    def blocked(path, *args, **kwargs):
        if path.suffix == ".json":
            raise PermissionError("capture is locked")
        return unlink(path, *args, **kwargs)

    with monkeypatch.context() as patch:
        patch.setattr(Path, "unlink", blocked)
        response = client.delete("/api/v1/captures/radio-123/3", headers=client.browser_headers)
        assert response.status_code == 503
        assert list((tmp_path / "captures").glob("*.json"))
    assert client.delete("/api/v1/captures/radio-123/3", headers=client.browser_headers).status_code == 204
    assert list((tmp_path / "captures").glob("*.json")) == []


def test_restart_completes_interrupted_capture_deletion(client, tmp_path):
    from app.store import Store
    client.post("/api/v1/captures", json=capture(), headers=client.device_headers)
    store = Store(tmp_path)
    with store.connection() as db:
        row = db.execute("SELECT file,device,local_id FROM records WHERE kind='capture'").fetchone()
        db.execute("INSERT INTO pending_deletions VALUES (?,?,?)", tuple(row))
    recovered = Store(tmp_path)
    assert recovered.export()["captures"] == []
    assert list((tmp_path / "captures").glob("*.json")) == []


def test_restart_cleans_only_owned_orphan_capture_files(tmp_path):
    from app.store import Store
    store = Store(tmp_path)
    folder = tmp_path / "captures"
    orphan = folder / ("a" * 32 + ".json")
    orphan.write_text("{}")
    unrelated = folder / "notes.json"
    unrelated.write_text("{}")
    Store(tmp_path)
    assert not orphan.exists()
    assert unrelated.exists()


def test_latest_is_chronological_not_upload_order(tmp_path):
    from app.main import create_app
    from app.store import Store
    with TestClient(create_app(tmp_path, TOKEN)) as client:
        paired_session(client, "radio-123", TOKEN)
        post_trip(client, {**TRIP, "id": 8, "ended": TRIP["ended"] + 1000})
        post_trip(client)
    assert Store(tmp_path).latest_trips()[0]["id"] == 8


def test_html_does_not_expose_data_or_token(client):
    post_trip(client)
    response = client.get("/")
    assert response.status_code == 200
    assert TOKEN not in response.text
    assert "radio-123" not in response.text

def test_capture_full_log_roundtrip_and_retry(client):
    capture = {"device_id": "radio-123", "id": 71, "started": 1000, "ended": 2000,
               "raw_consent": True, "frames": [],
               "raw_entries": [{"time": 1100, "bus": "Confort", "kind": "frame", "body": "0x1A0 · 4 · 01 00 00 00"},
                               {"time": 1200, "bus": "Confort", "kind": "marker", "body": "test"}]}
    first = client.post("/api/v1/captures", json=capture, headers=client.device_headers)
    assert first.status_code == 201
    assert client.post("/api/v1/captures", json=capture, headers=client.device_headers).status_code == 200
    assert client.get("/api/v1/captures", headers=client.browser_headers).json()[0]["raw_entries"] == capture["raw_entries"]
    assert client.post("/api/v1/captures", json={**capture, "id": 72, "raw_consent": False}, headers=client.device_headers).status_code == 422
