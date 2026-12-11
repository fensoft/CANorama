import http.client
import json
import os
import secrets
import socket
import subprocess
import sys
import time


def test_real_server_android_replay_and_chunked_body_limit(tmp_path):
    # Separate process, actual HTTP, real runner options and persistent SQLite.
    with socket.socket() as available:
        available.bind(("127.0.0.1", 0))
        port = available.getsockname()[1]
    token = secrets.token_urlsafe(32)
    env = {**os.environ, "C4_API_TOKEN": token, "C4_DATA_DIR": str(tmp_path),
           "C4_OPTIONS_FILE": str(tmp_path / "absent.json"), "C4_PORT": str(port),
           "C4_HOST": "127.0.0.1"}
    process = subprocess.Popen([sys.executable, "-m", "app.runner"], env=env,
                               stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                               creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0)
    connection = http.client.HTTPConnection("127.0.0.1", port, timeout=5)
    try:
        deadline = time.monotonic() + 15
        while time.monotonic() < deadline:
            if process.poll() is not None:
                raise AssertionError(process.communicate()[0].decode())
            try:
                connection.request("GET", "/health")
                response = connection.getresponse()
                assert response.status == 200
                response.read()
                break
            except OSError:
                connection.close()
                time.sleep(0.1)
        else:
            raise AssertionError("Server did not start")
        connection.request("GET", "/")
        response = connection.getresponse()
        assert b"C4 VTS" in response.read()
        assert response.status == 200
        admin = {"Authorization": "Bearer " + token, "Content-Type": "application/json"}
        device_token = secrets.token_urlsafe(32)
        headers = {"Authorization": "Bearer " + device_token, "Content-Type": "application/json",
                   "Idempotency-Key": "radio-live-1"}
        connection.request("POST", "/api/v1/pairing/requests",
                           json.dumps({"device_id": "radio-live", "device_name": "Radio test"}), headers)
        response = connection.getresponse()
        assert response.status == 201
        pending = json.loads(response.read())
        connection.request("POST", "/api/v1/access/requests/" + pending["id"] + "/accept", headers=admin)
        response = connection.getresponse()
        assert response.status == 200
        account = json.loads(response.read())
        connection.request("POST", "/api/v1/access/login", json.dumps({"account_id": account["id"]}), admin)
        response = connection.getresponse()
        assert response.status == 200
        browser = {"Authorization": "Bearer " + json.loads(response.read())["token"]}
        trip = {"device_id": "radio-live", "id": 1, "started": 1796166000000,
                "ended": 1796169600000, "distance_km": 50, "fuel_litres": 3.5, "complete": True}
        for expected in (201, 200):
            connection.request("POST", "/api/v1/trips", json.dumps(trip), headers)
            response = connection.getresponse()
            assert response.status == expected
            response.read()
        connection.request("GET", "/api/v1/export", headers=browser)
        response = connection.getresponse()
        data = json.loads(response.read())
        assert len(data["trips"]) == 1
        assert data["trips"][0]["consumption_l_per_100km"] == 7
        connection.request("POST", "/api/v1/trips", (b" " * 65536 for _ in range(33)),
                           headers=headers, encode_chunked=True)
        response = connection.getresponse()
        assert response.status == 413
        response.read()
    finally:
        connection.close()
        process.terminate()
        try:
            process.communicate(timeout=10)
        except subprocess.TimeoutExpired:
            process.kill()
            process.communicate()
