"""Read immutable CANorama snapshots already consented to add-on storage.

No filesystem discovery/import or access to Android's private preferences occurs.
The backup schema records a device, not an owner. Only a paired account can
prove ownership of its device snapshots.
"""
import hashlib
import json
from typing import Literal

from pydantic import Field, field_validator

from .dashboard_backups import MAX_DOCUMENT, document_sections, identifier
from .dbc_models import Strict
from .ownership import owner_id


class BackupList(Strict):
    offset: int = Field(default=0, ge=0, le=100_000_000)
    limit: int = Field(default=50, ge=1, le=100)


class BackupRead(Strict):
    backup_id: str = Field(min_length=36, max_length=36)
    view: Literal['document', 'summary'] = 'document'
    offset: int = Field(default=0, ge=0, le=MAX_DOCUMENT)
    limit: int = Field(default=16000, ge=1, le=32000)

    @field_validator('backup_id')
    @classmethod
    def valid_identifier(cls, value):
        return identifier(value)


METADATA = 'id,device_id,name,created_at,size,sha256,sections'
UNAVAILABLE = ('No attributable dashboard backup scope. Only an existing paired account can read '
               'its device snapshots.')


def metadata(row):
    result = {key: row[key] for key in METADATA.split(',')}
    result['sections'] = json.loads(result['sections'])
    return result


def _summary(root, sections):
    result = {key: root[key] for key in ('format', 'version', 'columns', 'rows')}
    return result | {
        'page_count': len(root.get('pages', [{'id': 'home'}])) if 'pages' in sections else 0,
        'widget_count': len(root['widgets']), 'overlay_count': len(root['overlays']),
        'favorite_count': len(root.get('favoriteSignals', [])),
    }


def inspect_local_dashboard(document_text):
    """Validate explicitly supplied exported JSON, without accessing any file.

    This describes a snapshot, not current Android state. It neither persists the
    document nor grants it an owner. The caller must handle explicit import and
    owner selection separately. Hash the exact original UTF-8 bytes, including
    BOM/whitespace, just as Android/cloud do; never normalize the signed string.
    """
    if not isinstance(document_text, str):
        raise ValueError('Expected exported dashboard JSON text')
    sections = document_sections(document_text)
    raw = document_text.encode('utf-8')
    root = json.loads(document_text.lstrip('\ufeff'))
    return {'size': len(raw), 'sha256': hashlib.sha256(raw).hexdigest(),
            'sections': sections, 'summary': _summary(root, sections)}


class BackupTools:
    TOOLS = {
        'list_dashboard_backups': (BackupList,
            'List saved CANorama dashboard snapshots for the configured paired account only. '
            'Real pagination via next_offset includes snapshots beyond the Android API first 100. '
            'No live Android or local filesystem access.'),
        'read_dashboard_backup': (BackupRead,
            'Read an account-owned CANorama snapshot as bounded exact JSON text chunks, or a compact '
            'parsed summary. Document offsets/limits are Unicode characters; concatenate text without '
            'changes and verify SHA-256 over UTF-8 bytes. Includes complete page/widget/source/overlay/'
            'favorite configuration through text pagination, up to 32 MiB. Never reads Android live settings.'),
    }

    def __init__(self, editor):
        self.editor = editor

    @staticmethod
    def _device(db):
        identity = owner_id.get()
        if not identity:
            return None
        row = db.execute('SELECT device_id FROM paired_accounts WHERE id=?', (identity,)).fetchone()
        return row['device_id'] if row else None

    def list_dashboard_backups(self, args):
        with self.editor.store.connection() as db:
            # Resolve scope and read in the same snapshot, including account revocation.
            db.execute('BEGIN')
            device = self._device(db)
            if device is None:
                return {'items': [], 'total': 0, 'next_offset': None,
                        'unavailable_reason': UNAVAILABLE}
            total = db.execute('SELECT COUNT(*) FROM dashboard_backups WHERE device_id=?',
                               (device,)).fetchone()[0]
            rows = db.execute('SELECT ' + METADATA + ''' FROM dashboard_backups
                WHERE device_id=? ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?''',
                              (device, args.limit, args.offset)).fetchall()
        end = args.offset + args.limit
        return {'items': [metadata(row) for row in rows], 'total': total,
                'next_offset': end if end < total else None}

    def read_dashboard_backup(self, args):
        with self.editor.store.connection() as db:
            db.execute('BEGIN')
            device = self._device(db)
            if device is None:
                raise KeyError('Backup not found')
            row = db.execute('SELECT ' + METADATA + ''',document FROM dashboard_backups
                WHERE device_id=? AND id=?''', (device, args.backup_id)).fetchone()
        if row is None:
            raise KeyError('Backup not found')
        result = metadata(row)
        document = row['document']
        if args.view == 'summary':
            root = json.loads(document.lstrip('\ufeff'))
            result['summary'] = _summary(root, result['sections'])
            return result
        end = args.offset + args.limit
        return result | {'text': document[args.offset:end], 'offset': args.offset,
                         'offset_unit': 'unicode_characters', 'total': len(document),
                         'next_offset': end if end < len(document) else None}
