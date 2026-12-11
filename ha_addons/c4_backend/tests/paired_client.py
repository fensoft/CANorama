"""Real paired-device/browser principals for account-data API tests."""
import hashlib


def paired_session(client, device_id, admin_token='test'):
    admin = {'Authorization': 'Bearer ' + admin_token}
    device = {'Authorization': 'Bearer ' + hashlib.sha256(('api-fixture-' + device_id).encode()).hexdigest()}
    listing = client.get('/api/v1/access', headers=admin)
    assert listing.status_code == 200, listing.text
    existing = next((row for row in listing.json()['accounts'] if row['device_id'] == device_id), None)
    if existing is None:
        requested = client.post('/api/v1/pairing/requests', headers=device,
                                json={'device_id': device_id, 'device_name': device_id})
        assert requested.status_code == 201, requested.text
        accepted = client.post('/api/v1/access/requests/' + requested.json()['id'] + '/accept', headers=admin)
        assert accepted.status_code == 200, accepted.text
        existing = accepted.json()
    login = client.post('/api/v1/access/login', headers=admin, json={'account_id': existing['id']})
    assert login.status_code == 200, login.text
    client.account_id = existing['id']
    client.device_headers = device
    client.browser_headers = {'Authorization': 'Bearer ' + login.json()['token']}
    return client.account_id, device, client.browser_headers
