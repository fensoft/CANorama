import json
import logging
import threading
from datetime import datetime, timezone

import paho.mqtt.client as mqtt


LOG = logging.getLogger(__name__)
AVAILABILITY = "c4_vts/backend/availability"
SENSORS = {
    "distance_km": ("Last trip distance", "km", "distance"),
    "fuel_litres": ("Last trip fuel", "L", "volume"),
    "duration_seconds": ("Last trip duration", "s", "duration"),
    "average_speed_kmh": ("Last trip average speed", "km/h", "speed"),
    "consumption_l_per_100km": ("Last trip consumption", "L/100 km", None),
    "last_trip_end": ("Last trip end", None, "timestamp"),
    "source": ("Last trip source", None, None),
}


def discovery_messages(device):
    # MQTT discovery has no per-viewer locale. Keep metadata invariant; browser
    # language must never rename retained entities or change identifiers/topics.
    for key, (name, unit, device_class) in SENSORS.items():
        config = {"name": name, "unique_id": f"c4_vts_{device}_{key}",
                  "state_topic": f"c4_vts/{device}/last_trip",
                  "value_template": "{{ value_json." + key + " | default(none) }}",
                  "availability_topic": AVAILABILITY,
                  "device": {"identifiers": [f"c4_vts_{device}"],
                             "name": f"C4 VTS — {device}", "manufacturer": "fensoft",
                             "model": "Android trips (declared source)"}}
        if unit:
            config["unit_of_measurement"] = unit
        if device_class:
            config["device_class"] = device_class
        yield f"homeassistant/sensor/c4_vts_{device}/{key}/config", json.dumps(config, ensure_ascii=False)


def state_message(trip):
    state = {key: trip.get(key) if trip else None for key in SENSORS}
    if trip:
        state["last_trip_end"] = datetime.fromtimestamp(trip["ended"] / 1000, timezone.utc).isoformat()
    return json.dumps(state, allow_nan=False)


class MqttWorker:
    """Republish the durable last-trip snapshots; HTTP never waits for the broker.

    A resolver allows HA's Supervisor service discovery to recover after an outage.
    Paho handles reconnects; snapshots/discovery are retained and refreshed after
    reconnect or a Home Assistant restart, without relying on an in-memory queue.
    """
    def __init__(self, host=None, port=1883, username=None, password=None,
                 interval=30, resolver=None, tls=False):
        self.settings = {"host": host, "port": port, "username": username,
                         "password": password, "tls": tls}
        self.resolver = resolver
        self.interval = interval
        self.halt = threading.Event()
        self.wake = threading.Event()
        self.client = None
        self.thread = None

    def start(self, store):
        self.store = store
        self.halt.clear()
        self.thread = threading.Thread(target=self._run, name="c4-mqtt", daemon=True)
        self.thread.start()

    def _connect(self):
        settings = self.resolver() if self.resolver else self.settings
        client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2,
                             client_id="c4-vts-backend", protocol=mqtt.MQTTv311)
        client.max_queued_messages_set(1000)
        client.will_set(AVAILABILITY, "offline", qos=1, retain=True)
        if settings.get("username"):
            client.username_pw_set(settings["username"], settings.get("password"))
        if settings.get("tls"):
            client.tls_set()
        client.on_connect = lambda *_: self.wake.set()
        client.reconnect_delay_set(min_delay=1, max_delay=30)
        client.connect_async(settings["host"], int(settings.get("port", 1883)), keepalive=60)
        client.loop_start()
        self.client = client

    def _snapshot(self):
        # Serialize ingestion/deletion against the snapshot, including the read of
        # known devices, so a deleted last trip becomes null on the next refresh.
        with self.store.connection():
            latest = {t["device_id"]: t for t in self.store.latest_trips()}
            devices = self.store.device_ids()
        for device in devices:
            for topic, payload in discovery_messages(device):
                self._publish(topic, payload)
            self._publish(f"c4_vts/{device}/last_trip", state_message(latest.get(device)))
        self._publish(AVAILABILITY, "online")

    def _publish(self, topic, payload):
        result = self.client.publish(topic, payload, qos=1, retain=True)
        if result.rc != mqtt.MQTT_ERR_SUCCESS:
            raise RuntimeError("MQTT publication deferred")

    def _run(self):
        while not self.halt.is_set():
            try:
                if self.client is None:
                    self._connect()
                if self.client.is_connected():
                    self._snapshot()
            except Exception:
                # Do not log broker credentials, tokens or vehicle payloads.
                LOG.warning("MQTT unavailable; saved data will be retried")
            self.wake.wait(self.interval)
            self.wake.clear()

    def stop(self):
        self.halt.set()
        self.wake.set()
        if self.thread:
            self.thread.join(timeout=10)
        if self.client:
            try:
                if self.client.is_connected():
                    self.client.publish(AVAILABILITY, "offline", qos=1, retain=True).wait_for_publish(timeout=2)
            finally:
                self.client.disconnect()
                self.client.loop_stop()
