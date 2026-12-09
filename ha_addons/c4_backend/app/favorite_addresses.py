"""Account-scoped postal destinations, independent of dashboard signal favorites."""
import re
import hashlib
import json
import sqlite3
import unicodedata
import uuid
from datetime import datetime, timezone
from typing import Literal

from fastapi import APIRouter, HTTPException, Request, Response
from pydantic import model_validator

from .models import DeviceId, StrictModel
from .ownership import owner_id
from .store import Conflict

FAVORITE_PATH = '/api/v1/favorite-addresses'
FAVORITE_SYNC_PATH = FAVORITE_PATH + '/sync'
MAX_FAVORITE_OPERATION = 8192


def normalized_name(value):
    # Match Android VoiceCommands.normalize: French lowercase, NFD, remove
    # all marks, then turn every non-letter/number run into one space.
    value = unicodedata.normalize('NFD', value.lower().replace('œ', 'oe'))
    value = ''.join(c for c in value if not unicodedata.category(c).startswith('M'))
    return ' '.join(''.join(c if unicodedata.category(c)[0] in ('L', 'N') else ' '
                            for c in value).split())


class FavoriteAddress(StrictModel):
    name: str
    address: str
    enabled: bool = True

    @model_validator(mode='after')
    def valid(self):
        for field, maximum in (('name', 80), ('address', 500)):
            value = getattr(self, field)
            if any(unicodedata.category(c).startswith('C') for c in value):
                raise ValueError('Control characters are not allowed')
            value = ' '.join(value.split())
            if not 1 <= len(value) <= maximum:
                raise ValueError(f'{field} must have 1..{maximum} characters')
            setattr(self, field, value)
        if not normalized_name(self.name):
            raise ValueError('Name must contain a letter or number')
        if re.search(r'[A-Za-z][A-Za-z0-9+.-]*:|//|www\.|(?:[A-Za-z0-9-]+\.)+[A-Za-z]{2,63}/', self.address, re.I):
            raise ValueError('Enter a plain address or place, not a URL')
        return self


class FavoriteOperation(StrictModel):
    device_id: DeviceId
    operation_id: str
    id: str
    action: Literal['add', 'edit', 'remove']
    # Keep the original value for the receipt digest, before whitespace cleanup.
    value: dict | None

    @model_validator(mode='after')
    def valid(self):
        for value in (self.id, self.operation_id):
            try:
                if str(uuid.UUID(value)) != value:
                    raise ValueError()
            except ValueError:
                raise ValueError('Canonical UUID required') from None
        if self.action == 'remove':
            if self.value is not None:
                raise ValueError('Remove requires null value')
        else:
            FavoriteAddress.model_validate(self.value)
        return self


class FavoriteAddresses:
    def __init__(self, store):
        self.store = store
        with store.connection() as db:
            db.executescript('''
                CREATE TABLE IF NOT EXISTS favorite_addresses (
                    owner_id TEXT NOT NULL, id TEXT NOT NULL, name TEXT NOT NULL,
                    name_key TEXT NOT NULL, address TEXT NOT NULL, enabled INTEGER NOT NULL,
                    updated_at TEXT NOT NULL, PRIMARY KEY(owner_id,id), UNIQUE(owner_id,name_key));
                CREATE TABLE IF NOT EXISTS favorite_address_revisions (
                    owner_id TEXT PRIMARY KEY, revision INTEGER NOT NULL);
                CREATE TABLE IF NOT EXISTS favorite_address_operations (
                    owner_id TEXT NOT NULL, device_id TEXT NOT NULL,
                    operation_id TEXT NOT NULL, digest TEXT NOT NULL,
                    PRIMARY KEY(owner_id,device_id,operation_id));
            ''')

    @staticmethod
    def row(row):
        return {**{k: row[k] for k in ('id', 'name', 'address', 'updated_at')}, 'enabled': bool(row['enabled'])}

    def list(self, device_id):
        with self.store.connection() as db:
            db.execute('BEGIN')
            return self.snapshot(db, owner_id.get() or '', device_id)

    def snapshot(self, db, owner, device_id):
        revision = db.execute('SELECT revision FROM favorite_address_revisions WHERE owner_id=?', (owner,)).fetchone()
        rows = db.execute('SELECT * FROM favorite_addresses WHERE owner_id=? ORDER BY name_key,id', (owner,))
        return {'device_id': device_id, 'revision': revision[0] if revision else 0,
                'items': [self.row(row) for row in rows]}

    def apply(self, db, owner, identity, value, action, browser=False):
        exists = db.execute('SELECT 1 FROM favorite_addresses WHERE owner_id=? AND id=?', (owner, identity)).fetchone()
        if action == 'add':
            if exists:
                raise Conflict('Favorite address identifier already exists')
            if db.execute('SELECT COUNT(*) FROM favorite_addresses WHERE owner_id=?', (owner,)).fetchone()[0] >= 200:
                raise Conflict('Maximum 200 favorite addresses per account')
        elif not exists:
            if browser:
                raise HTTPException(404, 'Favorite address not found')
            if action == 'edit':
                raise Conflict('Favorite address no longer exists')
            return  # Removing an absent row is a confirmed, harmless no-op.
        if action == 'remove':
            db.execute('DELETE FROM favorite_addresses WHERE owner_id=? AND id=?', (owner, identity))
        else:
            updated = datetime.now(timezone.utc).isoformat()
            key = normalized_name(value.name)
            try:
                if action == 'add':
                    db.execute('INSERT INTO favorite_addresses VALUES (?,?,?,?,?,?,?)',
                               (owner, identity, value.name, key, value.address, int(value.enabled), updated))
                else:
                    db.execute('UPDATE favorite_addresses SET name=?,name_key=?,address=?,enabled=?,updated_at=? WHERE owner_id=? AND id=?',
                               (value.name, key, value.address, int(value.enabled), updated, owner, identity))
            except sqlite3.IntegrityError:
                raise Conflict('A favorite address already has this name') from None
        db.execute('''INSERT INTO favorite_address_revisions VALUES (?,1)
                      ON CONFLICT(owner_id) DO UPDATE SET revision=revision+1''', (owner,))
        if action != 'remove':
            return self.row(db.execute('SELECT * FROM favorite_addresses WHERE owner_id=? AND id=?', (owner, identity)).fetchone())

    def mutate(self, identity=None, value=None, delete=False):
        owner = owner_id.get() or ''
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            action = 'remove' if delete else 'edit' if identity is not None else 'add'
            if identity is None:
                identity = str(uuid.uuid4())
            else:
                try:
                    valid = str(uuid.UUID(identity)) == identity
                except ValueError:
                    valid = False
                if not valid:
                    raise HTTPException(404, 'Favorite address not found')
            return self.apply(db, owner, identity, value, action, browser=True)

    def sync(self, operation):
        owner = owner_id.get() or ''
        canonical = json.dumps(operation.model_dump(), sort_keys=True, separators=(',', ':'), ensure_ascii=False, allow_nan=False)
        digest = hashlib.sha256(canonical.encode('utf-8')).hexdigest()
        identity = (owner, operation.device_id, operation.operation_id)
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            receipt = db.execute('''SELECT digest FROM favorite_address_operations
                                    WHERE owner_id=? AND device_id=? AND operation_id=?''', identity).fetchone()
            if receipt:
                if receipt['digest'] != digest:
                    raise Conflict('Operation identifier already used with a different payload')
            else:
                value = FavoriteAddress.model_validate(operation.value) if operation.value is not None else None
                self.apply(db, owner, operation.id, value, operation.action)
                db.execute('INSERT INTO favorite_address_operations VALUES (?,?,?,?)', (*identity, digest))
            return {'operation_id': operation.operation_id,
                    'snapshot': self.snapshot(db, owner, operation.device_id)}


def favorite_address_router(store):
    favorites = FavoriteAddresses(store)
    router = APIRouter()

    @router.get(FAVORITE_PATH)
    def listing(request: Request):
        values = request.query_params.getlist('device_id')
        if (set(request.query_params) - {'device_id'} or len(values) > 1
                or (values and not re.fullmatch(r'[A-Za-z0-9_-]{1,64}', values[0]))):
            raise HTTPException(422, 'Invalid device_id query')
        return favorites.list(values[0] if values else None)

    @router.post(FAVORITE_PATH, status_code=201)
    def create(value: FavoriteAddress):
        return favorites.mutate(value=value)

    @router.post(FAVORITE_SYNC_PATH)
    def sync(operation: FavoriteOperation, request: Request):
        if request.query_params:
            raise HTTPException(422, 'Unexpected query')
        return favorites.sync(operation)

    @router.put(FAVORITE_PATH + '/{identity}')
    def update(identity: str, value: FavoriteAddress):
        return favorites.mutate(identity, value)

    @router.delete(FAVORITE_PATH + '/{identity}', status_code=204)
    def delete(identity: str):
        favorites.mutate(identity, delete=True)
        return Response(status_code=204)

    return router
