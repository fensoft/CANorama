import hashlib
import json
import logging
import os
import re
import sqlite3
import threading
import uuid
from contextlib import contextmanager
from pathlib import Path

from .models import trip_summary


class Conflict(Exception):
    pass


class DeletionPending(Exception):
    pass


class Store:
    def __init__(self, data_dir):
        self.root = Path(data_dir)
        self.root.mkdir(parents=True, exist_ok=True)
        (self.root / "captures").mkdir(exist_ok=True)
        self._lock = threading.RLock()
        with self.connection() as db:
            db.executescript("""
                CREATE TABLE IF NOT EXISTS records (
                    kind TEXT NOT NULL, device TEXT NOT NULL, local_id INTEGER NOT NULL,
                    ended INTEGER NOT NULL, digest TEXT NOT NULL, body TEXT NOT NULL,
                    file TEXT, PRIMARY KEY(kind, device, local_id));
                CREATE INDEX IF NOT EXISTS records_ended ON records(kind, ended DESC);
                CREATE TABLE IF NOT EXISTS annotations (
                    id INTEGER PRIMARY KEY, device TEXT NOT NULL,
                    capture_id INTEGER NOT NULL, text TEXT NOT NULL, confidence TEXT NOT NULL);
                CREATE TABLE IF NOT EXISTS devices (id TEXT PRIMARY KEY);
                CREATE TABLE IF NOT EXISTS pending_deletions (
                    file TEXT PRIMARY KEY, device TEXT NOT NULL, local_id INTEGER NOT NULL);
                CREATE TABLE IF NOT EXISTS migrated_record_producers (
                    kind TEXT NOT NULL, device TEXT NOT NULL, local_id INTEGER NOT NULL,
                    producer_owner TEXT NOT NULL, PRIMARY KEY(kind,device,local_id,producer_owner));
                CREATE TABLE IF NOT EXISTS migrated_capture_groups (
                    device TEXT NOT NULL, upload_id INTEGER NOT NULL, producer_owner TEXT NOT NULL,
                    owner_id TEXT NOT NULL, PRIMARY KEY(device,upload_id,producer_owner));
            """)
            if 'owner_id' not in {r['name'] for r in db.execute('PRAGMA table_info(records)')}:
                db.execute("ALTER TABLE records ADD COLUMN owner_id TEXT NOT NULL DEFAULT ''")
            db.execute('CREATE INDEX IF NOT EXISTS records_owner ON records(owner_id,kind,ended DESC)')
        self._finish_deletions()
        self._clean_orphans()

    @contextmanager
    def connection(self):
        with self._lock:
            db = sqlite3.connect(self.root / "c4.sqlite3", timeout=15)
            db.execute('PRAGMA secure_delete=ON')
            db.row_factory = sqlite3.Row
            try:
                with db:
                    yield db
            finally:
                db.close()

    def put(self, kind, payload):
        from .ownership import owner_id
        body = json.dumps(payload, sort_keys=True, separators=(",", ":"), allow_nan=False)
        digest = hashlib.sha256(body.encode()).hexdigest()
        identity = (kind, payload["device_id"], payload["id"])
        with self.connection() as db:
            # Serialize readers/writers across processes as well as local threads.
            db.execute("BEGIN IMMEDIATE")
            old = db.execute("SELECT digest,file,owner_id FROM records WHERE kind=? AND device=? AND local_id=?", identity).fetchone()
            if old:
                if owner_id.get() is not None and old['owner_id'] != owner_id.get():
                    producer = db.execute('''SELECT 1 FROM migrated_record_producers
                        WHERE kind=? AND device=? AND local_id=? AND producer_owner=?''', (*identity, owner_id.get())).fetchone()
                    if not producer or old['digest'] != digest:
                        raise Conflict('Identifier already belongs to another account')
                if old["file"] and db.execute("SELECT 1 FROM pending_deletions WHERE file=?", (old["file"],)).fetchone():
                    raise Conflict("capture deletion pending; retry DELETE")
                if old["digest"] != digest:
                    raise Conflict("identifier already used with a different payload")
                return False
            filename = None
            if kind == "capture":
                filename = f"{uuid.uuid4().hex}.json"
                target = self.root / "captures" / filename
                temporary = target.with_suffix(".tmp")
                try:
                    with temporary.open("w", encoding="utf-8") as stream:
                        stream.write(body)
                        stream.flush()
                        os.fsync(stream.fileno())
                    os.replace(temporary, target)
                finally:
                    temporary.unlink(missing_ok=True)
                body = json.dumps({k: v for k, v in payload.items() if k != "frames"})
            try:
                db.execute("INSERT INTO records(kind,device,local_id,ended,digest,body,file,owner_id) VALUES (?,?,?,?,?,?,?,?)",
                           (*identity, payload["ended"], digest, body, filename, owner_id.get() or ''))
                if kind == "trip":
                    db.execute("INSERT OR IGNORE INTO devices VALUES (?)", (payload["device_id"],))
            except Exception:
                if filename:
                    (self.root / "captures" / filename).unlink(missing_ok=True)
                raise
        return True

    def _decode(self, row):
        if row["file"]:
            return json.loads((self.root / "captures" / row["file"]).read_text(encoding="utf-8"))
        return trip_summary(json.loads(row["body"]))

    def list(self, kind, limit=100, offset=0):
        from .ownership import clause
        condition, args = clause()
        with self.connection() as db:
            rows = db.execute("""SELECT * FROM records WHERE kind=? AND
                              (file IS NULL OR file NOT IN (SELECT file FROM pending_deletions))""" + condition + """
                              ORDER BY ended DESC, local_id DESC LIMIT ? OFFSET ?""",
                              (kind, *args, limit, offset)).fetchall()
            return [self._decode(row) for row in rows]

    def record(self, kind, device, local_id, db=None):
        from .ownership import clause
        if db is None:
            with self.connection() as connection:
                return self.record(kind, device, local_id, connection)
        condition, args = clause()
        return db.execute('SELECT * FROM records WHERE kind=? AND device=? AND local_id=?' + condition,
                          (kind, device, local_id, *args)).fetchone()

    def latest_trips(self):
        with self.connection() as db:
            rows = db.execute("""SELECT * FROM records r WHERE kind='trip' AND NOT EXISTS
                (SELECT 1 FROM records n WHERE n.kind='trip' AND n.device=r.device AND
                 (n.ended>r.ended OR (n.ended=r.ended AND n.local_id>r.local_id)))""").fetchall()
            return [self._decode(row) for row in rows]

    def device_ids(self):
        with self.connection() as db:
            return [row["id"] for row in db.execute("SELECT id FROM devices")]

    def annotate(self, device, local_id, annotation):
        with self.connection() as db:
            if self.record('capture', device, local_id, db) is None:
                return None
            if not db.execute("""SELECT 1 FROM records WHERE kind='capture' AND device=? AND local_id=?
                              AND file NOT IN (SELECT file FROM pending_deletions)""",
                              (device, local_id)).fetchone():
                return None
            cursor = db.execute("INSERT INTO annotations (device,capture_id,text,confidence) VALUES (?,?,?,?)",
                                (device, local_id, annotation["text"], annotation["confidence"]))
            return cursor.lastrowid

    def delete(self, kind, device, local_id):
        with self._lock:
            with self.connection() as db:
                db.execute("BEGIN IMMEDIATE")
                row = self.record(kind, device, local_id, db)
                if not row:
                    return False
                if row["file"]:
                    # Commit intent before unlink: recovery can finish either side
                    # of an interruption without losing the raw file reference.
                    db.execute("INSERT OR IGNORE INTO pending_deletions VALUES (?,?,?)",
                               (row["file"], device, local_id))
                else:
                    db.execute("DELETE FROM records WHERE kind=? AND device=? AND local_id=?", (kind, device, local_id))
            if row["file"]:
                self._finish_deletions()
                with self.connection() as db:
                    if db.execute("SELECT 1 FROM pending_deletions WHERE file=?", (row["file"],)).fetchone():
                        raise DeletionPending("Capture file is locked; retry deletion")
        return True

    def _finish_deletions(self):
        with self.connection() as db:
            db.execute("BEGIN IMMEDIATE")
            for row in db.execute("SELECT * FROM pending_deletions").fetchall():
                try:
                    (self.root / "captures" / row["file"]).unlink(missing_ok=True)
                except OSError:
                    logging.getLogger(__name__).warning("Capture deletion pending; retry or restart after unlocking storage")
                    continue
                db.execute("DELETE FROM records WHERE kind='capture' AND file=?", (row["file"],))
                db.execute("DELETE FROM annotations WHERE device=? AND capture_id=?", (row["device"], row["local_id"]))
                db.execute("DELETE FROM pending_deletions WHERE file=?", (row["file"],))

    def _clean_orphans(self):
        # A crash during ingestion can leave an uncommitted file. Match only names
        # generated by this store, and serialize against every ingestion process.
        with self.connection() as db:
            db.execute("BEGIN IMMEDIATE")
            referenced = {row["file"] for row in db.execute("SELECT file FROM records WHERE file IS NOT NULL")}
            for path in (self.root / "captures").iterdir():
                if path.name not in referenced and re.fullmatch(r"[0-9a-f]{32}\.(json|tmp)", path.name):
                    try:
                        path.unlink(missing_ok=True)
                    except OSError:
                        logging.getLogger(__name__).warning("Orphan capture cleanup deferred until next restart")

    def export(self):
        from .ownership import clause
        condition, args = clause()
        # A consistent view: same connection/transaction for all tables and files.
        with self.connection() as db:
            db.execute("BEGIN")
            rows = db.execute("""SELECT * FROM records WHERE (file IS NULL OR
                              file NOT IN (SELECT file FROM pending_deletions))""" + condition + ' ORDER BY ended,local_id', args).fetchall()
            captures = {(r['device'], r['local_id']) for r in rows if r['kind'] == 'capture'}
            return {"schema_version": 1,
                    "trips": [self._decode(row) for row in rows if row["kind"] == "trip"],
                    "captures": [self._decode(row) for row in rows if row["kind"] == "capture"],
                    "annotations": [dict(row) for row in db.execute("SELECT * FROM annotations ORDER BY id")
                                    if (row['device'], row['capture_id']) in captures]}
