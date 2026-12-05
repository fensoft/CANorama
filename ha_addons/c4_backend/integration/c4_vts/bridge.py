"""Bounded HTTP relay; intentionally independent of Home Assistant imports."""
import asyncio
import json
import ipaddress
import re
import hashlib
import time
from collections import OrderedDict

import aiohttp
from aiohttp import web

MAX_BODY = 2 * 1024 * 1024
MAX_RESPONSE = 64 * 1024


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
