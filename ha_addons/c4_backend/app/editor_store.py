import json
import logging
import os
import re
import uuid
import csv
import io
from datetime import datetime, timezone

from .store import Conflict, DeletionPending
from .can_dumps import parse_dump
from .ownership import account_scope, clause, owner_id


def now():
    return datetime.now(timezone.utc).isoformat()


class EditorStore:
    """Immutable project versions and recoverable raw dump storage."""
    def __init__(self, store):
        self.store = store
        self.files = store.root / 'editor' / 'dumps'
        self.files.mkdir(parents=True, exist_ok=True)
        with store.connection() as db:
            db.executescript('''
                CREATE TABLE IF NOT EXISTS dbc_revisions (
                    id TEXT NOT NULL, revision INTEGER NOT NULL, definition TEXT NOT NULL,
                    dbc TEXT NOT NULL, created_at TEXT NOT NULL, PRIMARY KEY(id,revision));
                CREATE TABLE IF NOT EXISTS editor_dumps (
                    id TEXT PRIMARY KEY, metadata TEXT NOT NULL, deleting INTEGER NOT NULL DEFAULT 0);
                CREATE TABLE IF NOT EXISTS dump_links (
                    dump_id TEXT NOT NULL, project_id TEXT NOT NULL, revision INTEGER NOT NULL,
                    channel TEXT NOT NULL, PRIMARY KEY(dump_id, project_id, channel));
                CREATE TABLE IF NOT EXISTS editor_dump_tombstones (id TEXT PRIMARY KEY);
                CREATE TABLE IF NOT EXISTS decoder_bindings (channel TEXT PRIMARY KEY, project_id TEXT NOT NULL);
                CREATE INDEX IF NOT EXISTS capture_upload_group ON records
                    (device,COALESCE(json_extract(body,'$.upload_id'),local_id)) WHERE kind='capture';
            ''')
            if 'storage_key' not in {r['name'] for r in db.execute('PRAGMA table_info(editor_dumps)')}:
                db.execute('ALTER TABLE editor_dumps ADD COLUMN storage_key TEXT')
                db.execute('UPDATE editor_dumps SET storage_key=id')
            if 'owner_id' not in {r['name'] for r in db.execute('PRAGMA table_info(editor_dumps)')}:
                db.execute("ALTER TABLE editor_dumps ADD COLUMN owner_id TEXT NOT NULL DEFAULT ''")
            db.execute('CREATE INDEX IF NOT EXISTS dumps_owner ON editor_dumps(owner_id,deleting)')
        self.finish_deletions()
        with store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            referenced = {r['storage_key'] for r in db.execute('SELECT storage_key FROM editor_dumps')}
            for path in self.files.iterdir():
                if re.fullmatch(r'[a-f0-9]{32}\.(txt|json|tmp)', path.name) and path.stem not in referenced:
                    try:
                        path.unlink(missing_ok=True)
                    except OSError:
                        logging.getLogger(__name__).warning('Editor orphan cleanup deferred')
        self.recover_captures()

    def project(self, identity, revision=None, db=None):
        if db is None:
            with self.store.connection() as db:
                return self.project(identity, revision, db)
        row = db.execute('SELECT * FROM dbc_revisions WHERE id=? ' +
                         ('AND revision=?' if revision is not None else 'ORDER BY revision DESC LIMIT 1'),
                         (identity, revision) if revision is not None else (identity,)).fetchone()
        if row is None:
            raise KeyError('DBC project or revision not found')
        return {'id': row['id'], 'revision': row['revision'], 'definition': json.loads(row['definition']),
                'created_at': row['created_at']}, row['dbc']

    def save(self, definition, text, identity=None, base_revision=None):
        identity = identity or uuid.uuid4().hex
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            revision = 1
            if base_revision is not None:
                previous, _ = self.project(identity, db=db)
                if previous['revision'] != base_revision:
                    raise Conflict('DBC changed; reload the project before saving')
                revision = base_revision + 1
            timestamp = now()
            db.execute('INSERT INTO dbc_revisions VALUES (?,?,?,?,?)',
                       (identity, revision, json.dumps(definition, allow_nan=False), text, timestamp))
            return self.project(identity, revision, db)[0]

    def projects(self):
        with self.store.connection() as db:
            rows = db.execute('''SELECT r.* FROM dbc_revisions r WHERE revision=
                (SELECT MAX(revision) FROM dbc_revisions WHERE id=r.id) ORDER BY created_at DESC''').fetchall()
        result = []
        for row in rows:
            definition = json.loads(row['definition'])
            result.append({k: definition[k] for k in ('title', 'bus', 'source', 'confidence')} |
                          {'id': row['id'], 'revision': row['revision'], 'created_at': row['created_at'],
                           'message_count': len(definition['messages'])})
        return result

    def history(self, identity):
        self.project(identity)
        with self.store.connection() as db:
            rows = db.execute('SELECT * FROM dbc_revisions WHERE id=? ORDER BY revision DESC', (identity,)).fetchall()
        return [{'revision': r['revision'], 'created_at': r['created_at'],
                 'title': json.loads(r['definition'])['title'],
                 'message_count': len(json.loads(r['definition'])['messages'])} for r in rows]

    def _atomic(self, target, content):
        temporary = target.with_suffix('.tmp')
        try:
            with temporary.open('w', encoding='utf-8', newline='') as stream:
                stream.write(content)
                stream.flush()
                os.fsync(stream.fileno())
            os.replace(temporary, target)
        finally:
            temporary.unlink(missing_ok=True)

    def import_dump(self, filename, content, parsed, source, identity=None, origin=None):
        automatic = identity is not None
        identity = identity or uuid.uuid4().hex
        storage_key = uuid.uuid4().hex if automatic else identity
        metadata = {'id': identity, 'filename': filename, 'format': parsed['format'], 'source': source,
                    'frame_count': len(parsed['frames']), 'marker_count': len(parsed['markers']),
                    'channels': parsed['channels'], 'created_at': now(), 'stats': parsed['stats'],
                    'warnings': parsed['warnings'], 'origin': origin}
        previous = None
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            if db.execute('SELECT 1 FROM editor_dump_tombstones WHERE id=?', (identity,)).fetchone():
                return None
            old = db.execute('SELECT storage_key,owner_id FROM editor_dumps WHERE id=?', (identity,)).fetchone()
            if old and owner_id.get() is not None and old['owner_id'] != owner_id.get():
                raise Conflict('Dump identifier already belongs to another account')
            previous = old['storage_key'] if old else None
            self._atomic(self.files / (storage_key + '.txt'), content)
            self._atomic(self.files / (storage_key + '.json'), json.dumps({'frames': parsed['frames'], 'markers': parsed['markers']}, allow_nan=False))
            db.execute('''INSERT INTO editor_dumps(id,metadata,storage_key,owner_id) VALUES (?,?,?,?)
                ON CONFLICT(id) DO UPDATE SET metadata=excluded.metadata,storage_key=excluded.storage_key''',
                (identity, json.dumps(metadata, allow_nan=False), storage_key, owner_id.get() or ''))
        if previous and previous != storage_key:
            for suffix in ('.txt', '.json'):
                try:
                    (self.files / (previous + suffix)).unlink(missing_ok=True)
                except OSError:
                    logging.getLogger(__name__).warning('Old dump snapshot cleanup deferred')
        return self.dump(identity)

    def dump(self, identity, rows=False):
        condition, args = clause()
        with self.store.connection() as db:
            row = db.execute('SELECT metadata,storage_key FROM editor_dumps WHERE id=? AND deleting=0' + condition, (identity, *args)).fetchone()
            if row is None:
                raise KeyError('Dump not found')
            result = json.loads(row['metadata'])
            result['links'] = [dict(r) for r in db.execute('SELECT project_id,revision,channel FROM dump_links WHERE dump_id=?', (identity,))]
            if rows:
                # Same lock as deletion: never return a half-deleted pair.
                result.update(json.loads((self.files / (row['storage_key'] + '.json')).read_text(encoding='utf-8')))
            return result

    def dumps(self):
        condition, args = clause()
        with self.store.connection() as db:
            ids = [r['id'] for r in db.execute('SELECT id FROM editor_dumps WHERE deleting=0' + condition + ' ORDER BY rowid DESC', args)]
            return [{k: v for k, v in self.dump(identity).items() if k not in ('stats', 'warnings')} for identity in ids]

    def link(self, identity, project_id, revision, channel):
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            dump = self.dump(identity)
            self.project(project_id, revision, db)
            if channel not in dump['channels']:
                raise ValueError('Channel not found in dump')
            db.execute('INSERT OR REPLACE INTO dump_links VALUES (?,?,?,?)', (identity, project_id, revision, channel))
        return {'project_id': project_id, 'revision': revision, 'channel': channel}

    def delete_dump(self, identity):
        condition, args = clause()
        with self.store._lock:
            with self.store.connection() as db:
                db.execute('BEGIN IMMEDIATE')
                if not db.execute('SELECT 1 FROM editor_dumps WHERE id=?' + condition, (identity, *args)).fetchone():
                    raise KeyError('Dump not found')
                db.execute('UPDATE editor_dumps SET deleting=1 WHERE id=?', (identity,))
                db.execute('INSERT OR IGNORE INTO editor_dump_tombstones VALUES (?)', (identity,))
            self.finish_deletions()
            with self.store.connection() as db:
                if db.execute('SELECT 1 FROM editor_dumps WHERE id=?', (identity,)).fetchone():
                    raise DeletionPending('Dump deletion pending; unlock storage and retry')

    @account_scope(None)
    def finish_deletions(self):
        failed = set()
        with self.store.connection() as db:
            pending = db.execute('SELECT id,metadata,owner_id FROM editor_dumps WHERE deleting=1').fetchall()
        for row in pending:
            origin = json.loads(row['metadata']).get('origin')
            if origin:
                with account_scope(row['owner_id']):
                    for capture in self.capture_group(origin['device_id'], origin['upload_id'], include_pending=True):
                        try:
                            self.store.delete('capture', capture['device_id'], capture['id'])
                        except DeletionPending:
                            failed.add(row['id'])
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            for row in db.execute('SELECT id,storage_key FROM editor_dumps WHERE deleting=1').fetchall():
                if row['id'] in failed:
                    continue
                try:
                    for extension in ('.txt', '.json'):
                        (self.files / (row['storage_key'] + extension)).unlink(missing_ok=True)
                except OSError:
                    logging.getLogger(__name__).warning('Dump deletion deferred')
                    continue
                db.execute('DELETE FROM dump_links WHERE dump_id=?', (row['id'],))
                db.execute('DELETE FROM editor_dumps WHERE id=?', (row['id'],))

    def source(self, identity):
        condition, args = clause()
        with self.store.connection() as db:
            row = db.execute('SELECT storage_key FROM editor_dumps WHERE id=? AND deleting=0' + condition, (identity, *args)).fetchone()
            if row is None:
                raise KeyError('Dump not found')
            return (self.files / (row['storage_key'] + '.txt')).read_text(encoding='utf-8')

    def delete_capture_upload(self, payload):
        identity = self.capture_identity(payload)
        with self.store._lock:
            with self.store.connection() as db:
                db.execute('BEGIN IMMEDIATE')
                if self.store.record('capture', payload['device_id'], payload['id'], db) is None:
                    raise KeyError('Capture not found')
                db.execute('INSERT OR IGNORE INTO editor_dump_tombstones VALUES (?)', (identity,))
                indexed = db.execute('SELECT 1 FROM editor_dumps WHERE id=?', (identity,)).fetchone()
            if indexed:
                self.delete_dump(identity)
                return
            # A crash can leave captures committed before their derived index.
            # Deletion still covers the logical upload and prevents its replay.
            pending = False
            for capture in self.capture_group(payload['device_id'], payload.get('upload_id') or payload['id'], include_pending=True):
                try:
                    self.store.delete('capture', capture['device_id'], capture['id'])
                except DeletionPending:
                    pending = True
            if pending:
                raise DeletionPending('Capture deletion pending; unlock storage and retry')

    @staticmethod
    def capture_identity(payload):
        return uuid.uuid5(uuid.NAMESPACE_URL, f"c4-upload:{payload['device_id']}:{payload.get('upload_id') or payload['id']}").hex

    def capture_group(self, device, upload_id, include_pending=False):
        condition, args = clause()
        with self.store.connection() as db:
            rows = db.execute('''SELECT body FROM records WHERE kind='capture' AND device=?
                AND COALESCE(json_extract(body,'$.upload_id'),local_id)=?''' +
                ('' if include_pending else ' AND file NOT IN (SELECT file FROM pending_deletions)') +
                condition + ' ORDER BY local_id', (device, upload_id, *args)).fetchall()
            return [json.loads(row['body']) for row in rows]

    def plan_capture(self, payload):
        if not payload.get('raw_entries'):
            return None
        if owner_id.get() is not None:
            with self.store.connection() as db:
                dump = db.execute('SELECT owner_id FROM editor_dumps WHERE id=?', (self.capture_identity(payload),)).fetchone()
                foreign = db.execute('''SELECT 1 FROM records WHERE kind='capture' AND device=?
                    AND COALESCE(json_extract(body,'$.upload_id'),local_id)=? AND owner_id<>? LIMIT 1''',
                    (payload['device_id'], payload.get('upload_id') or payload['id'], owner_id.get())).fetchone()
                if foreign or (dump and dump['owner_id'] != owner_id.get()):
                    raise Conflict('Capture group already belongs to another account')
        chunks = self.capture_group(payload['device_id'], payload.get('upload_id') or payload['id'])
        for chunk in chunks:
            if chunk['id'] == payload['id']:
                continue  # Store.put verifies the exact digest for retries.
            fields = ('session_id', 'source', 'chunk_count')
            if any(chunk.get(k) != payload.get(k) for k in fields) or chunk.get('chunk_index') == payload.get('chunk_index'):
                raise Conflict('Upload chunk metadata conflicts with the saved batch')
        chunks = [c for c in chunks if c['id'] != payload['id']] + [payload]
        chunks.sort(key=lambda c: c.get('chunk_index') or 0)
        stream = io.StringIO(newline='')
        writer = csv.writer(stream)
        writer.writerow(['session', 'horodatage_ms', 'bus', 'type', 'donnees'])
        for chunk in chunks:
            for entry in chunk['raw_entries']:
                writer.writerow([str(payload.get('session_id') or payload['id']), entry['time'], entry['bus'], entry['kind'], entry['body']])
        text = stream.getvalue()
        parsed = parse_dump(text, 'android_csv')
        count = payload.get('chunk_count') or 1
        origin = {'device_id': payload['device_id'], 'session_id': payload.get('session_id'),
                  'upload_id': payload.get('upload_id') or payload['id'], 'received_chunks': len(chunks),
                  'chunk_count': count, 'complete': len(chunks) == count}
        return text, parsed, origin

    def capture_owner(self, payload):
        current = owner_id.get()
        if current is None:
            return None
        with self.store.connection() as db:
            row = db.execute('''SELECT owner_id FROM migrated_capture_groups
                WHERE device=? AND upload_id=? AND producer_owner=?''',
                (payload['device_id'], payload.get('upload_id') or payload['id'], current)).fetchone()
            return row['owner_id'] if row else current

    def receive_capture(self, payload, plan=None):
        plan = plan or self.plan_capture(payload)
        if plan is None:
            return None
        text, parsed, origin = plan
        return self.import_dump(f"Android-{origin['device_id']}-{origin['upload_id']}.csv", text, parsed,
                                payload['source'], self.capture_identity(payload), origin)

    def recover_captures(self):
        with self.store.connection() as db:
            rows = db.execute('''SELECT * FROM records WHERE kind='capture' AND
                file NOT IN (SELECT file FROM pending_deletions) ORDER BY local_id''').fetchall()
            groups = {}
            for row in rows:
                payload = self.store._decode(row)
                groups[(row['owner_id'], self.capture_identity(payload))] = payload
        for (owner, identity), payload in groups.items():
            with self.store.connection() as db:
                if db.execute('SELECT 1 FROM editor_dump_tombstones WHERE id=?', (identity,)).fetchone():
                    continue
            try:
                with account_scope(owner):
                    self.receive_capture(payload)
            except ValueError:
                logging.getLogger(__name__).warning('Legacy capture could not be indexed as a dump')
            except Conflict:
                logging.getLogger(__name__).warning('Capture group ownership conflict; existing dump preserved')

    @staticmethod
    def logical_channel(channel):
        return 'LS.CONF' if channel.strip().lower() in ('confort', 'chargeur cd', 'ls.conf') else channel

    def decoder(self, channel):
        projects = self.projects()
        with self.store.connection() as db:
            explicit = db.execute('SELECT project_id FROM decoder_bindings WHERE channel=?', (channel,)).fetchone()
        matches = [p for p in projects if p['id'] == explicit['project_id']] if explicit else [p for p in projects if self.logical_channel(p['bus']) == self.logical_channel(channel)]
        if len(matches) != 1:
            raise ValueError('Choose a saved DBC for this channel before decoding')
        project = matches[0]
        return {'channel': channel, 'project_id': project['id'], 'revision': project['revision'],
                'title': project['title'], 'explicit': explicit is not None}

    def decoders(self):
        with self.store.connection() as db:
            channels = {row['channel'] for row in db.execute('SELECT channel FROM decoder_bindings')}
        channels.update(p['bus'] for p in self.projects())
        channels.update(c for d in self.dumps() for c in d['channels'])
        bindings = []
        for channel in sorted(channels):
            try:
                bindings.append(self.decoder(channel))
            except ValueError:
                pass
        return {'bindings': bindings}

    def set_decoder(self, channel, project_id):
        self.project(project_id)
        with self.store.connection() as db:
            db.execute('INSERT OR REPLACE INTO decoder_bindings VALUES (?,?)', (channel, project_id))
        return self.decoder(channel)
