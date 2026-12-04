import json
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import pytest


def test_options_fail_closed_and_environment_can_override_file(tmp_path, monkeypatch):
    from app.runner import load_options
    options = tmp_path / "options.json"
    options.write_text(json.dumps({"api_token": "file-token-which-is-long-enough-123", "mqtt_enabled": False}))
    monkeypatch.setenv("C4_OPTIONS_FILE", str(options))
    monkeypatch.delenv("C4_API_TOKEN", raising=False)
    assert load_options()["mqtt_enabled"] is False
    monkeypatch.setenv("C4_API_TOKEN", "replacement-token-which-is-long-enough-123")
    assert load_options()["api_token"].startswith("replacement-")
    monkeypatch.setenv("C4_API_TOKEN", "short")
    with pytest.raises(ValueError):
        load_options()


def test_supervisor_mqtt_discovery_uses_service_credentials(monkeypatch):
    from app.runner import supervisor_mqtt
    seen = []

    class Handler(BaseHTTPRequestHandler):
        def do_GET(self):
            seen.append((self.path, self.headers.get("Authorization")))
            body = json.dumps({"result": "ok", "data": {"host": "core-mosquitto", "port": 1883,
                               "username": "backend", "password": "dummy-secret", "ssl": False}}).encode()
            self.send_response(200)
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *_):
            pass

    server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    monkeypatch.setenv("SUPERVISOR_TOKEN", "dummy-supervisor-token")
    try:
        settings = supervisor_mqtt(f"http://127.0.0.1:{server.server_port}")
        assert seen == [("/services/mqtt", "Bearer dummy-supervisor-token")]
        assert settings == {"host": "core-mosquitto", "port": 1883, "username": "backend",
                            "password": "dummy-secret", "tls": False}
    finally:
        server.shutdown()
        server.server_close()
        thread.join(timeout=2)


def test_supervisor_token_required(monkeypatch):
    from app.runner import supervisor_mqtt
    monkeypatch.delenv("SUPERVISOR_TOKEN", raising=False)
    with pytest.raises(ValueError):
        supervisor_mqtt()


def test_options_accept_explicit_test_token(tmp_path, monkeypatch):
    from app.runner import load_options
    options = tmp_path / "options.json"
    options.write_text(json.dumps({"api_token": "test", "mqtt_enabled": True}))
    monkeypatch.setenv("C4_OPTIONS_FILE", str(options))
    monkeypatch.delenv("C4_API_TOKEN", raising=False)
    assert load_options()["api_token"] == "test"


def test_integration_announcement_contains_no_backend_secret(monkeypatch):
    from app.ha_integration import announce_integration
    seen = []

    class Handler(BaseHTTPRequestHandler):
        def do_GET(self):
            assert self.path == "/addons/self/info"
            self.send_response(200)
            self.end_headers()
            self.wfile.write(b'{"result":"ok","data":{"ip_address":"172.30.33.7"}}')

        def do_POST(self):
            body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            seen.append((self.path, self.headers["Authorization"], body))
            self.send_response(200)
            self.end_headers()
            self.wfile.write(b'{"result":"ok","data":{"uuid":"abc"}}')

        def log_message(self, *_):
            pass

    server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    monkeypatch.setenv("SUPERVISOR_TOKEN", "dummy-supervisor-token")
    try:
        assert announce_integration(f"http://127.0.0.1:{server.server_port}") == "abc"
        assert seen == [("/discovery", "Bearer dummy-supervisor-token",
                         {"service": "c4_vts", "config": {"host": "172.30.33.7", "port": 8099}})]
    finally:
        server.shutdown()
        server.server_close()
        thread.join(timeout=2)
