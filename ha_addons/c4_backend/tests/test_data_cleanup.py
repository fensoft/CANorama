import json

from app.store import Store
from app.editor_store import EditorStore
from app.ownership import account_scope
from app.data_cleanup import purge_unowned_data


def test_purge_removes_only_unowned_data_and_preserves_paired_files(tmp_path):
    store = Store(tmp_path)
    editor = EditorStore(store)
    with store.connection() as db:
        db.execute('CREATE TABLE paired_accounts (id TEXT PRIMARY KEY, device_id TEXT)')
        db.execute('INSERT INTO paired_accounts VALUES (?,?)', ('a' * 32, 'paired'))
    payload = {'device_id':'old','id':1,'ended':1,'frames':[]}
    with account_scope(''):
        store.put('capture', payload)
        old = editor.import_dump('old', '', {'format':'candump','frames':[], 'markers':[], 'channels':[], 'stats':[], 'warnings':[]}, 'unverified')
    with account_scope('a' * 32):
        store.put('capture', {**payload,'device_id':'paired'})
        kept = editor.import_dump('kept', '', {'format':'candump','frames':[], 'markers':[], 'channels':[], 'stats':[], 'warnings':[]}, 'unverified')
    files = {p.name:p.read_bytes() for p in (tmp_path/'captures').iterdir()}
    import sqlite3
    snapshots = tmp_path/'ownership_backups'
    snapshots.mkdir()
    with store.connection() as db, sqlite3.connect(snapshots/'before.sqlite3') as copy:
        db.backup(copy)
    purge_unowned_data(store)
    EditorStore(store)
    with store.connection() as db:
        assert db.execute('SELECT COUNT(*) FROM records').fetchone()[0] == 1
        assert db.execute('SELECT COUNT(*) FROM editor_dumps').fetchone()[0] == 1
        assert db.execute('SELECT id FROM editor_dumps').fetchone()[0] == kept['id']
    remaining = list((tmp_path/'captures').iterdir())
    assert len(remaining) == 1 and remaining[0].read_bytes() == files[remaining[0].name]
    assert not (editor.files/(old['id']+'.json')).exists()
    assert (editor.files/(kept['id']+'.json')).exists()
    with sqlite3.connect(snapshots/'before.sqlite3') as db:
        assert db.execute('SELECT COUNT(*) FROM records').fetchone()[0] == 1
        assert db.execute('SELECT COUNT(*) FROM editor_dumps').fetchone()[0] == 1
    purge_unowned_data(store)


def test_purge_removes_unowned_grants_but_keeps_pending_oauth_and_paired_grants(tmp_path):
    store = Store(tmp_path)
    with store.connection() as db:
        db.executescript('''CREATE TABLE paired_accounts (id TEXT PRIMARY KEY, device_id TEXT);
            CREATE TABLE mcp_credentials (id TEXT, owner_id TEXT);
            CREATE TABLE mcp_oauth_pending (id TEXT, status TEXT, owner_id TEXT);
            CREATE TABLE mcp_oauth_codes (digest TEXT, body TEXT);
            CREATE TABLE mcp_settings (id INTEGER, body TEXT);''')
        db.execute('INSERT INTO paired_accounts VALUES (?,?)', ('a'*32,'paired'))
        db.executemany('INSERT INTO mcp_credentials VALUES (?,?)', [('old',''),('other','legacy'),('keep','a'*32)])
        db.executemany('INSERT INTO mcp_oauth_pending VALUES (?,?,?)', [('waiting','pending',None),('bad','approved',''),('keep','approved','a'*32)])
        db.execute('INSERT INTO mcp_oauth_codes VALUES (?,?)', ('old',json.dumps({'owner_id':''})))
        db.execute('INSERT INTO mcp_settings VALUES (1,?)', (json.dumps({'enabled':True,'account_id':'legacy','public_url':'https://example.test'}),))
    purge_unowned_data(store)
    with store.connection() as db:
        assert [r['id'] for r in db.execute('SELECT id FROM mcp_credentials')] == ['keep']
        assert {r['id'] for r in db.execute('SELECT id FROM mcp_oauth_pending')} == {'waiting','keep'}
        assert db.execute('SELECT COUNT(*) FROM mcp_oauth_codes').fetchone()[0] == 0
        assert json.loads(db.execute('SELECT body FROM mcp_settings').fetchone()[0])['enabled'] is False
