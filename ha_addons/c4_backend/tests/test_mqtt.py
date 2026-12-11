import json
import socket
import threading
import time

from app.models import trip_summary
from test_api import TRIP


def test_discovery_uses_stable_safe_identity_and_trip_units():
    from app.mqtt import discovery_messages, state_message
    messages = discovery_messages(TRIP["device_id"])
    configs = {topic.rsplit("/", 2)[-2]: json.loads(payload) for topic, payload in messages}
    assert configs["distance_km"]["unit_of_measurement"] == "km"
    assert configs["duration_seconds"]["device_class"] == "duration"
    assert configs["last_trip_end"]["device_class"] == "timestamp"
    assert all(c["device"]["identifiers"] == ["c4_vts_radio-123"] for c in configs.values())
    assert all(c["availability_topic"] == "c4_vts/backend/availability" for c in configs.values())
    # A per-trip distance is not a monotonically increasing odometer.
    assert all(c.get("state_class") != "total_increasing" for c in configs.values())
    state = json.loads(state_message(trip_summary({**TRIP, "source": "simulation"})))
    assert state["source"] == "simulation"
    assert state["consumption_l_per_100km"] == 7
    assert state["last_trip_end"].endswith("+00:00")


def test_incomplete_measurements_are_json_null():
    from app.mqtt import state_message
    trip = trip_summary({**TRIP, "source": "simulation", "complete": False})
    state = json.loads(state_message(trip))
    assert state["consumption_l_per_100km"] is None
    assert state["average_speed_kmh"] is None


class LocalBroker:
    """Minimal MQTT 3.1.1 wire peer: exercises actual Paho networking and QoS 1."""
    def __init__(self):
        self.messages = []
        self.socket = socket.socket()
        self.socket.bind(("127.0.0.1", 0))
        self.socket.listen()
        self.socket.settimeout(0.1)
        self.port = self.socket.getsockname()[1]
        self.stopped = threading.Event()
        self.thread = threading.Thread(target=self.run, daemon=True)
        self.thread.start()

    def run(self):
        conn = None
        try:
            while not self.stopped.is_set():
                try:
                    conn, _ = self.socket.accept()
                    break
                except TimeoutError:
                    continue
            if conn is None:
                return
            conn.settimeout(0.1)
            data = bytearray()
            while not self.stopped.is_set():
                try:
                    received = conn.recv(65536)
                    if not received:
                        break
                    data.extend(received)
                except TimeoutError:
                    continue
                while len(data) >= 2:
                    size, multiplier, pos = 0, 1, 1
                    while True:
                        if pos >= len(data):
                            break
                        byte = data[pos]
                        size += (byte & 127) * multiplier
                        multiplier *= 128
                        pos += 1
                        if not byte & 128:
                            break
                    if byte & 128 or len(data) < pos + size:
                        break
                    header, body = data[0], bytes(data[pos:pos + size])
                    del data[:pos + size]
                    if header >> 4 == 1:
                        conn.sendall(b"\x20\x02\x00\x00")
                    elif header >> 4 == 3:
                        n = int.from_bytes(body[:2])
                        topic = body[2:2 + n].decode()
                        start = n + 2
                        if (header >> 1) & 3:
                            conn.sendall(b"\x40\x02" + body[start:start + 2])
                            start += 2
                        self.messages.append((topic, body[start:].decode(), bool(header & 1)))
                    elif header >> 4 == 12:
                        conn.sendall(b"\xd0\x00")
        except OSError:
            if not self.stopped.is_set():
                raise
        finally:
            if conn:
                conn.close()

    def close(self):
        self.stopped.set()
        self.thread.join(timeout=3)
        self.socket.close()


def until(predicate):
    deadline = time.monotonic() + 8
    while time.monotonic() < deadline:
        if predicate():
            return
        time.sleep(0.02)
    assert predicate(), "MQTT publication not received within 8 seconds"


def test_real_mqtt_delivery_and_clearing_deleted_trip(tmp_path):
    from app.mqtt import MqttWorker
    from app.store import Store
    broker = LocalBroker()
    store = Store(tmp_path)
    store.put("trip", {**TRIP, "source": "simulation"})
    worker = MqttWorker("127.0.0.1", broker.port, interval=0.1)
    worker.start(store)
    topic = "c4_vts/radio-123/last_trip"
    try:
        until(lambda: any(t == topic and json.loads(p)["distance_km"] == 50
                          for t, p, _ in broker.messages))
        assert any(t.startswith("homeassistant/sensor/") and retained
                   for t, _, retained in broker.messages)
        store.delete("trip", "radio-123", 7)
        until(lambda: any(t == topic and json.loads(p)["distance_km"] is None
                          for t, p, _ in broker.messages))
    finally:
        worker.stop()
        broker.close()


def test_broker_unavailable_does_not_prevent_ingestion(tmp_path):
    from app.main import create_app
    from app.mqtt import MqttWorker
    from fastapi.testclient import TestClient
    from test_api import TOKEN
    from paired_client import paired_session
    # Bind without listening, so no unrelated local broker can answer.
    with socket.socket() as reserved:
        reserved.bind(("127.0.0.1", 0))
        worker = MqttWorker("127.0.0.1", reserved.getsockname()[1], interval=0.1)
        with TestClient(create_app(tmp_path, TOKEN, worker)) as client:
            paired_session(client, "radio-123", TOKEN)
            assert client.post("/api/v1/trips", json=TRIP, headers=client.device_headers).status_code == 201
            assert len(client.get("/api/v1/trips", headers=client.browser_headers).json()) == 1
