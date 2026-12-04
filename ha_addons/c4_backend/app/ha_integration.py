"""Install the bundled integration without editing HA YAML or private storage."""
import hashlib
import json
import logging
import os
from pathlib import Path
import threading
from urllib.request import Request, urlopen
import uuid
import zipfile

LOG = logging.getLogger(__name__)
MARKER = ".c4_backend_bundle.json"


class InstallConflict(Exception):
    pass


def _digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _atomic_write(path, content, staging_dir=None):
    path.parent.mkdir(parents=True, exist_ok=True)
    # Keep crash-left temporary files outside the integration ownership scan,
    # on the same filesystem so the final rename remains atomic.
    temporary = Path(staging_dir or path.parent) / (".c4_vts-write-" + uuid.uuid4().hex + ".tmp")
    try:
        with temporary.open("wb") as stream:
            stream.write(content)
            stream.flush()
            os.fsync(stream.fileno())
        os.replace(temporary, path)
    finally:
        temporary.unlink(missing_ok=True)


def install_bundle(bundle, config_dir, data_dir):
    bundle, config_dir, data_dir = Path(bundle), Path(config_dir), Path(data_dir)
    if not config_dir.is_dir():
        return False
    parent = config_dir / "custom_components"
    target = parent / "c4_vts"
    if parent.is_symlink() or target.is_symlink():
        raise InstallConflict("Integration folder must not be a symbolic link")
    files = {p.relative_to(bundle).as_posix(): p for p in bundle.rglob("*")
             if p.is_file() and p.suffix in (".py", ".json")}
    if "manifest.json" not in files or "__init__.py" not in files:
        raise InstallConflict("Integration bundle is incomplete")
    hashes = {name: _digest(path) for name, path in files.items()}
    old = {}
    marker = target / MARKER
    managed = target.exists() and any(target.iterdir())
    if managed:
        if not marker.is_file() or marker.is_symlink():
            raise InstallConflict("Existing integration is not managed by this add-on")
        metadata = json.loads(marker.read_text(encoding="utf-8"))
        if not isinstance(metadata, dict) or not isinstance(metadata.get("hashes"), dict):
            raise InstallConflict("Integration ownership marker is invalid")
        old = metadata["hashes"]
        for path in target.rglob("*"):
            relative = path.relative_to(target).as_posix()
            if path.is_symlink():
                raise InstallConflict("Integration contains a symbolic link")
            if not path.is_file() or path.name == MARKER or "__pycache__" in path.parts:
                continue
            if _digest(path) not in (old.get(relative), hashes.get(relative)):
                raise InstallConflict("Integration has local modifications; automatic update refused")
        if hashes == old and all((target / name).is_file() and _digest(target / name) == digest
                                 for name, digest in hashes.items()):
            return False
        backups = data_dir / "integration_backups"
        backups.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(backups / (uuid.uuid4().hex + ".zip"), "w", zipfile.ZIP_DEFLATED) as archive:
            for path in target.rglob("*"):
                if path.is_file() and "__pycache__" not in path.parts:
                    archive.write(path, path.relative_to(target).as_posix())
    else:
        target.mkdir(parents=True, exist_ok=True)
        # A durable marker precedes the first payload file, allowing interrupted
        # first installations to resume without adopting an unmanaged directory.
        _atomic_write(marker, json.dumps({"hashes": hashes}).encode(), parent)
    for name, source in files.items():
        if any(p.is_symlink() for p in (target / name).parents if p != config_dir.parent):
            raise InstallConflict("Integration path contains a symbolic link")
        _atomic_write(target / name, source.read_bytes(), parent)
    for name in old.keys() - hashes.keys():
        # Old manifest names are used only if they stay inside the integration.
        candidate = target / name
        if candidate.resolve().is_relative_to(target.resolve()):
            candidate.unlink(missing_ok=True)
    _atomic_write(marker, json.dumps({"hashes": hashes}, sort_keys=True).encode(), parent)
    return True


def announce_integration(base_url="http://supervisor"):
    token = os.environ.get("SUPERVISOR_TOKEN")
    if not token:
        raise ValueError("Supervisor token unavailable")
    info_request = Request(base_url + "/addons/self/info", headers={"Authorization": "Bearer " + token})
    with urlopen(info_request, timeout=5) as response:
        info = json.load(response)
    if info.get("result") != "ok":
        raise RuntimeError("Supervisor app information unavailable")
    host = info["data"]["ip_address"]
    request = Request(base_url + "/discovery", method="POST",
                      headers={"Authorization": "Bearer " + token, "Content-Type": "application/json"},
                      data=json.dumps({"service": "c4_vts", "config": {"host": host, "port": 8099}}).encode())
    with urlopen(request, timeout=5) as response:
        result = json.load(response)
    if result.get("result") != "ok":
        raise RuntimeError("Supervisor discovery unavailable")
    return result["data"]["uuid"]


class IntegrationDiscovery:
    def __init__(self):
        self.halt = threading.Event()
        self.thread = None

    def start(self, store):
        self.thread = threading.Thread(target=self._run, name="c4-discovery", daemon=True)
        self.thread.start()

    def _run(self):
        while not self.halt.is_set():
            try:
                announce_integration()
                LOG.info("C4 integration announced; public route: /api/c4_vts/trips")
                return
            except Exception:
                LOG.warning("Integration discovery pending; retry in 30 seconds")
            self.halt.wait(30)

    def stop(self):
        self.halt.set()
        if self.thread:
            self.thread.join(timeout=6)


class Workers:
    def __init__(self, workers):
        self.workers = workers

    def start(self, store):
        for worker in self.workers:
            worker.start(store)

    def stop(self):
        for worker in reversed(self.workers):
            worker.stop()
