import csv
import io
from typing import Annotated, Literal

from fastapi import APIRouter, HTTPException, Query, Response
from fastapi.responses import PlainTextResponse, JSONResponse
from pydantic import Field

from .can_dumps import parse_dump
from .dbc_models import Definition, Strict, Text
from .dbc_service import import_dbc, build_dbc, decode_frame, load_dbc
from .editor_store import EditorStore
from .store import Conflict


class NewProject(Strict):
    title: Annotated[str, Field(min_length=1, max_length=128)]
    bus: Annotated[str, Field(min_length=1, max_length=64)]
    source: Text = ''
    dbc_text: str = Field(default='', max_length=1048576)


class SaveProject(Strict):
    base_revision: int = Field(ge=1)
    definition: Definition


class RestoreProject(Strict):
    base_revision: int = Field(ge=1)
    revision: int = Field(ge=1)


class ImportDump(Strict):
    filename: str = Field(min_length=1, max_length=200)
    format: Literal['auto', 'android_csv', 'candump'] = 'auto'
    content: str = Field(max_length=8 * 1024 * 1024)
    raw_consent: Literal[True]
    source: Literal['unverified', 'simulation', 'vehicle'] = 'unverified'


class Link(Strict):
    project_id: str = Field(pattern=r'^[a-f0-9]{32}$')
    revision: int = Field(ge=1)
    channel: str = Field(min_length=1, max_length=64)


class FromCapture(Strict):
    device_id: str = Field(pattern=r'^[A-Za-z0-9_-]{1,64}$')
    id: int = Field(gt=0, le=9223372036854775807)
    raw_consent: Literal[True]


class Preview(SaveProject):
    project_id: str = Field(pattern=r'^[a-f0-9]{32}$')
    dump_id: str = Field(pattern=r'^[a-f0-9]{32}$')
    channel: str = Field(min_length=1, max_length=64)
    frame_id: int = Field(ge=0, le=0x1fffffff)
    extended: bool
    limit: int = Field(default=2000, ge=1, le=5000)
    offset: int = Field(default=0, ge=0)


class DecoderBinding(Strict):
    channel: str = Field(min_length=1, max_length=64)
    project_id: str = Field(pattern=r'^[a-f0-9]{32}$')


class DecodeDump(Strict):
    channel: str = Field(min_length=1, max_length=64)
    frame_id: int | None = Field(default=None, ge=0, le=0x1fffffff)
    extended: bool | None = None
    limit: int = Field(default=200, ge=1, le=2000)
    offset: int = Field(default=0, ge=0)


def editor_router(store, editor=None):
    editor = editor or EditorStore(store)
    router = APIRouter(prefix='/api/v1/editor')

    @router.get('/dbcs')
    def projects():
        return editor.projects()

    @router.post('/dbcs', status_code=201)
    def create(request: NewProject):
        definition, text = import_dbc(request.dbc_text, request.title, request.bus, request.source)
        return editor.save(definition.model_dump(), text)

    @router.get('/dbcs/{identity}')
    def project(identity: str):
        return editor.project(identity)[0]

    @router.put('/dbcs/{identity}')
    def save(identity: str, request: SaveProject):
        old, text = editor.project(identity)
        if old['revision'] != request.base_revision:
            raise Conflict('DBC changed; reload before saving')
        definition, text, _ = build_dbc(request.definition, text)
        return editor.save(definition.model_dump(), text, identity, request.base_revision)

    @router.get('/dbcs/{identity}/history')
    def history(identity: str):
        return editor.history(identity)

    @router.post('/dbcs/{identity}/restore')
    def restore(identity: str, request: RestoreProject):
        target, text = editor.project(identity, request.revision)
        return editor.save(target['definition'], text, identity, request.base_revision)

    @router.get('/dbcs/{identity}/export')
    def export(identity: str, revision: Annotated[int | None, Query(ge=1)] = None):
        _, text = editor.project(identity, revision)
        return PlainTextResponse(text, headers={'Content-Disposition': 'attachment; filename="c4-definition.dbc"'})

    @router.get('/dbcs/{identity}/archive')
    def archive(identity: str):
        with store.connection() as db:
            db.execute('BEGIN')
            current, _ = editor.project(identity, db=db)
            revisions = [r['revision'] for r in db.execute('SELECT revision FROM dbc_revisions WHERE id=? ORDER BY revision', (identity,))]
            history = []
            for number in revisions:
                version, text = editor.project(identity, number, db)
                history.append(version | {'dbc_text': text})
            return JSONResponse({'schema_version': 1, 'project': current, 'history': history},
                                headers={'Content-Disposition': 'attachment; filename="c4-dbc-history.json"'})

    @router.get('/dumps')
    def dumps():
        return editor.dumps()

    @router.get('/decoder')
    def decoders():
        return editor.decoders()

    @router.put('/decoder')
    def set_decoder(request: DecoderBinding):
        return editor.set_decoder(request.channel, request.project_id)

    @router.post('/dumps/import', status_code=201)
    def import_dump(request: ImportDump):
        parsed = parse_dump(request.content, request.format)
        return editor.import_dump(request.filename, request.content, parsed, request.source)

    @router.post('/dumps/from-capture', status_code=201)
    def from_capture(request: FromCapture):
        with store.connection() as db:
            row = db.execute('''SELECT * FROM records WHERE kind='capture' AND device=? AND local_id=?
                AND file NOT IN (SELECT file FROM pending_deletions)''', (request.device_id, request.id)).fetchone()
            if row is None:
                raise KeyError('Capture not found')
            capture = store._decode(row)
        if not capture.get('raw_consent') or not capture.get('raw_entries'):
            raise ValueError('Capture has no consented timed raw frames')
        stream = io.StringIO(newline='')
        writer = csv.writer(stream)
        writer.writerow(['session', 'horodatage_ms', 'bus', 'type', 'donnees'])
        for entry in capture['raw_entries']:
            writer.writerow([f'{request.device_id}-{request.id}', entry['time'], entry['bus'], entry['kind'], entry['body']])
        text = stream.getvalue()
        return editor.import_dump(f'capture-{request.id}.csv', text, parse_dump(text, 'android_csv'), capture['source'])

    @router.get('/dumps/{identity}')
    def dump(identity: str):
        return editor.dump(identity)

    def filtered(identity, channel, frame_id=None, extended=None):
        dump = editor.dump(identity, rows=True)
        if channel not in dump['channels']:
            raise ValueError('Select a channel present in the dump')
        frames = [r for r in dump['frames'] if r['bus'] == channel and
                  (frame_id is None or r['can_id'] == frame_id) and
                  (extended is None or r['extended'] == extended)]
        return frames, [r for r in dump['markers'] if r['bus'] == channel]

    @router.get('/dumps/{identity}/frames')
    def frames(identity: str, channel: str,
               frame_id: Annotated[int | None, Query(ge=0, le=0x1fffffff)] = None,
               extended: bool | None = None,
               limit: Annotated[int, Query(ge=1, le=5000)] = 200,
               offset: Annotated[int, Query(ge=0)] = 0):
        rows, markers = filtered(identity, channel, frame_id, extended)
        return {'rows': rows[offset:offset + limit], 'markers': markers[offset:offset + limit],
                'total': len(rows), 'marker_total': len(markers),
                'has_more': offset + limit < max(len(rows), len(markers))}

    @router.get('/dumps/{identity}/source')
    def source(identity: str):
        return PlainTextResponse(editor.source(identity), headers={'Content-Disposition': 'attachment; filename="c4-dump.txt"'})

    @router.post('/dumps/{identity}/decode')
    def decode_dump(identity: str, request: DecodeDump):
        binding = editor.decoder(request.channel)
        _, text = editor.project(binding['project_id'], binding['revision'])
        database = load_dbc(text)
        messages = {(m.frame_id, m.is_extended_frame): m for m in database.messages}
        frames, markers = filtered(identity, request.channel, request.frame_id, request.extended)
        rows = []
        for frame in frames[request.offset:request.offset + request.limit]:
            message = messages.get((frame['can_id'], frame['extended']))
            row = frame | {'message': message.name if message else None, 'values': {}, 'labels': {},
                           'units': {}, 'status': 'unknown', 'error': None}
            if message:
                try:
                    row['values'], row['labels'] = decode_frame(message, bytes.fromhex(frame['data']))
                    row['units'] = {s.name: s.unit or '' for s in message.signals}
                    row['status'] = 'decoded'
                except Exception as error:
                    row['status'], row['error'] = 'error', str(error)[:200]
            rows.append(row)
        return {'rows': rows, 'total': len(frames), 'markers': markers[request.offset:request.offset + request.limit],
                'marker_total': len(markers), 'has_more': request.offset + request.limit < max(len(frames), len(markers)),
                'dbc': {k: binding[k] for k in ('project_id', 'revision', 'title')}}

    @router.post('/dumps/{identity}/link')
    def link(identity: str, request: Link):
        return editor.link(identity, request.project_id, request.revision, request.channel)

    @router.delete('/dumps/{identity}', status_code=204)
    def delete_dump(identity: str):
        editor.delete_dump(identity)
        return Response(status_code=204)

    @router.post('/preview')
    def preview(request: Preview):
        project, text = editor.project(request.project_id)
        if project['revision'] != request.base_revision:
            raise Conflict('DBC changed; reload before previewing')
        _, _, database = build_dbc(request.definition, text)
        message = next((m for m in database.messages if m.frame_id == request.frame_id and
                        m.is_extended_frame == request.extended), None)
        if message is None:
            raise ValueError('Selected identifier is absent from the draft DBC')
        frames, markers = filtered(request.dump_id, request.channel, request.frame_id, request.extended)
        rows, errors = [], []
        for frame in frames[request.offset:request.offset + request.limit]:
            try:
                values, labels = decode_frame(message, bytes.fromhex(frame['data']))
                rows.append({k: frame[k] for k in ('index', 'time_ms', 'data', 'session')} |
                            {'values': values, 'labels': labels})
            except Exception as error:
                errors.append({'index': frame['index'], 'reason': str(error)[:200]})
        return {'rows': rows, 'errors': errors, 'markers': markers[request.offset:request.offset + request.limit],
                'total': len(frames), 'marker_total': len(markers),
                'has_more': request.offset + request.limit < max(len(frames), len(markers)),
                'signal_names': [s.name for s in message.signals], 'used_revision': request.base_revision, 'draft': True}

    return router
