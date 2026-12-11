import sqlite3
import uuid
from concurrent.futures import ThreadPoolExecutor

import pytest
from fastapi.testclient import TestClient

from app.main import create_app
from test_favorite_addresses import PATH, ROW
from test_ownership import ADMIN, account

SYNC = PATH + '/sync'


def operation(action='add', identity=None, **changes):
    return {'device_id':'phone-a', 'operation_id':str(uuid.uuid4()),
            'id':identity or str(uuid.uuid4()), 'action':action,
            'value':None if action == 'remove' else dict(ROW), **changes}


def test_sync_retry_after_lost_ack_returns_current_snapshot_and_persists(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as c:
        account_id, phone, browser = account(c, 'phone-a')
        add = operation()
        first = c.post(SYNC, headers=phone, json=add)
        assert first.status_code == 200
        assert first.json()['operation_id'] == add['operation_id']
        assert first.json()['snapshot']['revision'] == 1
        assert first.json()['snapshot']['device_id'] == 'phone-a'
        identity = add['id']
        assert first.json()['snapshot']['items'][0]['id'] == identity
        changed = {**ROW, 'address':'Place de Lyon'}
        assert c.put(PATH+'/'+identity, headers=browser, json=changed).status_code == 200
        retry = c.post(SYNC, headers=phone, json=add)
        assert retry.status_code == 200
        assert retry.json()['snapshot']['revision'] == 2
        assert retry.json()['snapshot']['items'][0]['address'] == changed['address']
        assert c.post(SYNC, headers=phone, json={**add, 'value':changed}).status_code == 409
        assert c.get(PATH, headers=browser).json()['revision'] == 2
    with TestClient(create_app(tmp_path, 'test')) as c:
        retry = c.post(SYNC, headers=phone, json=add)
        assert retry.status_code == 200
        assert retry.json()['snapshot']['revision'] == 2
        assert retry.json()['snapshot']['items'][0]['address'] == changed['address']


def test_fifo_add_edit_remove_and_no_resurrection(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as c:
        _, phone, browser = account(c, 'phone-a')
        add = operation()
        assert c.post(SYNC, headers=phone, json=add).status_code == 200
        edit = operation('edit', add['id'], value={**ROW, 'name':'Garage Paris'})
        assert c.post(SYNC, headers=phone, json=edit).json()['snapshot']['revision'] == 2
        remove = operation('remove', add['id'])
        removed = c.post(SYNC, headers=phone, json=remove)
        assert removed.json()['snapshot'] == {'device_id':'phone-a', 'revision':3, 'items':[]}
        # A lost acknowledgement must not replay the old add over a later delete.
        assert c.post(SYNC, headers=phone, json=add).json()['snapshot']['items'] == []
        missing_edit = operation('edit', add['id'])
        assert c.post(SYNC, headers=phone, json=missing_edit).status_code == 409
        assert c.post(SYNC, headers=phone, json=operation('remove', add['id'])).status_code == 200
        assert c.get(PATH, headers=browser).json()['revision'] == 3


def test_sync_owner_device_isolation_and_no_other_permissions(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as c:
        _, phone, browser = account(c, 'phone-a')
        _, other_phone, other_browser = account(c, 'phone-b')
        add = operation()
        assert c.post(SYNC, headers=phone, json=add).status_code == 200
        assert c.post(SYNC, headers=other_phone, json=add).status_code == 403
        assert c.post(SYNC, headers=other_browser, json=add).status_code == 403
        other_add = {**add, 'device_id':'phone-b'}
        assert c.post(SYNC, headers=other_phone, json=other_add).status_code == 200
        assert len(c.get(PATH, headers=other_browser).json()['items']) == 1
        assert len(c.get(PATH, headers=browser).json()['items']) == 1
        assert c.get(PATH, headers=ADMIN).status_code == 401
        assert c.post(PATH, headers=phone, json=ROW).status_code == 401
        assert c.put(PATH+'/'+add['id'], headers=phone, json=ROW).status_code == 401
        assert c.delete(PATH+'/'+add['id'], headers=phone).status_code == 401
        assert c.get('/api/v1/trips', headers=phone).status_code == 401
        assert c.post(SYNC, json=add).status_code == 401


@pytest.mark.parametrize('bad', [{'operation_id':'BAD'}, {'id':'BAD'}, {'action':'replace'}, {'action':'remove'}, {'value':None}, {'value':{**ROW,'enabled':1}}, {'value':{**ROW,'address':'geo:1,2'}}, {'extra':'bad'}])
def test_sync_invalid_envelope_and_no_receipt(tmp_path, bad):
    with TestClient(create_app(tmp_path, 'test')) as c:
        _, phone, _ = account(c, 'phone-a')
        sent = {**operation(), **bad}
        assert c.post(SYNC, headers=phone, json=sent).status_code == 422
        with sqlite3.connect(tmp_path/'c4.sqlite3') as db:
            assert db.execute('SELECT COUNT(*) FROM favorite_address_operations').fetchone()[0] == 0


def test_sync_conflicts_do_not_commit_receipt_or_revision(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as c:
        _, phone, browser = account(c, 'phone-a')
        add = operation()
        assert c.post(SYNC, headers=phone, json=add).status_code == 200
        assert c.post(SYNC, headers=phone, json=operation(identity=add['id'], value={**ROW,'name':'Other'})).status_code == 409
        duplicate = operation(value={**ROW, 'name':' eCOLE '})
        assert c.post(SYNC, headers=phone, json=duplicate).status_code == 409
        assert c.delete(PATH+'/'+add['id'], headers=browser).status_code == 204
        assert c.post(SYNC, headers=phone, json=duplicate).status_code == 200
        assert c.post(SYNC+'?extra=x', headers=phone, json=operation()).status_code == 422
        assert c.post(SYNC, headers=phone, content=b'x'*8193).status_code == 413


def test_sync_receipt_failure_rolls_back_mutation_and_revision(tmp_path):
    with TestClient(create_app(tmp_path, 'test'), raise_server_exceptions=False) as c:
        _, phone, browser = account(c, 'phone-a')
        sent = operation()
        with sqlite3.connect(tmp_path/'c4.sqlite3') as db:
            db.execute("""CREATE TRIGGER reject_test_receipt BEFORE INSERT ON favorite_address_operations
                          BEGIN SELECT RAISE(ABORT, 'receipt unavailable'); END""")
        assert c.post(SYNC, headers=phone, json=sent).status_code == 500
        assert c.get(PATH, headers=browser).json() == {'device_id':None, 'revision':0, 'items':[]}
        with sqlite3.connect(tmp_path/'c4.sqlite3') as db:
            assert db.execute('SELECT COUNT(*) FROM favorite_address_operations').fetchone()[0] == 0
            db.execute('DROP TRIGGER reject_test_receipt')
        assert c.post(SYNC, headers=phone, json=sent).json()['snapshot']['revision'] == 1


def test_concurrent_lost_ack_retries_across_store_instances_apply_once(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as first:
        _, phone, _ = account(first, 'phone-a')
        sent = operation()
        with TestClient(create_app(tmp_path, 'test')) as second:
            with ThreadPoolExecutor(max_workers=2) as pool:
                jobs = [pool.submit(c.post, SYNC, headers=phone, json=sent) for c in (first, second)]
                replies = [job.result() for job in jobs]
        assert all(r.status_code == 200 and r.json()['snapshot']['revision'] == 1 for r in replies)
        with sqlite3.connect(tmp_path/'c4.sqlite3') as db:
            assert db.execute('SELECT COUNT(*) FROM favorite_address_operations').fetchone()[0] == 1
            assert db.execute('SELECT COUNT(*) FROM favorite_addresses').fetchone()[0] == 1


def test_receipts_preserve_original_payload_and_are_device_scoped(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as c:
        _, phone, _ = account(c, 'phone-a')
        sent = operation(value={**ROW, 'name':'  Garage  Paris '})
        assert c.post(SYNC, headers=phone, json=sent).status_code == 200
        assert c.post(SYNC, headers=phone, json={**sent,'value':{**ROW,'name':'Garage Paris'}}).status_code == 409
        remove = operation('remove')
        assert c.post(SYNC, headers=phone, json=remove).status_code == 200
        _, other_phone, _ = account(c, 'phone-b')
        assert c.post(SYNC, headers=other_phone, json={**remove, 'device_id':'phone-b','id':str(uuid.uuid4())}).status_code == 200
        assert c.post(SYNC, headers=phone, json={**remove, 'id':str(uuid.uuid4())}).status_code == 409


def test_sync_account_limit_uses_same_browser_transaction_rules(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as c:
        _, phone, browser = account(c, 'phone-a')
        for i in range(200):
            assert c.post(PATH, headers=browser, json={**ROW,'name':str(i)}).status_code == 201
        sent = operation()
        assert c.post(SYNC, headers=phone, json=sent).status_code == 409
        first_id = c.get(PATH, headers=browser).json()['items'][0]['id']
        assert c.delete(PATH+'/'+first_id, headers=browser).status_code == 204
        assert c.post(SYNC, headers=phone, json=sent).json()['snapshot']['revision'] == 202
