"""Bounded HTTP relay; intentionally independent of Home Assistant imports."""
import asyncio
import json
import ipaddress
import re
import hashlib
import time
import uuid
import unicodedata
from datetime import datetime, timezone
from collections import OrderedDict

import aiohttp
from aiohttp import web

MAX_BODY = 2 * 1024 * 1024
MAX_RESPONSE = 64 * 1024
MAX_BACKUP_DOCUMENT = 32 * 1024 * 1024
MAX_BACKUP_BODY = 64 * 1024 * 1024 + 64 * 1024
MAX_BACKUP_LIST = 256 * 1024
MAX_FAVORITE_RESPONSE = 1024 * 1024
MAX_FAVORITE_OPERATION = 8192


def _favorite_name(value):
    value = unicodedata.normalize('NFD', value.lower().replace('\u0153', 'oe'))
    value = ''.join(c for c in value if not unicodedata.category(c).startswith('M'))
    return ' '.join(''.join(c if unicodedata.category(c)[0] in ('L', 'N') else ' ' for c in value).split())


def _favorite_text(value, maximum):
    return (isinstance(value, str) and 1 <= len(value) <= maximum and bool(value.strip())
            and not any(unicodedata.category(c).startswith('C') for c in value))


def _favorite_value(value):
    return (isinstance(value, dict) and {'name', 'address'} <= set(value) <= {'name', 'address', 'enabled'}
            and _favorite_text(value.get('name'), 80) and bool(_favorite_name(value['name']))
            and _favorite_text(value.get('address'), 500)
            and not re.search(r'[A-Za-z][A-Za-z0-9+.-]*:|//|www\.|(?:[A-Za-z0-9-]+\.)+[A-Za-z]{2,63}/', value['address'], re.I)
            and type(value.get('enabled', True)) is bool)


def _favorite_operation(value):
    return (isinstance(value, dict) and set(value) == {'device_id', 'operation_id', 'id', 'action', 'value'}
            and _backup_device(value['device_id']) and _backup_uuid(value['operation_id'])
            and _backup_uuid(value['id']) and isinstance(value['action'], str)
            and ((value['action'] == 'remove' and value['value'] is None)
                 or (value['action'] in ('add', 'edit') and _favorite_value(value['value']))))


def _favorite_list(value, device):
    if (not isinstance(value, dict) or set(value) != {'device_id', 'revision', 'items'}
            or value.get('device_id') != device or type(value.get('revision')) is not int
            or not 0 <= value['revision'] <= 9223372036854775807
            or not isinstance(value.get('items'), list) or len(value['items']) > 200):
        return False
    identities, names = set(), set()
    for row in value['items']:
        if (not isinstance(row, dict) or set(row) != {'id', 'name', 'address', 'enabled', 'updated_at'}
                or not _backup_uuid(row.get('id')) or row['id'] in identities
                or not _favorite_text(row.get('name'), 80) or not _favorite_text(row.get('address'), 500)
                or re.search(r'[A-Za-z][A-Za-z0-9+.-]*:|//|www\.|(?:[A-Za-z0-9-]+\.)+[A-Za-z]{2,63}/', row['address'], re.I)
                or type(row.get('enabled')) is not bool):
            return False
        name = _favorite_name(row['name'])
        if not name or name in names:
            return False
        updated = row.get('updated_at')
        try:
            if (not isinstance(updated, str) or len(updated) > 40
                    or not re.fullmatch(r'\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,6})?(?:Z|\+00:00)', updated)
                    or datetime.fromisoformat(updated).utcoffset() != timezone.utc.utcoffset(None)):
                return False
        except ValueError:
            return False
        identities.add(row['id'])
        names.add(name)
    return True


class FavoriteAddressesBridge:
    """Dedicated C4 GET/sync relay with bounded time, bytes and strict ACKs."""

    def __init__(self, session, backend_url):
        self.session = session
        self.url = backend_url.rstrip('/') + '/api/v1/favorite-addresses'
        self.slots = asyncio.Semaphore(8)
        self.receive_timeout = 10

    @staticmethod
    def error(detail, status):
        return web.json_response({'detail': detail}, status=status, headers={'Cache-Control': 'no-store'})

    async def handle(self, request):
        return await self._handle(request, sync=False)

    async def handle_sync(self, request):
        return await self._handle(request, sync=True)

    async def _handle(self, request, sync):
        auth = request.headers.getall('Authorization', [])
        if len(auth) != 1 or len(auth[0]) > 4096 or not re.fullmatch(r'Bearer [!-~]+', auth[0]):
            return self.error('Bearer token required', 401)
        if request.method != ('POST' if sync else 'GET'):
            return self.error('Method not allowed', 405)
        if sync:
            if request.query:
                return self.error('Unexpected query', 400)
            if request.content_type != 'application/json':
                return self.error('JSON content type required', 415)
        else:
            devices = request.query.getall('device_id', [])
            if len(devices) != 1 or not _backup_device(devices[0]) or set(request.query) != {'device_id'}:
                return self.error('Invalid device_id query', 400)
        if self.slots.locked():
            return self.error('Relay busy; retry later', 503)
        async with self.slots:
            body = bytearray()
            try:
                async with asyncio.timeout(self.receive_timeout):
                    async for chunk in request.content.iter_chunked(8192):
                        if chunk and not sync:
                            return self.error('GET body not allowed', 400)
                        body.extend(chunk)
                        if len(body) > MAX_FAVORITE_OPERATION:
                            return self.error('Favorite operation too large', 413)
            except TimeoutError:
                return self.error('Request timeout; retry later', 408)
            if sync:
                try:
                    sent = json.loads(body)
                    if not _favorite_operation(sent):
                        raise ValueError()
                except (ValueError, UnicodeError, RecursionError):
                    return self.error('Invalid favorite operation', 422)
                device = sent['device_id']
            else:
                device = devices[0]
            try:
                headers = {'Authorization': auth[0]}
                if sync:
                    headers['Content-Type'] = 'application/json'
                async with self.session.request('POST' if sync else 'GET', self.url + ('/sync' if sync else ''),
                        params=None if sync else {'device_id': device}, data=bytes(body) if sync else None,
                        headers=headers, allow_redirects=False,
                        timeout=aiohttp.ClientTimeout(total=6, connect=2)) as upstream:
                    if 300 <= upstream.status < 400:
                        return self.error('Unexpected backend redirect', 502)
                    reply = bytearray()
                    async for chunk in upstream.content.iter_chunked(16384):
                        reply.extend(chunk)
                        if len(reply) > MAX_FAVORITE_RESPONSE:
                            return self.error('Backend reply too large', 502)
                    if 200 <= upstream.status < 300:
                        try:
                            if upstream.status != 200 or upstream.content_type != 'application/json':
                                raise ValueError()
                            value = json.loads(reply)
                            if sync:
                                valid = (isinstance(value, dict) and set(value) == {'operation_id', 'snapshot'}
                                         and value['operation_id'] == sent['operation_id']
                                         and _favorite_list(value['snapshot'], device))
                            else:
                                valid = _favorite_list(value, device)
                            if not valid:
                                raise ValueError()
                        except (ValueError, UnicodeError, RecursionError):
                            return self.error('Invalid backend favorite addresses response', 502)
                        return web.Response(body=bytes(reply), content_type='application/json',
                                            headers={'Cache-Control': 'no-store'})
                    return self.error('Backend rejected favorite addresses request', upstream.status)
            except (aiohttp.ClientError, TimeoutError):
                return self.error('Backend unavailable; retry later', 503)


def _backup_uuid(value):
    try:
        return isinstance(value, str) and str(uuid.UUID(value)) == value
    except ValueError:
        return False


def _backup_device(value):
    return isinstance(value, str) and re.fullmatch(r"[A-Za-z0-9_-]{1,64}", value) is not None


def _backup_envelope(value):
    if not isinstance(value, dict):
        return False
    document = value.get("document")
    name = value.get("name")
    digest = value.get("sha256")
    if not (_backup_uuid(value.get("id")) and _backup_device(value.get("device_id"))
            and isinstance(name, str) and 1 <= len(name) <= 80
            and isinstance(document, str) and isinstance(digest, str)
            and re.fullmatch(r"[0-9a-f]{64}", digest)):
        return False
    try:
        encoded = document.encode("utf-8")
    except UnicodeError:
        return False
    return len(encoded) <= MAX_BACKUP_DOCUMENT and hashlib.sha256(encoded).hexdigest() == digest


class DashboardBackupBridge:
    """Dedicated bounded relay: backup reads never expose other backend data."""

    def __init__(self, session, backend_url):
        self.session = session
        self.url = backend_url.rstrip("/") + "/api/v1/dashboard-backups"
        self.slots = asyncio.Semaphore(8)
        self.receive_timeout = 10

    @staticmethod
    def error(detail, status):
        return web.json_response({"detail": detail}, status=status,
                                 headers={"Cache-Control": "no-store"})

    async def handle(self, request, id=None):
        auth = request.headers.getall("Authorization", [])
        if (len(auth) != 1 or not auth[0].startswith("Bearer ")
                or not auth[0][7:].strip() or len(auth[0]) > 4096):
            return self.error("Bearer token required", 401)
        backup_id = id if id is not None else request.match_info.get("id")
        if backup_id is not None and not _backup_uuid(backup_id):
            return self.error("Invalid backup id", 400)
        if request.method not in ("GET", "POST") or (request.method == "POST" and backup_id is not None):
            return self.error("Method not allowed", 405)
        params = None
        if request.method == "GET":
            devices = request.query.getall("device_id", [])
            if len(devices) != 1 or not _backup_device(devices[0]) or set(request.query) != {"device_id"}:
                return self.error("Invalid device_id query", 400)
            params = {"device_id": devices[0]}
        elif request.query:
            return self.error("Unexpected query", 400)
        if self.slots.locked():
            return self.error("Relay busy; retry later", 503)
        async with self.slots:
            body = bytearray()
            try:
                async with asyncio.timeout(self.receive_timeout):
                    async for chunk in request.content.iter_chunked(65536):
                        body.extend(chunk)
                        if len(body) > MAX_BACKUP_BODY:
                            return self.error("Backup envelope too large", 413)
            except TimeoutError:
                return self.error("Upload timeout; retry later", 408)
            sent = None
            if request.method == "POST":
                if request.content_type != "application/json":
                    return self.error("JSON content type required", 415)
                try:
                    sent = json.loads(body)
                except (ValueError, UnicodeError, RecursionError):
                    return self.error("Invalid backup envelope", 422)
                if not _backup_envelope(sent):
                    return self.error("Invalid backup envelope", 422)
            elif body:
                return self.error("GET body not allowed", 400)
            url = self.url + ("/" + backup_id if backup_id is not None else "")
            headers = {"Authorization": auth[0], "Content-Type": "application/json"}
            try:
                async with self.session.request(request.method, url, params=params,
                        data=bytes(body) if sent is not None else None, headers=headers,
                        timeout=aiohttp.ClientTimeout(total=6, connect=2), allow_redirects=False) as upstream:
                    if 300 <= upstream.status < 400:
                        return self.error("Unexpected backend redirect", 502)
                    limit = (MAX_BACKUP_BODY if backup_id is not None else
                             MAX_BACKUP_LIST if request.method == "GET" else MAX_RESPONSE)
                    reply = bytearray()
                    async for chunk in upstream.content.iter_chunked(16384):
                        reply.extend(chunk)
                        if len(reply) > limit:
                            return self.error("Backend reply too large", 502)
                    if 200 <= upstream.status < 300:
                        try:
                            if upstream.content_type != "application/json":
                                raise ValueError("Not JSON")
                            value = json.loads(reply)
                            if sent is not None:
                                valid = (upstream.status in (200, 201) and isinstance(value, dict)
                                         and value.get("id") == sent["id"]
                                         and value.get("sha256") == sent["sha256"]
                                         and type(value.get("created")) is bool)
                            elif backup_id is not None:
                                valid = (upstream.status == 200 and _backup_envelope(value)
                                         and value["id"] == backup_id and value["device_id"] == params["device_id"])
                            else:
                                valid = (upstream.status == 200 and isinstance(value, dict)
                                         and isinstance(value.get("items"), list)
                                         and len(value["items"]) <= 100
                                         and all(isinstance(item, dict) and _backup_uuid(item.get("id"))
                                                 and item.get("device_id") == params["device_id"]
                                                 and "document" not in item for item in value["items"]))
                            if not valid:
                                raise ValueError("Invalid backend backup response")
                        except (ValueError, UnicodeError, RecursionError):
                            return self.error("Invalid backend backup response", 502)
                    return web.Response(body=bytes(reply), status=upstream.status,
                                        headers={"Content-Type": "application/json", "Cache-Control": "no-store"})
            except (aiohttp.ClientError, TimeoutError):
                return self.error("Backend unavailable; retry later", 503)


def backend_url_from_discovery(slug, host=None):
    if not re.fullmatch(r"[a-z0-9]+_c4_vts_backend", slug):
        raise ValueError("Invalid C4 add-on identity")
    if host:
        address = ipaddress.ip_address(host)
        if address not in ipaddress.ip_network("172.30.32.0/23"):
            raise ValueError("Backend must be on the Supervisor internal network")
        return f"http://{address}:8099"
    return f"http://{slug.replace('_', '-')}:8099"


class TripBridge:
    def __init__(self, session, backend_url, collection="trips"):
        if collection not in ("trips", "captures", "dbcs", "pairing/requests", "pairing/status"):
            raise ValueError("Invalid collection")
        self.pairing = collection.startswith("pairing/")
        self.new_candidates = collection == "pairing/requests"
        self.candidate_rates = OrderedDict()
        self.session = session
        self.url = backend_url.rstrip("/") + "/api/v1/" + collection
        self.slots = asyncio.Semaphore(8)
        self.receive_timeout = 10

    async def handle(self, request):
        auth = request.headers.getall("Authorization", [])
        if len(auth) != 1 or not auth[0].startswith("Bearer ") or not auth[0][7:].strip():
            return web.json_response({"detail": "Bearer token required"}, status=401)
        if len(auth[0]) > 4096:
            return web.json_response({"detail": "Invalid bearer token"}, status=401)
        if self.new_candidates:
            now, peer = time.monotonic(), request.remote
            previous = [(key, started) for key, started in self.candidate_rates.pop(peer, []) if now - started < 60]
            candidate = hashlib.sha256(auth[0].encode()).digest()
            limited = candidate not in [key for key, _ in previous] and len(previous) >= 8
            if not limited and candidate not in [key for key, _ in previous]:
                previous.append((candidate, now))
            self.candidate_rates[peer] = previous
            while len(self.candidate_rates) > 1024:
                self.candidate_rates.popitem(last=False)
            if limited:
                return web.json_response({"detail": "Too many new pairing requests; retry later"}, status=429, headers={"Retry-After": "60"})
        if self.slots.locked():
            return web.json_response({"detail": "Relay busy; retry later"}, status=503)
        async with self.slots:
            body = bytearray()
            try:
                async with asyncio.timeout(self.receive_timeout):
                    async for chunk in request.content.iter_chunked(65536):
                        body.extend(chunk)
                        if len(body) > (8192 if self.pairing else MAX_BODY):
                            return web.json_response({"detail": "Request exceeds 8 KiB" if self.pairing else "Request exceeds 2 MiB"}, status=413)
            except TimeoutError:
                return web.json_response({"detail": "Upload timeout; retry later"}, status=408)
            headers = {"Authorization": auth[0],
                       "Content-Type": request.headers.get("Content-Type", "application/json")}
            if "Idempotency-Key" in request.headers:
                headers["Idempotency-Key"] = request.headers["Idempotency-Key"]
            try:
                async with self.session.post(self.url, data=body, headers=headers,
                        timeout=aiohttp.ClientTimeout(total=6, connect=2), allow_redirects=False) as upstream:
                    if 300 <= upstream.status < 400:
                        return web.json_response({"detail": "Unexpected backend redirect"}, status=502)
                    reply = bytearray()
                    async for chunk in upstream.content.iter_chunked(16384):
                        reply.extend(chunk)
                        if len(reply) > MAX_RESPONSE:
                            return web.json_response({"detail": "Backend reply too large"}, status=502)
                    if 200 <= upstream.status < 300:
                        try:
                            sent, ack = json.loads(body), json.loads(reply)
                            valid = (upstream.status in (200, 201) and isinstance(sent, dict)
                                     and isinstance(ack, dict) and type(sent.get("id")) is int
                                     and type(ack.get("id")) is int and ack["id"] == sent["id"]
                                     and type(ack.get("created")) is bool)
                            if self.pairing:
                                valid = (upstream.status in (200, 201) and isinstance(ack, dict)
                                         and isinstance(ack.get("id"), str) and 0 < len(ack["id"]) <= 128
                                         and ack.get("status") in ("pending", "accepted", "rejected"))
                        except (ValueError, UnicodeError):
                            valid = False
                        if not valid:
                            return web.json_response({"detail": "Invalid storage acknowledgment"}, status=502)
                    return web.Response(body=bytes(reply), status=upstream.status,
                                        headers={"Content-Type": "application/json", "Cache-Control": "no-store"})
            except (aiohttp.ClientError, TimeoutError):
                return web.json_response({"detail": "Backend unavailable; retry later"}, status=503)
