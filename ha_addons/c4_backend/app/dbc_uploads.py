"""Idempotent ingestion of generated vehicle references into the existing editor."""
import hashlib
import json
import uuid
from typing import Annotated, Literal

from fastapi import APIRouter, Response
from pydantic import Field

from .dbc_models import Strict, Text
from .dbc_service import import_dbc, load_dbc
from .editor_store import now
from .store import Conflict


class GeneratedDbc(Strict):
    device_id: Annotated[str, Field(pattern=r'^[A-Za-z0-9_-]{1,64}$')]
    id: int = Field(gt=0, le=9223372036854775807)
    title: Annotated[str, Field(min_length=1, max_length=128)]
    bus: Literal['LS.CONF']
    source: Text
    dbc_text: Annotated[str, Field(min_length=1, max_length=1048576)]
    sha256: Annotated[str, Field(pattern=r'^[a-f0-9]{64}$')]


def dbc_upload_router(editor):
    with editor.store.connection() as db:
        db.execute('''CREATE TABLE IF NOT EXISTS generated_dbc_uploads (
            device TEXT NOT NULL, local_id INTEGER NOT NULL, digest TEXT NOT NULL,
            project_id TEXT NOT NULL, PRIMARY KEY(device,local_id))''')
    router = APIRouter()

    @router.post('/api/v1/dbcs')
    def receive(request: GeneratedDbc, response: Response):
        if hashlib.sha256(request.dbc_text.encode('utf-8')).hexdigest() != request.sha256:
            raise ValueError('DBC SHA-256 does not match the payload')
        digest = hashlib.sha256(json.dumps(request.model_dump(), sort_keys=True,
                                          ensure_ascii=False).encode('utf-8')).hexdigest()
        identity = uuid.uuid5(uuid.NAMESPACE_URL, f'c4-dbc:{request.device_id}:{request.sha256}').hex
        # A committed receipt proves this exact payload already passed validation.
        # Keep lost-ack retries below the HTTPS relay deadline on slower HA hosts.
        with editor.store.connection() as db:
            previous = db.execute('SELECT digest FROM generated_dbc_uploads WHERE device=? AND local_id=?',
                                  (request.device_id, request.id)).fetchone()
            if previous:
                if previous['digest'] != digest:
                    raise Conflict('DBC upload ID already belongs to a different payload')
                saved = db.execute('SELECT MAX(revision) AS revision FROM dbc_revisions WHERE id=?', (identity,)).fetchone()
                if saved['revision'] is not None:
                    response.status_code = 200
                    return {'id': request.id, 'created': False, 'sha256': request.sha256,
                            'project_id': identity, 'revision': saved['revision']}
        # Unknown uploads still receive full parser and editor-model validation.
        database = load_dbc(request.dbc_text)
        if not database.messages or len({(m.frame_id, m.is_extended_frame) for m in database.messages}) != len(database.messages):
            raise ValueError('DBC must have unambiguous CAN identifiers')
        definition, text = import_dbc(request.dbc_text, request.title, 'Confort',
                                      f'Android {request.device_id} | {request.source}'[:4000])
        definition.confidence = 'candidate'
        for message in definition.messages:
            for signal in message.signals:
                signal.confidence = 'candidate'
        with editor.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            previous = db.execute('SELECT digest FROM generated_dbc_uploads WHERE device=? AND local_id=?',
                                  (request.device_id, request.id)).fetchone()
            if previous and previous['digest'] != digest:
                raise Conflict('DBC upload ID already belongs to a different payload')
            existing = db.execute('SELECT MAX(revision) AS revision FROM dbc_revisions WHERE id=?', (identity,)).fetchone()
            created = existing['revision'] is None
            revision = existing['revision'] or 1
            if created:
                db.execute('INSERT INTO dbc_revisions VALUES (?,?,?,?,?)',
                           (identity, 1, definition.model_dump_json(), text, now()))
            if not previous:
                db.execute('INSERT INTO generated_dbc_uploads VALUES (?,?,?,?)',
                           (request.device_id, request.id, digest, identity))
        response.status_code = 201 if created else 200
        return {'id': request.id, 'created': created, 'sha256': request.sha256,
                'project_id': identity, 'revision': revision}

    return router
