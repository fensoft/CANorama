import uuid
import pytest
from fastapi.testclient import TestClient
from app.main import create_app
from test_ownership import account, ADMIN

PATH = '/api/v1/favorite-addresses'
ROW = {'name': 'École', 'address': '10 rue des Fleurs, Paris', 'enabled': True}


def test_favorites_crud_isolation_revision_and_persistence(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as c:
        account_id, phone, browser = account(c, 'phone-a')
        _, other_phone, other = account(c, 'phone-b')
        assert c.get(PATH, headers=browser).json() == {'device_id': None, 'revision': 0, 'items': []}
        made = c.post(PATH, headers=browser, json=ROW)
        assert made.status_code == 201
        row = made.json()
        assert str(uuid.UUID(row['id'])) == row['id']
        assert row['updated_at'].endswith('+00:00')
        assert c.get(PATH+'?device_id=phone-a', headers=phone).json() == {'device_id': 'phone-a', 'revision': 1, 'items': [row]}
        assert c.get(PATH, headers=other).json()['items'] == []
        assert c.get(PATH, headers=ADMIN).status_code == 401
        assert c.get(PATH+'?device_id=phone-b', headers=browser).status_code == 403
        assert c.get(PATH+'?device_id=phone-a', headers=browser).status_code == 200
        assert c.put(PATH+'/'+row['id'], headers=other, json=ROW).status_code == 404
        assert c.delete(PATH+'/'+row['id'], headers=other).status_code == 404
        for method in ('post', 'put', 'delete'):
            route = PATH if method == 'post' else PATH+'/'+row['id']
            args = {'headers': phone}
            if method != 'delete': args['json'] = ROW
            assert getattr(c, method)(route, **args).status_code == 401
        for query in ('', '?device_id=phone-b', '?device_id=phone-a&device_id=phone-a', '?device_id=phone-a&x=1'):
            assert c.get(PATH+query, headers=phone).status_code in (400, 403, 422)
        assert c.get('/api/v1/trips', headers=phone).status_code == 401
        assert c.get(PATH+'?device_id=phone-a', headers=other_phone).status_code == 403
        changed = c.put(PATH+'/'+row['id'], headers=browser, json={**ROW, 'enabled': False})
        assert changed.status_code == 200 and changed.json()['enabled'] is False
        assert c.get(PATH, headers=browser).json()['revision'] == 2
    with TestClient(create_app(tmp_path, 'test')) as c:
        login = c.post('/api/v1/access/login', headers=ADMIN, json={'account_id': account_id})
        browser = {'Authorization': 'Bearer ' + login.json()['token']}
        assert c.get(PATH, headers=browser).json()['revision'] == 2
        assert c.delete(PATH+'/'+row['id'], headers=browser).status_code == 204
        assert c.get(PATH, headers=browser).json() == {'device_id': None, 'revision': 3, 'items': []}


@pytest.mark.parametrize('bad', [{'name': ''}, {'name':'x'*81}, {'address':''}, {'address':'x'*501}, {'address':'https://example.org'}, {'address':'geo:1,2'}, {'address':'javascript:alert(1)'}, {'address':'//example.org'}, {'name':'A\nB'}, {'address':'Rue\x00Paris'}, {'enabled':1}, {'id':'forged'}])
def test_invalid_favorites(tmp_path, bad):
    with TestClient(create_app(tmp_path, 'test')) as c:
        _, _, browser = account(c, 'phone-a')
        assert c.post(PATH, headers=browser, json={**ROW, **bad}).status_code == 422
        assert c.get(PATH, headers=browser).json()['revision'] == 0


@pytest.mark.parametrize('name', ['---', '🙂', '\u0301'])
def test_name_must_not_normalize_to_empty(tmp_path, name):
    with TestClient(create_app(tmp_path, 'test')) as c:
        _, _, browser = account(c, 'phone-a')
        assert c.post(PATH, headers=browser, json={**ROW, 'name':name}).status_code == 422


@pytest.mark.parametrize('name', ['Garage-Paris', 'garage / paris', 'GARAGE...PARIS'])
def test_punctuation_duplicate_names_match_android(tmp_path, name):
    with TestClient(create_app(tmp_path, 'test')) as c:
        _, _, browser = account(c, 'phone-a')
        assert c.post(PATH, headers=browser, json={**ROW, 'name':'Garage Paris'}).status_code == 201
        assert c.post(PATH, headers=browser, json={**ROW, 'name':name}).status_code == 409
        assert c.get(PATH, headers=browser).json()['revision'] == 1


@pytest.mark.parametrize('field', ['name', 'address'])
def test_unicode_format_controls_are_rejected(tmp_path, field):
    with TestClient(create_app(tmp_path, 'test')) as c:
        _, _, browser = account(c, 'phone-a')
        assert c.post(PATH, headers=browser, json={**ROW, field:'Paris\u200bNord'}).status_code == 422


def test_duplicate_normalization_and_owner_limit(tmp_path):
    with TestClient(create_app(tmp_path, 'test')) as c:
        _, _, browser = account(c, 'phone-a')
        assert c.post(PATH, headers=browser, json=ROW).status_code == 201
        assert c.post(PATH, headers=browser, json={**ROW, 'name':'  eCOLE  '}).status_code == 409
        second = c.post(PATH, headers=browser, json={**ROW, 'name':'Second', 'address':'  Place   de Paris  '}).json()
        assert second['address'] == 'Place de Paris'
        assert c.put(PATH+'/'+second['id'], headers=browser, json=ROW).status_code == 409
        assert c.get(PATH, headers=browser).json()['revision'] == 2
        assert c.put(PATH+'/bad', headers=browser, json=ROW).status_code == 404
        for i in range(198):
            assert c.post(PATH, headers=browser, json={**ROW, 'name':str(i)}).status_code == 201
        assert c.post(PATH, headers=browser, json={**ROW, 'name':'overflow'}).status_code == 409
        assert c.get(PATH, headers=browser).json()['revision'] == 200
