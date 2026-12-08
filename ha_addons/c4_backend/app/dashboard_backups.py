"""Immutable dashboard snapshots. Never normalize the signed document string."""
import hashlib
import json
import re
import uuid
from datetime import datetime, timezone
from typing import Annotated

from fastapi import APIRouter, HTTPException, Response
from pydantic import Field, model_validator

from .models import DeviceId, StrictModel
from .store import Conflict

MAX_DOCUMENT = 32 * 1024 * 1024
MAX_ENVELOPE = 64 * 1024 * 1024 + 65536
BASE_PATH = '/api/v1/dashboard-backups'


def backup_path(path):
    return path == BASE_PATH or bool(re.fullmatch(BASE_PATH + r'/[0-9a-fA-F-]{36}', path))


def identifier(value):
    try:
        if str(uuid.UUID(value)) != value:
            raise ValueError()
    except (ValueError, AttributeError):
        raise ValueError('Invalid backup UUID') from None
    return value


def invalid_constant(_):
    raise ValueError('Invalid JSON number')


def document_sections(document):
    try:
        raw = document.encode('utf-8')
        if len(raw) > MAX_DOCUMENT:
            raise ValueError()
        root = json.loads(document.lstrip('\ufeff'), parse_constant=invalid_constant)
        if not isinstance(root, dict) or root.get('format') != 'CANorama.dashboard':
            raise ValueError()
        if type(root.get('version')) is not int or root['version'] not in (1, 2, 3):
            raise ValueError()
        if type(root.get('columns')) is not int or root['columns'] != 8 or type(root.get('rows')) is not int or root['rows'] != 5:
            raise ValueError()
        has_favorites = 'favoriteSignals' in root
        sections = root.get('sections', ['pages', 'overlays'] + (['favorites'] if has_favorites else []))
        if not isinstance(sections, list) or not 1 <= len(sections) <= 3 or any(type(s) is not str or s not in ('pages', 'overlays', 'favorites') for s in sections) or len(set(sections)) != len(sections):
            raise ValueError()
        if has_favorites != ('favorites' in sections) or (has_favorites and root['version'] != 3):
            raise ValueError()
        if has_favorites:
            favorites = root['favoriteSignals']
            if not isinstance(favorites, list) or len(favorites) > 2048:
                raise ValueError()
            identities = set()
            for entry in favorites:
                if not isinstance(entry, dict) or any(not isinstance(entry.get(k), str) or not entry[k].strip() or len(entry[k].encode('utf-16-le'))//2 > limit for k, limit in (('dbc',64),('bus',64),('signal',256),('name',128))):
                    raise ValueError()
                identity = (entry['dbc'], entry['bus'], entry['signal'])
                if not re.fullmatch('[0-9a-f]{64}', entry['dbc']) or entry['bus'] not in ('Confort','Chargeur CD') or identity in identities:
                    raise ValueError()
                identities.add(identity)
        for key in ('widgets', 'overlays'):
            if not isinstance(root.get(key), list) or any(not isinstance(i, dict) for i in root[key]):
                raise ValueError()
        if ('pages' not in sections and root['widgets']) or ('overlays' not in sections and root['overlays']):
            raise ValueError()
        pages = {'home'}
        if root['version'] >= 2 and 'pages' in sections:
            values = root.get('pages')
            if not isinstance(values, list) or not 1 <= len(values) <= 2624 or any(not isinstance(p, dict) or not isinstance(p.get('id'), str) or not 1 <= len(p['id']) <= 128 for p in values):
                raise ValueError()
            pages = {p['id'] for p in values}
            if len(pages) != len(values) or root.get('selectedPage') not in pages:
                raise ValueError()
        if len(root['widgets']) > min(2560, 40 * len(pages)) or len(root['overlays']) > 64:
            raise ValueError()
        occupied, ids = set(), set()
        for overlay, items in ((False, root['widgets']), (True, root['overlays'])):
            for item in items:
                item_id = item.get('id')
                if not isinstance(item_id, str) or not 1 <= len(item_id) <= 128 or item_id in ids:
                    raise ValueError()
                # The renderer catalogue remains Android-owned; check its shape
                # without rewriting or maintaining a second widget-type registry.
                if not isinstance(item.get('type'), str) or not 1 <= len(item['type']) <= 64:
                    raise ValueError()
                ids.add(item_id)
                dims = [item.get(k, default) for k, default in (('x', 0), ('y', 0), ('w', 1), ('h', 1))]
                x, y, w, h = dims
                if any(type(n) is not int for n in dims) or not (0 <= x < 8 and 0 <= y < 5 and 1 <= w <= 8 and 1 <= h <= 5):
                    raise ValueError()
                if not overlay:
                    page = item.get('page', 'home')
                    if page not in pages or x+w > 8 or y+h > 5:
                        raise ValueError()
                    cells = {(page, a, b) for a in range(x, x+w) for b in range(y, y+h)}
                    if occupied & cells:
                        raise ValueError()
                    occupied |= cells
        positions = root.get('overlayPositions', {})
        if not isinstance(positions, dict) or ('overlays' not in sections and positions):
            raise ValueError()
        overlay_ids = {i['id'] for i in root['overlays']}
        anchors = {'top_left','top_center','top_right','center_left','center',
                   'center_right','bottom_left','bottom_center','bottom_right'}
        for key, position in positions.items():
            if key not in overlay_ids or not isinstance(position, dict) or position.get('anchor') not in anchors:
                raise ValueError()
            for axis in ('x', 'y'):
                value = position.get(axis, 0)
                if type(value) not in (int, float) or not 0 <= value <= 1:
                    raise ValueError()
        return [s for s in ('pages', 'overlays', 'favorites') if s in sections]
    except (ValueError, TypeError, UnicodeError, RecursionError):
        raise ValueError('Invalid dashboard document or document exceeds 32 MiB') from None


class DashboardBackup(StrictModel):
    id: str
    device_id: DeviceId
    name: Annotated[str, Field(min_length=1, max_length=80)]
    document: str
    sha256: Annotated[str, Field(pattern=r'^[0-9a-f]{64}$')]

    @model_validator(mode='after')
    def valid(self):
        identifier(self.id)
        document_sections(self.document)
        if hashlib.sha256(self.document.encode('utf-8')).hexdigest() != self.sha256:
            raise ValueError('Dashboard checksum mismatch')
        return self


def dashboard_backup_router(store):
    router = APIRouter()
    with store.connection() as db:
        db.executescript('''CREATE TABLE IF NOT EXISTS dashboard_backups (
            device_id TEXT NOT NULL, id TEXT NOT NULL, name TEXT NOT NULL,
            created_at TEXT NOT NULL, size INTEGER NOT NULL, sha256 TEXT NOT NULL,
            sections TEXT NOT NULL, document TEXT NOT NULL, PRIMARY KEY(device_id,id));
            CREATE INDEX IF NOT EXISTS dashboard_backups_created
            ON dashboard_backups(device_id,created_at DESC);''')

    @router.post(BASE_PATH)
    def put_backup(payload: DashboardBackup, response: Response):
        with store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            old = db.execute('SELECT name,document,sha256 FROM dashboard_backups WHERE device_id=? AND id=?',
                             (payload.device_id, payload.id)).fetchone()
            if old:
                if (old['name'], old['document'], old['sha256']) != (payload.name, payload.document, payload.sha256):
                    raise Conflict('Backup identifier already used with different content')
            else:
                db.execute('INSERT INTO dashboard_backups VALUES (?,?,?,?,?,?,?,?)',
                           (payload.device_id, payload.id, payload.name,
                            datetime.now(timezone.utc).isoformat(timespec='microseconds').replace('+00:00', 'Z'),
                            len(payload.document.encode('utf-8')), payload.sha256,
                            json.dumps(document_sections(payload.document)), payload.document))
        response.status_code = 200 if old else 201
        return {'id':payload.id, 'sha256':payload.sha256, 'created':not bool(old)}

    @router.get(BASE_PATH)
    def list_backups(device_id: DeviceId):
        with store.connection() as db:
            rows = db.execute('''SELECT id,device_id,name,created_at,size,sha256,sections FROM dashboard_backups
                WHERE device_id=? ORDER BY created_at DESC,id DESC LIMIT 100''', (device_id,)).fetchall()
        return {'items': [{**dict(row), 'sections':json.loads(row['sections'])} for row in rows]}

    @router.get(BASE_PATH+'/{backup_id}')
    def get_backup(backup_id: str, device_id: DeviceId):
        identifier(backup_id)
        with store.connection() as db:
            row = db.execute('''SELECT id,device_id,name,created_at,sha256,document FROM dashboard_backups
                WHERE device_id=? AND id=?''', (device_id, backup_id)).fetchone()
        if row is None:
            raise HTTPException(404, 'Backup not found')
        return dict(row)

    return router
