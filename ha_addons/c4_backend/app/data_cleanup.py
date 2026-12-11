"""One-way removal of retired unowned data; never reassign user data."""
import json
import logging
import re
import sqlite3
import uuid

from .ownership import account_scope


def _tables(db):
    return {r[0] for r in db.execute("SELECT name FROM sqlite_master WHERE type='table'")}


def _purge_metadata(db, *, snapshot=False):
    tables = _tables(db)
    counts = {}
    unowned = "(owner_id IS NULL OR owner_id IN ('','legacy'))"
    for table in ('mcp_proposals', 'favorite_addresses', 'favorite_address_operations', 'favorite_address_revisions'):
        if table in tables:
            counts[table] = db.execute(f'DELETE FROM {table} WHERE {unowned}').rowcount
    if 'mcp_credentials' in tables:
        counts['mcp_credentials'] = db.execute('DELETE FROM mcp_credentials WHERE owner_id NOT IN (SELECT id FROM paired_accounts) OR owner_id IS NULL').rowcount
    if 'mcp_oauth_pending' in tables:
        db.execute("DELETE FROM mcp_oauth_pending WHERE owner_id IN ('','legacy') OR (status!='pending' AND (owner_id IS NULL OR owner_id NOT IN (SELECT id FROM paired_accounts)))")
    if 'mcp_oauth_codes' in tables:
        db.execute("DELETE FROM mcp_oauth_codes WHERE COALESCE(json_extract(body,'$.owner_id'),'') NOT IN (SELECT id FROM paired_accounts)")
    if 'mcp_settings' in tables:
        row = db.execute('SELECT body FROM mcp_settings WHERE id=1').fetchone()
        if row:
            settings = json.loads(row[0])
            identity = settings.get('account_id')
            if identity and not db.execute('SELECT 1 FROM paired_accounts WHERE id=?', (identity,)).fetchone():
                settings.update(enabled=False, account_id='', bootstrap_disabled=True)
                db.execute('UPDATE mcp_settings SET body=? WHERE id=1', (json.dumps(settings),))
    if 'dashboard_backups' in tables:
        counts['dashboard_backups'] = db.execute('DELETE FROM dashboard_backups WHERE device_id NOT IN (SELECT device_id FROM paired_accounts)').rowcount
    if 'migrated_record_producers' in tables:
        db.execute("DELETE FROM migrated_record_producers WHERE producer_owner IN ('','legacy')")
    if 'migrated_capture_groups' in tables:
        db.execute("DELETE FROM migrated_capture_groups WHERE producer_owner IN ('','legacy') OR owner_id IN ('','legacy')")
    if 'ownership_migrations' in tables:
        db.execute('DROP TABLE ownership_migrations')
    if snapshot:
        if 'editor_dumps' in tables:
            columns = {r[1] for r in db.execute('PRAGMA table_info(editor_dumps)')}
            condition = unowned if 'owner_id' in columns else '1=1'
            if 'dump_links' in tables:
                db.execute(f'DELETE FROM dump_links WHERE dump_id IN (SELECT id FROM editor_dumps WHERE {condition})')
            counts['dumps'] = db.execute(f'DELETE FROM editor_dumps WHERE {condition}').rowcount
        counts['records'] = db.execute(f'DELETE FROM records WHERE {unowned}').rowcount
    if 'annotations' in tables:
        db.execute("DELETE FROM annotations WHERE NOT EXISTS (SELECT 1 FROM records r WHERE r.kind='capture' AND r.device=annotations.device AND r.local_id=annotations.capture_id)")
    if 'devices' in tables:
        db.execute('DELETE FROM devices WHERE id NOT IN (SELECT device FROM records) AND id NOT IN (SELECT device_id FROM paired_accounts)')
    return counts


def purge_unowned_data(store):
    # Existing deletion journals retain filenames on I/O errors; startup retries
    # before serving requests. Assigned records are never selected or reassigned.
    with store.connection() as db:
        db.execute('PRAGMA secure_delete=ON')
        rows = db.execute("SELECT kind,device,local_id,file,body FROM records WHERE owner_id IS NULL OR owner_id IN ('','legacy')").fetchall()
        for row in rows:
            if row['file'] and not re.fullmatch(r'[0-9a-f]{32}\.json', row['file']):
                raise ValueError('Unsafe capture cleanup path')
        db.execute('CREATE TABLE IF NOT EXISTS editor_dump_tombstones (id TEXT PRIMARY KEY)')
        for row in rows:
            if row['kind'] == 'capture':
                payload = json.loads(row['body'])
                identity = uuid.uuid5(uuid.NAMESPACE_URL, f"c4-upload:{row['device']}:{payload.get('upload_id') or row['local_id']}").hex
                db.execute('INSERT OR IGNORE INTO editor_dump_tombstones VALUES (?)', (identity,))
    with account_scope(None):
        for row in rows:
            store.delete(row['kind'], row['device'], row['local_id'])
    with store.connection() as db:
        db.execute('PRAGMA secure_delete=ON')
        db.execute('BEGIN IMMEDIATE')
        counts = _purge_metadata(db)
        if 'editor_dumps' in _tables(db):
            columns = {r[1] for r in db.execute('PRAGMA table_info(editor_dumps)')}
            condition = "owner_id IS NULL OR owner_id IN ('','legacy')" if 'owner_id' in columns else '1=1'
            db.execute(f'INSERT OR IGNORE INTO editor_dump_tombstones SELECT id FROM editor_dumps WHERE {condition}')
            counts['dumps'] = db.execute(f'UPDATE editor_dumps SET deleting=1 WHERE {condition}').rowcount
    # Old administrative migration snapshots are SQLite files, not user archive
    # exports. Sanitize their unowned rows too without deleting paired snapshots.
    folder = store.root / 'ownership_backups'
    snapshots = 0
    snapshot_removed = 0
    if folder.is_dir() and not folder.is_symlink():
        for path in folder.glob('*.sqlite3'):
            if path.is_symlink() or not path.resolve().is_relative_to(store.root.resolve()):
                raise ValueError('Unsafe maintenance snapshot path')
            with sqlite3.connect(path) as db:
                db.execute('PRAGMA secure_delete=ON')
                db.execute('BEGIN IMMEDIATE')
                result = _purge_metadata(db, snapshot=True)
                snapshot_removed += sum(result.values())
                snapshots += 1
    logging.getLogger(__name__).info('Unowned data cleanup: records=%s metadata=%s snapshots=%s snapshot_rows=%s', len(rows), counts, snapshots, snapshot_removed)
