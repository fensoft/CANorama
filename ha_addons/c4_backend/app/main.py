import asyncio
import hmac
import json
import logging
from contextlib import asynccontextmanager
from pathlib import Path
from typing import Annotated
from urllib.parse import parse_qs

from fastapi import FastAPI, Header, HTTPException, Query, Response
from fastapi.exceptions import RequestValidationError
from fastapi.responses import FileResponse, JSONResponse
from fastapi.staticfiles import StaticFiles
from starlette.concurrency import run_in_threadpool

from .models import Annotation, Capture, Trip
from .store import Conflict, DeletionPending, Store
from .editor_api import editor_router
from .editor_store import EditorStore
from .dbc_uploads import dbc_upload_router
from .pairing import Pairing, ingress, pairing_router
from .dashboard_backups import BASE_PATH, MAX_ENVELOPE, backup_path, dashboard_backup_router
from .ownership import account_scope, mcp_grant_scope
from .data_cleanup import purge_unowned_data
from .favorite_addresses import FAVORITE_PATH, FAVORITE_SYNC_PATH, MAX_FAVORITE_OPERATION, favorite_address_router
from .mcp_api import MCP_PATH, MAX_MCP_BODY, McpAccess, mcp_router, validate_mcp_options
from .mcp_admin import mcp_admin_router
from .mcp_oauth_api import OAUTH_PATHS, oauth_router
from .mcp_research import mcp_research_router


MAX_BODY = 2 * 1024 * 1024
MCP_RECEIVE_TIMEOUT = 10


class ApiBoundary:
    """Authenticate before parsing and bound even requests without Content-Length."""
    def __init__(self, app, token, pairing, mcp_access):
        self.app, self.token = app, ("Bearer " + token).encode("utf-8")
        self.pairing = pairing
        self.mcp_access = mcp_access

    def dashboard_device(self, principal):
        # Resolve browser identity from the accepted account, never the request.
        if principal[0] == 'device':
            return principal[1]
        with self.pairing.store.connection() as db:
            row = db.execute('SELECT device_id FROM paired_accounts WHERE id=?', (principal[2],)).fetchone()
            return row['device_id'] if row else None

    async def __call__(self, scope, receive, send):
        if scope["type"] != "http":
            return await self.app(scope, receive, send)
        headers = list(scope.get("headers", []))

        async def secured_send(message):
            if message["type"] == "http.response.start":
                message["headers"] = list(message.get("headers", [])) + [
                    (b"cache-control", b"no-store"), (b"x-content-type-options", b"nosniff"),
                    (b"referrer-policy", b"no-referrer")]
            await send(message)

        if not scope["path"].startswith("/api/"):
            return await self.app(scope, receive, secured_send)
        credentials = [v for k, v in headers if k.lower() == b"authorization"]
        credential = credentials[0] if len(credentials) == 1 else b""
        mcp = scope['path'] == MCP_PATH
        oauth_public = scope['path'] in OAUTH_PATHS
        mcp_admin = scope['path'] == '/api/v1/mcp-admin' or scope['path'].startswith('/api/v1/mcp-admin/')
        mcp_owner = None
        if mcp and not self.mcp_access.enabled:
            return await JSONResponse({'detail': 'MCP disabled'}, 404)(scope, receive, secured_send)
        token = credential[7:].decode("utf-8", errors="replace") if credential.startswith(b"Bearer ") else ""
        admin = hmac.compare_digest(credential, self.token)
        access = mcp_admin or scope["path"] == "/api/v1/access" or scope["path"].startswith("/api/v1/access/")
        candidate = scope["method"] == "POST" and scope["path"] in ("/api/v1/pairing/requests", "/api/v1/pairing/status")
        principal = None
        if not (mcp or oauth_public or admin or access or candidate) and token:
            # SQLite and the store lock must not block the ASGI event loop.
            principal = await run_in_threadpool(self.pairing.principal, token)
        upload = scope["method"] == "POST" and scope["path"] in ("/api/v1/trips", "/api/v1/captures", "/api/v1/dbcs")
        dashboard = ((scope['method'] == 'GET' and backup_path(scope['path'])) or
                     (scope['method'] == 'POST' and scope['path'] == BASE_PATH))
        favorite_read = scope['method'] == 'GET' and scope['path'] == FAVORITE_PATH
        favorite_sync = scope['method'] == 'POST' and scope['path'] == FAVORITE_SYNC_PATH
        allowed = ((admin or ingress(scope)) if access else
                   admin or (bool(token) and candidate) or bool(principal and (principal[0] == "browser" or upload or dashboard or favorite_read or favorite_sync)))
        shared = (scope['path'] == '/api/v1/editor/dbcs' or scope['path'].startswith('/api/v1/editor/dbcs/')
                  or scope['path'] == '/api/v1/editor/decoder')
        # A global service credential is not a user account. Management and shared
        # DBCs remain available; private data always requires an accepted account.
        if not (mcp or oauth_public or access or candidate or shared) and principal is None:
            allowed = False
        if mcp:
            mcp_principal = await run_in_threadpool(self.mcp_access.principal, credential)
            mcp_owner = mcp_principal['owner'] if mcp_principal is not None else None
            allowed = mcp_principal is not None
            if allowed:
                scope['c4_mcp_scopes'] = mcp_principal['scopes']
        elif oauth_public:
            allowed = True  # Explicit OAuth routes validate grants, PKCE and consent themselves.
        elif token and await run_in_threadpool(self.mcp_access.manager.recognized, token):
            allowed = False  # Includes candidate pairing requests, not only data APIs.
        if len(credentials) > 1 or not allowed:
            challenge = await run_in_threadpool(self.mcp_access.manager.challenge) if mcp else 'Bearer'
            return await JSONResponse({"detail": "Invalid bearer token"}, 401,
                                      headers={"WWW-Authenticate": challenge})(scope, receive, secured_send)
        if mcp_admin and scope['method'] != 'GET' and dict(headers).get(b'x-c4-mcp-management') != b'1':
            return await JSONResponse({'detail': 'Utiliser le panneau Assistant IA de Home Assistant'}, 403)(scope, receive, secured_send)
        chunks, size = [], 0
        large_admin = scope['path'] in ('/api/v1/mcp-admin/backups/import', '/api/v1/mcp-admin/preview')
        maximum = (MAX_ENVELOPE if large_admin else 16384 if oauth_public else MAX_MCP_BODY if mcp else MAX_FAVORITE_OPERATION if favorite_sync else MAX_ENVELOPE if dashboard else 8192 if candidate or access else
                   16 * 1024 * 1024 if scope['path'] == '/api/v1/editor/dumps/import' else MAX_BODY)
        bounded_network = mcp or oauth_public or mcp_admin
        deadline = asyncio.get_running_loop().time() + MCP_RECEIVE_TIMEOUT if bounded_network else None
        while True:
            try:
                message = (await asyncio.wait_for(receive(), max(0, deadline - asyncio.get_running_loop().time()))
                           if bounded_network else await receive())
            except TimeoutError:
                return await JSONResponse({'detail': 'MCP request timeout'}, 408)(scope, receive, secured_send)
            if message["type"] == "http.disconnect":
                return
            chunk = message.get("body", b"")
            size += len(chunk)
            if size > maximum:
                return await JSONResponse({"detail": f"Request exceeds {maximum} bytes"}, 413)(scope, receive, secured_send)
            chunks.append(chunk)
            if not message.get("more_body", False):
                break
        if principal and (principal[0] == "device" or upload or dashboard or favorite_read or favorite_sync):
            expected_device = (await run_in_threadpool(self.dashboard_device, principal)
                               if dashboard or favorite_read or favorite_sync else principal[1])
            try:
                if favorite_read:
                    values = parse_qs(scope.get('query_string', b'').decode('ascii'), keep_blank_values=True)
                    own_device = ((not values and principal[0] == 'browser') or
                                  (bool(expected_device) and values == {'device_id': [expected_device]}))
                elif dashboard and scope['method'] == 'GET':
                    values = parse_qs(scope.get('query_string', b'').decode('ascii'), keep_blank_values=True)
                    own_device = bool(expected_device) and values.get('device_id') == [expected_device]
                else:
                    payload = json.loads(b"".join(chunks))
                    own_device = bool(expected_device) and isinstance(payload, dict) and payload.get("device_id") == expected_device
            except (ValueError, UnicodeError, RecursionError):
                own_device = False
            if not own_device:
                return await JSONResponse({"detail": "Token réservé à cet appareil"}, 403)(scope, receive, secured_send)
        delivered = False

        async def replay():
            nonlocal delivered
            if not delivered:
                delivered = True
                return {"type": "http.request", "body": b"".join(chunks), "more_body": False}
            return await receive()

        with account_scope(mcp_owner if mcp else principal[2] if principal else None), mcp_grant_scope(
                mcp_principal.get('account_ids', [mcp_owner]) if mcp else ()):
            await self.app(scope, replay, secured_send)


def create_app(data_dir, api_token, publisher=None, *, mcp_token='', mcp_account_id=''):
    if not isinstance(api_token, str) or api_token != api_token.strip() or (api_token != "test" and len(api_token) < 32):
        raise ValueError("Configure a private API token of at least 32 characters, or 'test' for trials")
    store = Store(data_dir)
    pairing = Pairing(store)
    purge_unowned_data(store)
    editor = EditorStore(store)
    validate_mcp_options(mcp_token, mcp_account_id, api_token)
    if mcp_token:
        with store.connection() as db:
            if not db.execute('SELECT 1 FROM paired_accounts WHERE id=?', (mcp_account_id,)).fetchone():
                logging.getLogger(__name__).warning('Configured MCP account no longer exists; bootstrap access disabled')
                mcp_token, mcp_account_id = '', ''
    mcp_access = McpAccess(mcp_token, mcp_account_id, api_token, pairing)

    @asynccontextmanager
    async def lifespan(app):
        if publisher:
            publisher.start(store)
        try:
            yield
        finally:
            if publisher:
                publisher.stop()

    app = FastAPI(title="CANorama", version="0.11.8", lifespan=lifespan,
                  docs_url=None, redoc_url=None, openapi_url=None)
    app.add_middleware(ApiBoundary, token=api_token, pairing=pairing, mcp_access=mcp_access)
    app.include_router(mcp_router(editor, mcp_access.manager))
    app.include_router(pairing_router(pairing))
    app.include_router(dashboard_backup_router(store))
    app.include_router(mcp_admin_router(mcp_access.manager, editor))
    app.include_router(mcp_research_router(mcp_access.manager, editor))
    app.include_router(oauth_router(mcp_access.manager))
    app.include_router(favorite_address_router(store))
    app.mount('/static', StaticFiles(directory=Path(__file__).parent / 'static'), name='static')

    @app.exception_handler(KeyError)
    async def missing(request, error):
        return JSONResponse({'detail': str(error)}, status_code=404)

    @app.exception_handler(ValueError)
    async def invalid_value(request, error):
        return JSONResponse({'detail': str(error)[:500]}, status_code=422)

    @app.exception_handler(RequestValidationError)
    async def invalid_request(request, error):
        # Do not echo raw CAN payloads; nonfinite inputs also cannot be JSON-encoded.
        return JSONResponse({"detail": [{k: e[k] for k in ("loc", "msg", "type")}
                                        for e in error.errors()]}, status_code=422)

    @app.exception_handler(Conflict)
    async def conflict(request, error):
        return JSONResponse({"detail": str(error)}, status_code=409)

    @app.exception_handler(DeletionPending)
    async def deletion_pending(request, error):
        return JSONResponse({"detail": str(error)}, status_code=503, headers={"Retry-After": "30"})

    @app.get("/health")
    def health():
        return {"status": "ok", "version": "0.11.8"}

    @app.get("/")
    def index():
        return FileResponse(Path(__file__).parent / "static" / "index.html")

    @app.post("/api/v1/trips")
    def put_trip(trip: Trip, response: Response,
                 idempotency_key: Annotated[str | None, Header()] = None):
        if idempotency_key is not None and idempotency_key != f"{trip.device_id}-{trip.id}":
            raise HTTPException(409, "Idempotency-Key must match device_id-id")
        created = store.put("trip", trip.model_dump())
        response.status_code = 201 if created else 200
        return {"id": trip.id, "created": created}

    @app.get("/api/v1/trips")
    def trips(limit: Annotated[int, Query(ge=1, le=1000)] = 100,
              offset: Annotated[int, Query(ge=0)] = 0):
        return store.list("trip", limit, offset)

    @app.post("/api/v1/captures")
    def put_capture(capture: Capture, response: Response):
        payload = capture.model_dump()
        for key in ('session_id', 'upload_id', 'chunk_index', 'chunk_count'):
            if payload[key] is None:
                del payload[key]
        with store._lock, account_scope(editor.capture_owner(payload)):
            with store.connection() as db:
                removed = db.execute('SELECT 1 FROM editor_dump_tombstones WHERE id=?', (editor.capture_identity(payload),)).fetchone()
            if removed:
                return {'id': capture.id, 'created': False}
            plan = editor.plan_capture(payload)
            created = store.put("capture", payload)
            editor.receive_capture(payload, plan)
        response.status_code = 201 if created else 200
        return {"id": capture.id, "created": created}

    @app.get("/api/v1/captures")
    def captures(limit: Annotated[int, Query(ge=1, le=100)] = 20,
                 offset: Annotated[int, Query(ge=0)] = 0):
        return store.list("capture", limit, offset)

    @app.post("/api/v1/captures/{device}/{local_id}/annotations", status_code=201)
    def annotate(device: str, local_id: int, annotation: Annotation):
        result = store.annotate(device, local_id, annotation.model_dump())
        if result is None:
            raise HTTPException(404, "Capture not found")
        return {"id": result}

    @app.get("/api/v1/export")
    def export():
        return JSONResponse(store.export(), headers={"Content-Disposition": 'attachment; filename="c4-export.json"'})

    app.include_router(editor_router(store, editor))
    app.include_router(dbc_upload_router(editor))

    @app.delete("/api/v1/{collection}/{device}/{local_id}", status_code=204)
    def delete(collection: str, device: str, local_id: int):
        kind = {"trips": "trip", "captures": "capture"}.get(collection)
        if kind == 'capture':
            with store._lock:
                with store.connection() as db:
                    row = store.record('capture', device, local_id, db)
                if row and json.loads(row['body']).get('raw_entries'):
                    editor.delete_capture_upload(json.loads(row['body']))
                    return Response(status_code=204)
        if kind is None or not store.delete(kind, device, local_id):
            raise HTTPException(404, "Record not found")
        return Response(status_code=204)

    return app
