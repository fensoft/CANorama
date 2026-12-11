"""Ingress/admin management plane and explicitly approved local backup import."""
import json
import uuid
from datetime import datetime, timezone

import aiohttp
from fastapi import APIRouter, HTTPException, Response
from pydantic import Field
from starlette.concurrency import run_in_threadpool

from .dbc_models import Strict
from .dashboard_backups import DashboardBackup
from .mcp_backups import inspect_local_dashboard


class Settings(Strict):
    enabled: bool
    account_id: str | None = Field(default=None, max_length=128)
    account_ids: list[str] | None = Field(default=None, max_length=16)
    public_url: str = Field(max_length=1024)


class Issue(Strict):
    label: str = Field(min_length=1, max_length=80)
    account_id: str | None = Field(default=None, min_length=1, max_length=128)
    account_ids: list[str] | None = Field(default=None, min_length=1, max_length=16)


class Decision(Strict):
    approved: bool
    account_id: str | None = Field(default=None, min_length=1, max_length=128)
    account_ids: list[str] | None = Field(default=None, min_length=1, max_length=16)


class AccountSelection(Strict):
    account_ids: list[str] = Field(min_length=1, max_length=16)


class Import(Strict):
    account_id: str = Field(min_length=1, max_length=128)
    name: str = Field(min_length=1, max_length=80)
    document: str = Field(max_length=32 * 1024 * 1024)


class Preview(Strict):
    project_id: str = Field(pattern=r'^[a-f0-9]{32}$')
    revision: int | None = Field(default=None, ge=1)
    document: dict
    page_id: str | None = Field(default=None, max_length=128)
    width: int = Field(default=960, ge=320, le=1600)


def mcp_admin_router(manager, editor):
    router = APIRouter(prefix='/api/v1/mcp-admin')

    @router.get('')
    def status():
        return {'settings': manager.settings(), 'accounts': manager.pairing.accounts(),
                'tokens': manager.tokens(), 'clients': manager.clients(), 'pending': manager.pending()}

    @router.put('')
    def configure(payload: Settings):
        return manager.configure(payload.enabled, payload.account_id, payload.public_url, payload.account_ids)

    @router.post('/tokens', status_code=201)
    def issue(payload: Issue):
        return manager.issue_manual(payload.label, payload.account_id, payload.account_ids)

    @router.put('/tokens/{identity}/accounts')
    def update_accounts(identity: str, payload: AccountSelection):
        return manager.update_accounts(identity, payload.account_ids)

    @router.delete('/tokens/{identity}', status_code=204)
    def revoke(identity: str):
        manager.revoke(identity)
        return Response(status_code=204)

    @router.delete('/clients/{identity}', status_code=204)
    def remove_client(identity: str):
        manager.remove_client(identity)
        return Response(status_code=204)

    @router.post('/decisions/{identity}', status_code=204)
    def decide(identity: str, payload: Decision):
        manager.decide(identity, payload.approved, payload.account_id, payload.account_ids)
        return Response(status_code=204)

    @router.post('/backups/import', status_code=201)
    def import_backup(payload: Import, response: Response):
        info = inspect_local_dashboard(payload.document)
        with manager.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            owner = manager._owner(db, payload.account_id)
            device = db.execute('SELECT device_id FROM paired_accounts WHERE id=?', (owner,)).fetchone()[0]
            operation = uuid.uuid5(uuid.NAMESPACE_URL, f'canorama-local-backup:{owner}:{info["sha256"]}:{payload.name}')
            backup = DashboardBackup(id=str(operation), device_id=device, name=payload.name,
                                     document=payload.document, sha256=info['sha256'])
            old = db.execute('SELECT name,document,sha256 FROM dashboard_backups WHERE device_id=? AND id=?',
                             (device, backup.id)).fetchone()
            if old:
                if (old['name'], old['document'], old['sha256']) != (backup.name, backup.document, backup.sha256):
                    raise HTTPException(409, 'Identité déjà utilisée pour une autre sauvegarde')
                response.status_code = 200
            else:
                created = datetime.now(timezone.utc).isoformat(timespec='microseconds').replace('+00:00', 'Z')
                db.execute('INSERT INTO dashboard_backups VALUES (?,?,?,?,?,?,?,?)', (
                    device, backup.id, backup.name, created, info['size'], backup.sha256,
                    json.dumps(info['sections']), backup.document))
        return {'id': backup.id, 'sha256': backup.sha256, 'created': not bool(old), 'summary': info['summary']}

    @router.post('/preview')
    def preview(payload: Preview):
        from .mcp_dashboard import preview_dashboard
        return preview_dashboard(editor, payload)

    @router.post('/test')
    async def probe():
        settings = await run_in_threadpool(manager.settings)
        if not settings['enabled'] or not settings['public_url']:
            return {'ok': False, 'detail': 'Activer le MCP et renseigner l’adresse HTTPS de Home Assistant.'}
        issued = await run_in_threadpool(manager.issue_probe)
        try:
            async with aiohttp.ClientSession(trust_env=False) as session:
                async with session.post(settings['mcp_url'],
                        headers={'Authorization': 'Bearer ' + issued['token'],
                                 'Accept': 'application/json, text/event-stream', 'MCP-Protocol-Version': '2025-11-25'},
                        json={'jsonrpc': '2.0', 'id': 'canorama-connection-test', 'method': 'ping'},
                        allow_redirects=False, timeout=aiohttp.ClientTimeout(total=8, connect=3)) as upstream:
                    body = bytearray()
                    async for chunk in upstream.content.iter_chunked(4096):
                        body.extend(chunk)
                        if len(body) > 16384:
                            return {'ok': False, 'detail': 'Réponse publique trop volumineuse.'}
                    try:
                        value = json.loads(body)
                        ok = (upstream.status == 200 and upstream.content_type == 'application/json' and
                              value == {'jsonrpc': '2.0', 'id': 'canorama-connection-test', 'result': {}})
                    except (ValueError, UnicodeError, RecursionError):
                        ok = False
                    return {'ok': ok, 'detail': ('Connexion HTTPS publique et authentification vérifiées depuis l’add-on.' if ok else
                            f'Le point d’accès public ne répond pas au test MCP (HTTP {upstream.status}).')}
        except (aiohttp.ClientError, TimeoutError, ValueError):
            return {'ok': False, 'detail': 'Connexion HTTPS impossible depuis l’add-on : vérifier l’URL, le certificat et le réseau.'}
        finally:
            await run_in_threadpool(manager.revoke, issued['id'])

    return router
