"""Bounded OAuth relay, with a closed public route map and no HA credentials."""
import asyncio
import json
import re

import aiohttp
from aiohttp import web
from yarl import URL

MAX_OAUTH_BODY = 16 * 1024
MAX_OAUTH_RESPONSE = 128 * 1024
PUBLIC_PREFIX = '/api/c4_vts/oauth/'
RESOURCE_PATH = '/.well-known/oauth-protected-resource/api/c4_vts/mcp'
SERVER_PATH = '/.well-known/oauth-authorization-server/api/c4_vts/oauth'
ROUTES = {
    RESOURCE_PATH: ('GET', 'resource-metadata'),
    SERVER_PATH: ('GET', 'server-metadata'),
    **{PUBLIC_PREFIX + key: ('GET' if key == 'authorize' else 'POST', key)
       for key in ('register', 'authorize', 'wait', 'token', 'revoke')},
}
CORS_PATHS = {RESOURCE_PATH, SERVER_PATH, PUBLIC_PREFIX + 'register', PUBLIC_PREFIX + 'token'}
CSP_PATTERN = re.compile(
    r"default-src 'none'; script-src 'nonce-([A-Za-z0-9_-]{16,128})'; "
    r"style-src 'unsafe-inline'; connect-src 'self'; img-src 'none'; "
    r"base-uri 'none'; form-action 'none'; frame-ancestors 'none'")


class OAuthBridge:
    def __init__(self, session, backend_url):
        self.session = session
        self.base = backend_url.rstrip('/') + '/api/v1/mcp-oauth/'
        self.slots = asyncio.Semaphore(8)
        self.receive_timeout = 10

    @staticmethod
    def headers(path):
        result = {'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff',
                  'Referrer-Policy': 'no-referrer'}
        if path in CORS_PATHS:
            result.update({'Access-Control-Allow-Origin': '*',
                           'Access-Control-Allow-Methods': ROUTES[path][0] + ', OPTIONS',
                           'Access-Control-Allow-Headers': 'Content-Type'})
        return result

    @classmethod
    def error(cls, detail, status, path=''):
        headers = cls.headers(path)
        if status == 405 and path in ROUTES:
            headers['Allow'] = ROUTES[path][0] + (', OPTIONS' if path in CORS_PATHS else '')
        return web.json_response({'detail': detail}, status=status, headers=headers)

    async def handle(self, request):
        path = request.path
        route = ROUTES.get(path)
        if route is None:
            return self.error('Unknown OAuth endpoint', 404)
        expected, endpoint = route
        if request.method == 'OPTIONS' and path in CORS_PATHS:
            if request.query:
                return self.error('Query parameters are not supported', 400, path)
            return web.Response(status=204, headers=self.headers(path))
        if request.method != expected:
            return self.error('Method not allowed', 405, path)
        query = request.rel_url.raw_query_string
        if query and endpoint != 'authorize':
            return self.error('Query parameters are not supported', 400, path)
        if len(query.encode('utf-8')) > MAX_OAUTH_BODY:
            return self.error('OAuth query exceeds 16 KiB', 413, path)
        if len(set(request.query)) != len(list(request.query.items())):
            return self.error('Duplicate OAuth query parameter', 400, path)
        if expected == 'GET' and request.can_read_body:
            return self.error('GET bodies are not supported', 400, path)
        kind = ('application/x-www-form-urlencoded' if endpoint in ('token', 'revoke')
                else 'application/json')
        if expected == 'POST' and request.content_type != kind:
            return self.error('Unsupported OAuth content type', 415, path)
        origins = request.headers.getall('Origin', [])
        if len(origins) > 1 or (origins and (len(origins[0]) > 2048 or
                not re.fullmatch(r'[!-~]+', origins[0]))):
            return self.error('Invalid Origin header', 400, path)
        if self.slots.locked():
            return self.error('OAuth relay busy; retry later', 503, path)
        async with self.slots:
            body = bytearray()
            try:
                async with asyncio.timeout(self.receive_timeout):
                    async for chunk in request.content.iter_chunked(4096):
                        body.extend(chunk)
                        if len(body) > MAX_OAUTH_BODY:
                            return self.error('OAuth request exceeds 16 KiB', 413, path)
            except TimeoutError:
                return self.error('Request timeout', 408, path)
            headers = {'Accept': 'text/html' if endpoint == 'authorize' else 'application/json'}
            if expected == 'POST':
                headers['Content-Type'] = kind
            if origins and endpoint in ('authorize', 'wait'):
                headers['Origin'] = origins[0]
            # The only variable URL part is the bounded authorize query, never a path.
            target = URL(self.base + endpoint + ('?' + query if query else ''), encoded=True)
            try:
                async with self.session.request(expected, target, data=bytes(body) if expected == 'POST' else None,
                        headers=headers, allow_redirects=False,
                        timeout=aiohttp.ClientTimeout(total=30, connect=2)) as upstream:
                    if 300 <= upstream.status < 400:
                        return self.error('Unexpected backend redirect', 502, path)
                    reply = bytearray()
                    async for chunk in upstream.content.iter_chunked(8192):
                        reply.extend(chunk)
                        if len(reply) > MAX_OAUTH_RESPONSE:
                            return self.error('Backend OAuth reply too large', 502, path)
                    if upstream.status >= 500:
                        return self.error('OAuth backend unavailable; retry later', 503, path)
                    response_headers = self.headers(path)
                    if endpoint == 'revoke' and upstream.status == 200 and not reply:
                        return web.Response(status=200, headers=response_headers)
                    if endpoint == 'authorize' and upstream.status == 200:
                        policies = upstream.headers.getall('Content-Security-Policy', [])
                        match = CSP_PATTERN.fullmatch(policies[0]) if len(policies) == 1 else None
                        if (upstream.content_type != 'text/html' or not match or
                                not any(b'nonce=' + quote + match[1].encode() + quote in reply
                                        for quote in (b'"', b"'"))):
                            return self.error('Invalid backend authorization page', 502, path)
                        response_headers['Content-Security-Policy'] = policies[0]
                        return web.Response(body=bytes(reply), status=200, content_type='text/html',
                                            headers=response_headers)
                    try:
                        if upstream.content_type != 'application/json' or not isinstance(json.loads(reply), dict):
                            raise ValueError()
                    except (ValueError, UnicodeError, RecursionError):
                        return self.error('Invalid backend OAuth response', 502, path)
                    return web.Response(body=bytes(reply), status=upstream.status, content_type='application/json',
                                        headers=response_headers)
            except (aiohttp.ClientError, TimeoutError):
                return self.error('OAuth backend unavailable; retry later', 503, path)
