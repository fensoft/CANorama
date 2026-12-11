"""Public OAuth discovery/PKCE endpoints; never use HA/device tokens here."""
import html
import json
import secrets
from urllib.parse import parse_qsl

from fastapi import APIRouter, Request, Response
from fastapi.responses import HTMLResponse, JSONResponse
from starlette.concurrency import run_in_threadpool

OAUTH_PREFIX = '/api/v1/mcp-oauth'
OAUTH_PATHS = {OAUTH_PREFIX + '/' + name for name in (
    'resource-metadata', 'server-metadata', 'register', 'authorize', 'wait', 'token', 'revoke')}


def error(message, status=400):
    code = message.split(':')[0]
    if code not in ('invalid_client', 'invalid_grant', 'invalid_scope', 'invalid_target', 'invalid_request',
                    'invalid_client_metadata', 'invalid_redirect_uri', 'unsupported_grant_type', 'temporarily_unavailable'):
        code = 'invalid_request'
    return JSONResponse({'error': code, 'error_description': message[:250]}, status,
                        headers={'Cache-Control': 'no-store', 'Pragma': 'no-cache'})


async def fields(request):
    if request.headers.get('content-type', '').split(';')[0].strip().lower() != 'application/x-www-form-urlencoded':
        raise ValueError('invalid_request: form content type required')
    try:
        pairs = parse_qsl((await request.body()).decode('utf-8'), keep_blank_values=True, max_num_fields=16)
    except (ValueError, UnicodeError):
        raise ValueError('invalid_request') from None
    if len(dict(pairs)) != len(pairs):
        raise ValueError('invalid_request: duplicate parameters')
    return dict(pairs)


def authorize_page(pending):
    nonce = secrets.token_urlsafe(18)
    ticket = json.dumps(pending['ticket'])  # generated URL-safe text, never user HTML
    body = '''<!doctype html><html lang="fr"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Autoriser CANorama</title><style>body{font:18px system-ui;max-width:680px;margin:10vh auto;padding:24px;background:#101b28;color:#f1f5fa}code{overflow-wrap:anywhere}p{line-height:1.6}</style>
<h1>Connexion à CANorama</h1><p>Le client <strong>''' + html.escape(pending['client_name']) + '''</strong> demande un accès aux données. Les droits exacts sont affichés dans Home Assistant ; le dépôt de brouillons nécessite un accord séparé et ne permet jamais leur application automatique.</p>
<p>Ouvrez Home Assistant → C4 → <strong>Assistant IA</strong>, vérifiez le client et son adresse de retour, puis choisissez le compte à autoriser.</p>
<p>Adresse de retour : <code>''' + html.escape(pending['redirect_uri']) + '''</code></p>
<p id="status" role="status">En attente de votre décision dans Home Assistant…</p>
<script nonce="''' + nonce + '''">const ticket=''' + ticket + ''';let attempts=0;
async function poll(){try{const r=await fetch('/api/c4_vts/oauth/wait',{method:'POST',headers:{'Content-Type':'application/json'},cache:'no-store',body:JSON.stringify({ticket})});
if(!r.ok)throw Error();const v=await r.json();if(v.status==='complete'){location.assign(v.redirect_uri);return;}
if(++attempts>=300)throw Error();setTimeout(poll,2000);}catch(_){document.getElementById('status').textContent='Connexion expirée ou interrompue. Relancez la connexion depuis votre application IA.';}}poll();</script></html>'''
    policy = ("default-src 'none'; script-src 'nonce-" + nonce + "'; style-src 'unsafe-inline'; connect-src 'self'; "
              "img-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'")
    return HTMLResponse(body, headers={'Content-Security-Policy': policy, 'Referrer-Policy': 'no-referrer',
                                       'Cache-Control': 'no-store'})


def oauth_router(manager):
    router = APIRouter(prefix=OAUTH_PREFIX)

    @router.get('/resource-metadata')
    def resource_metadata():
        try:
            return manager.metadata(resource=True)
        except ValueError:
            return error('OAuth non configuré', 404)

    @router.get('/server-metadata')
    def server_metadata():
        try:
            return manager.metadata()
        except ValueError:
            return error('OAuth non configuré', 404)

    @router.post('/register')
    async def register(request: Request):
        try:
            if request.headers.get('content-type', '').split(';')[0] != 'application/json':
                raise ValueError('invalid_client_metadata')
            result = await run_in_threadpool(manager.register, await request.json())
            return JSONResponse(result, 201)
        except (ValueError, UnicodeError, RecursionError):
            return error('invalid_client_metadata')

    @router.get('/authorize')
    async def authorize(request: Request):
        params = dict(request.query_params)
        if len(params) != len(request.query_params.multi_items()) or sum(len(k) + len(v) for k, v in params.items()) > 8192:
            return error('invalid_request')
        try:
            pending = await run_in_threadpool(manager.begin_authorization, params)
            return authorize_page(pending)
        except ValueError as exc:
            return error(str(exc))

    @router.post('/wait')
    async def wait(request: Request):
        try:
            origin = request.headers.get('origin')
            settings = await run_in_threadpool(manager.settings)
            if origin is not None and origin != settings['public_url']:
                return error('invalid_request', 403)
            if request.headers.get('content-type', '').split(';')[0] != 'application/json':
                raise ValueError('invalid_request')
            payload = await request.json()
            if not isinstance(payload, dict) or set(payload) != {'ticket'}:
                raise ValueError('invalid_request')
            return await run_in_threadpool(manager.poll, payload['ticket'])
        except (ValueError, UnicodeError, RecursionError) as exc:
            return error(str(exc))

    @router.post('/token')
    async def token(request: Request):
        try:
            result = await run_in_threadpool(manager.exchange, await fields(request))
            return JSONResponse(result, headers={'Cache-Control': 'no-store', 'Pragma': 'no-cache'})
        except ValueError as exc:
            return error(str(exc))

    @router.post('/revoke')
    async def revoke(request: Request):
        try:
            form = await fields(request)
            await run_in_threadpool(manager.revoke_value, form.get('token', ''), form.get('client_id', ''))
            return Response(status_code=200)
        except ValueError as exc:
            return error(str(exc))

    @router.options('/{endpoint}')
    def options(endpoint: str):
        if endpoint not in ('resource-metadata', 'server-metadata', 'register', 'token', 'revoke'):
            return Response(status_code=405)
        return Response(status_code=204, headers={'Access-Control-Allow-Origin': '*',
            'Access-Control-Allow-Methods': 'GET, POST, OPTIONS', 'Access-Control-Allow-Headers': 'Content-Type',
            'Access-Control-Max-Age': '600'})

    return router
