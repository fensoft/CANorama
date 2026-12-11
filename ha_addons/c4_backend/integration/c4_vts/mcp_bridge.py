"""Fixed-path, bounded relay for CANorama's JSON-only stateless MCP profile."""
import asyncio
import json
import re

import aiohttp
from aiohttp import web

MAX_MCP_BODY = 256 * 1024
MAX_MCP_RESPONSE = 1024 * 1024


class McpBridge:
    def __init__(self, session, backend_url):
        self.session = session
        self.url = backend_url.rstrip('/') + '/api/v1/mcp'
        self.slots = asyncio.Semaphore(8)
        self.receive_timeout = 10

    @staticmethod
    def error(detail, status, challenge=None):
        headers = {'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff'}
        if status == 401 or (status == 403 and challenge is not None):
            headers['WWW-Authenticate'] = (challenge if isinstance(challenge, str) and
                len(challenge) <= 2048 and re.fullmatch(r'Bearer(?: [ -~]+)?', challenge) else 'Bearer')
        if status == 405:
            headers['Allow'] = 'POST'
        return web.json_response({'detail': detail}, status=status, headers=headers)

    async def handle(self, request):
        auth = request.headers.getall('Authorization', [])
        # A truly unauthenticated native client must receive backend discovery.
        # Malformed/duplicate credentials are not the same as a missing header.
        if len(auth) > 1 or (auth and not re.fullmatch(r'Bearer [!-~]{1,256}', auth[0])):
            return self.error('Bearer token required', 401)
        if 'Origin' in request.headers:
            return self.error('Browser origins are not supported', 403)
        if request.query:
            return self.error('Query parameters are not supported', 400)
        if request.method != 'POST':
            return self.error('Method not allowed', 405)
        if request.content_type != 'application/json':
            return self.error('Use application/json', 415)
        if len(request.headers.getall('MCP-Protocol-Version', [])) > 1:
            return self.error('Duplicate protocol header', 400)
        if self.slots.locked():
            return self.error('Relay busy; retry later', 503)
        async with self.slots:
            body = bytearray()
            try:
                async with asyncio.timeout(self.receive_timeout):
                    async for chunk in request.content.iter_chunked(8192):
                        body.extend(chunk)
                        if len(body) > MAX_MCP_BODY:
                            return self.error('MCP request exceeds 256 KiB', 413)
            except TimeoutError:
                return self.error('Request timeout', 408)
            try:
                sent = json.loads(body)
                sent_id = sent.get('id') if isinstance(sent, dict) else None
                notification = isinstance(sent, dict) and 'id' not in sent and isinstance(sent.get('method'), str)
            except (ValueError, UnicodeError, RecursionError):
                sent_id, notification = None, False
            headers = {'Content-Type': 'application/json',
                       'Accept': request.headers.get('Accept', '')}
            if auth:
                headers['Authorization'] = auth[0]
            if 'MCP-Protocol-Version' in request.headers:
                headers['MCP-Protocol-Version'] = request.headers['MCP-Protocol-Version']
            try:
                async with self.session.post(self.url, data=bytes(body), headers=headers,
                        allow_redirects=False, timeout=aiohttp.ClientTimeout(total=30, connect=2)) as upstream:
                    if 300 <= upstream.status < 400:
                        return self.error('Unexpected backend redirect', 502)
                    reply = bytearray()
                    async for chunk in upstream.content.iter_chunked(16384):
                        reply.extend(chunk)
                        if len(reply) > MAX_MCP_RESPONSE:
                            return self.error('Backend reply too large', 502)
                    if upstream.status == 202:
                        if reply or not notification:
                            return self.error('Invalid notification acknowledgement', 502)
                        return web.Response(status=202, headers={'Cache-Control': 'no-store'})
                    if upstream.status in (401, 403, 404, 408, 413, 429, 503):
                        challenges = upstream.headers.getall('WWW-Authenticate', [])
                        challenge = challenges[0] if len(challenges) == 1 else None
                        return self.error('MCP backend rejected the request', upstream.status, challenge)
                    try:
                        value = json.loads(reply)
                        if (upstream.content_type != 'application/json' or not isinstance(value, dict) or
                                value.get('jsonrpc') != '2.0' or value.get('id') != sent_id or
                                type(value.get('id')) is not type(sent_id) or
                                ('result' in value) == ('error' in value)):
                            raise ValueError()
                    except (ValueError, UnicodeError, RecursionError):
                        return self.error('Invalid backend MCP response', 502)
                    return web.Response(body=bytes(reply), status=upstream.status, content_type='application/json',
                                        headers={'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff'})
            except (aiohttp.ClientError, TimeoutError):
                return self.error('MCP backend unavailable; retry later', 503)
