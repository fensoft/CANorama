"""Server-selected account scope; None is reserved for internal maintenance."""
import json
import sqlite3
from contextlib import contextmanager
from contextvars import ContextVar

from .store import Conflict

owner_id = ContextVar('c4_account_owner', default=None)


@contextmanager
def account_scope(identity):
    marker = owner_id.set(identity)
    try:
        yield
    finally:
        owner_id.reset(marker)


def clause(alias=''):
    identity = owner_id.get()
    return ('', ()) if identity is None else (f' AND {alias}owner_id=?', (identity,))


class Ownership:
    def __init__(self, store):
        self.store = store
        with store.connection() as db:
            db.execute('''CREATE TABLE IF NOT EXISTS ownership_migrations (
                operation_id TEXT PRIMARY KEY, account_id TEXT NOT NULL, receipt TEXT NOT NULL)''')
            db.execute('''CREATE TABLE IF NOT EXISTS migrated_record_producers (
                kind TEXT NOT NULL, device TEXT NOT NULL, local_id INTEGER NOT NULL,
                producer_owner TEXT NOT NULL, PRIMARY KEY(kind,device,local_id,producer_owner))''')
            db.execute('''CREATE TABLE IF NOT EXISTS migrated_capture_groups (
                device TEXT NOT NULL, upload_id INTEGER NOT NULL, producer_owner TEXT NOT NULL,
                owner_id TEXT NOT NULL, PRIMARY KEY(device,upload_id,producer_owner))''')

    @staticmethod
    def totals(db):
        counts = {r['kind']: r['n'] for r in db.execute('SELECT kind,COUNT(*) n FROM records GROUP BY kind')}
        return {'trips': counts.get('trip', 0), 'captures': counts.get('capture', 0),
                'dumps': db.execute('SELECT COUNT(*) FROM editor_dumps').fetchone()[0]}

    def inventory(self):
        with self.store.connection() as db:
            db.execute('BEGIN')
            owners = {}
            for row in db.execute('SELECT owner_id,kind,COUNT(*) n FROM records GROUP BY owner_id,kind'):
                owners.setdefault(row['owner_id'], {'trips': 0, 'captures': 0, 'dumps': 0})[
                    'trips' if row['kind'] == 'trip' else 'captures'] = row['n']
            for row in db.execute('SELECT owner_id,COUNT(*) n FROM editor_dumps GROUP BY owner_id'):
                owners.setdefault(row['owner_id'], {'trips': 0, 'captures': 0, 'dumps': 0})['dumps'] = row['n']
            return {'totals': self.totals(db), 'owners': [{'account_id': k, **v} for k, v in owners.items()]}

    def migrate(self, account_id, operation_id, expected_totals):
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            previous = db.execute('SELECT * FROM ownership_migrations WHERE operation_id=?', (operation_id,)).fetchone()
            if previous:
                if previous['account_id'] != account_id:
                    raise Conflict('Migration identifier already used for another account')
                return json.loads(previous['receipt'])
            if not db.execute('SELECT 1 FROM paired_accounts WHERE id=?', (account_id,)).fetchone():
                raise KeyError('Target account not found')
            totals = self.totals(db)
            if totals != expected_totals:
                raise Conflict('Data changed; review the current inventory before migrating')
            backups = self.store.root / 'ownership_backups'
            backups.mkdir(exist_ok=True)
            backup = backups / (operation_id + '.sqlite3')
            # A separate reader sees the committed snapshot while this reserved
            # write transaction prevents other writers from changing it.
            with sqlite3.connect(self.store.root / 'c4.sqlite3') as source, sqlite3.connect(backup) as target:
                source.backup(target)
            # Preserve exact acknowledgements and continuations of moved batches,
            # recognizing both the old scope and registered producers of legacy data.
            for producer in ('r.owner_id', "COALESCE(a.id,r.owner_id)"):
                db.execute(f'''INSERT OR IGNORE INTO migrated_record_producers
                    SELECT r.kind,r.device,r.local_id,{producer} FROM records r
                    LEFT JOIN paired_accounts a ON a.device_id=r.device''')
                db.execute(f'''INSERT INTO migrated_capture_groups
                    SELECT DISTINCT r.device,COALESCE(json_extract(r.body,'$.upload_id'),r.local_id),
                    {producer},? FROM records r LEFT JOIN paired_accounts a ON a.device_id=r.device
                    WHERE r.kind='capture' AND json_array_length(json_extract(r.body,'$.raw_entries'))>0
                    ON CONFLICT(device,upload_id,producer_owner) DO UPDATE SET owner_id=excluded.owner_id''', (account_id,))
            db.execute('UPDATE migrated_capture_groups SET owner_id=?', (account_id,))
            db.execute('UPDATE records SET owner_id=?', (account_id,))
            db.execute('UPDATE editor_dumps SET owner_id=?', (account_id,))
            result = {'operation_id': operation_id, 'account_id': account_id, 'totals': totals,
                      'backup': backup.name}
            db.execute('INSERT INTO ownership_migrations VALUES (?,?,?)', (operation_id, account_id, json.dumps(result)))
            return result
