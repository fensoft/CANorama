"""Read-only backup access must never accept a client-selected device or path."""
import hashlib
import json
from importlib.util import find_spec
from types import SimpleNamespace
from uuid import UUID

import pytest
from pydantic import ValidationError

from app.dashboard_backups import dashboard_backup_router
from app.ownership import account_scope
from app.pairing import Pairing
from app.store import Store


def test_backup_tools_exist():
    assert find_spec('app.mcp_backups') is not None, 'Read-only dashboard backup tools are missing'


def test_local_export_inspection_is_pure_and_preserves_exact_checksum(tmp_path):
    import app.mcp_backups as module
    assert hasattr(module, 'inspect_local_dashboard'), 'Explicit local export inspection is missing'
    document = '\ufeff' + json.dumps({
        'format': 'CANorama.dashboard', 'version': 3, 'columns': 8, 'rows': 5,
        'sections': ['favorites'], 'widgets': [], 'overlays': [],
        'favoriteSignals': [{'dbc': 'a' * 64, 'bus': 'Confort', 'signal': '182:SPEED', 'name': 'Été 🚘'}],
    }, ensure_ascii=False, indent=2) + '\n'
    result = module.inspect_local_dashboard(document)
    assert result['sha256'] == hashlib.sha256(document.encode()).hexdigest()
    assert result['size'] == len(document.encode())
    assert result['sections'] == ['favorites']
    assert result['summary']['page_count'] == 0
    assert result['summary']['favorite_count'] == 1
    assert list(tmp_path.iterdir()) == []


@pytest.mark.parametrize('document', [None, {}, '/data/private.json', '{}',
                                     '{"format":"CANorama.dashboard","version":true}'])
def test_local_export_inspection_rejects_non_documents(document):
    import app.mcp_backups as module
    assert hasattr(module, 'inspect_local_dashboard'), 'Explicit local export inspection is missing'
    with pytest.raises(ValueError):
        module.inspect_local_dashboard(document)


@pytest.fixture
def backups(tmp_path):
    from app.mcp_backups import BackupTools
    store = Store(tmp_path)
    Pairing(store)
    dashboard_backup_router(store)
    with store.connection() as db:
        for owner, device in [('a' * 32, 'phone-a'), ('b' * 32, 'phone-b')]:
            db.execute('INSERT INTO paired_accounts VALUES (?,?,?,?,?)',
                       (owner, device, device, '{}', '2026-01-01T00:00:00Z'))
    return BackupTools(SimpleNamespace(store=store)), store


def save(store, device='phone-a', number=1, document=None):
    document = document or '\ufeff' + json.dumps({
        'format': 'CANorama.dashboard', 'version': 2, 'columns': 8, 'rows': 5,
        'pages': [{'id': 'home', 'name': 'Accueil été 🚘'}], 'selectedPage': 'home',
        'widgets': [{'id': 'speed', 'type': 'digital', 'source': {'key': 'speed'}}],
        'overlays': [], 'future': {'retain': '\\n é 🚘'},
    }, ensure_ascii=False, indent=2) + '\n'
    identity = str(UUID(int=number))
    with store.connection() as db:
        db.execute('INSERT INTO dashboard_backups VALUES (?,?,?,?,?,?,?,?)', (
            device, identity, 'Snapshot', '2026-01-01T00:00:00Z',
            len(document.encode()), hashlib.sha256(document.encode()).hexdigest(),
            '["pages","overlays"]', document))
    return identity, document


def call(tools, name, **args):
    model = tools.TOOLS[name][0]
    return getattr(tools, name)(model.model_validate(args))


def test_account_device_is_server_selected_and_same_uuid_is_isolated(backups):
    tools, store = backups
    identity, own = save(store)
    save(store, 'phone-b', document=own.replace('Accueil', 'Private B'))
    foreign, _ = save(store, 'phone-b', number=2)
    with account_scope('a' * 32):
        listed = call(tools, 'list_dashboard_backups')
        assert [x['id'] for x in listed['items']] == [identity]
        assert 'document' not in listed['items'][0]
        read = call(tools, 'read_dashboard_backup', backup_id=identity)
        assert read['text'] == own and 'Private B' not in str(read)
        with pytest.raises(KeyError):
            call(tools, 'read_dashboard_backup', backup_id=foreign)
    with account_scope('b' * 32):
        assert 'Private B' in call(tools, 'read_dashboard_backup', backup_id=identity)['text']


@pytest.mark.parametrize('owner', ['legacy', '', None, 'c' * 32])
def test_unattributed_and_missing_accounts_cannot_read_even_unpaired_backups(backups, owner):
    tools, store = backups
    identity, _ = save(store, 'historical-unpaired')
    save(store, 'phone-a')
    with account_scope(owner):
        result = call(tools, 'list_dashboard_backups')
        assert result['items'] == [] and result['total'] == 0
        assert result['next_offset'] is None
        assert result['unavailable_reason']
        with pytest.raises(KeyError):
            call(tools, 'read_dashboard_backup', backup_id=identity)


def test_account_deletion_immediately_revokes_backup_access(backups):
    tools, store = backups
    identity, _ = save(store)
    with store.connection() as db:
        db.execute('DELETE FROM paired_accounts WHERE id=?', ('a' * 32,))
    with account_scope('a' * 32):
        assert call(tools, 'list_dashboard_backups')['items'] == []
        with pytest.raises(KeyError):
            call(tools, 'read_dashboard_backup', backup_id=identity)


def test_real_pagination_goes_beyond_one_hundred_and_has_deterministic_ties(backups):
    tools, store = backups
    ids = [save(store, number=n)[0] for n in range(1, 106)]
    save(store, 'phone-b', number=106)
    with account_scope('a' * 32):
        first = call(tools, 'list_dashboard_backups', limit=100)
        second = call(tools, 'list_dashboard_backups', offset=first['next_offset'], limit=100)
    assert first['total'] == second['total'] == 105
    assert first['next_offset'] == 100 and second['next_offset'] is None
    assert [r['id'] for r in first['items'] + second['items']] == sorted(ids, reverse=True)


def test_exact_unicode_document_chunks_reassemble_to_stored_sha256(backups):
    tools, store = backups
    identity, original = save(store)
    parts, offset = [], 0
    with account_scope('a' * 32):
        while True:
            result = call(tools, 'read_dashboard_backup', backup_id=identity, offset=offset, limit=17)
            assert len(result['text']) <= 17
            assert result['total'] == len(original)
            assert result['size'] == len(original.encode())
            assert result['offset_unit'] == 'unicode_characters'
            parts.append(result['text'])
            if result['next_offset'] is None:
                break
            offset = result['next_offset']
        assert call(tools, 'read_dashboard_backup', backup_id=identity, offset=len(original) + 1)['text'] == ''
    assert ''.join(parts) == original
    assert hashlib.sha256(''.join(parts).encode()).hexdigest() == result['sha256']


def test_summary_counts_without_returning_unbounded_nested_fields(backups):
    tools, store = backups
    identity, _ = save(store)
    with account_scope('a' * 32):
        result = call(tools, 'read_dashboard_backup', backup_id=identity, view='summary')
    assert result['summary'] == {
        'format': 'CANorama.dashboard', 'version': 2, 'columns': 8, 'rows': 5,
        'page_count': 1, 'widget_count': 1, 'overlay_count': 0, 'favorite_count': 0,
    }
    assert 'text' not in result and 'future' not in str(result)


@pytest.mark.parametrize('name,args', [
    ('list_dashboard_backups', {'device_id': 'phone-b'}),
    ('list_dashboard_backups', {'offset': '0'}),
    ('list_dashboard_backups', {'limit': True}),
    ('list_dashboard_backups', {'limit': 101}),
    ('read_dashboard_backup', {'backup_id': '../secret'}),
    ('read_dashboard_backup', {'backup_id': str(UUID(int=1)), 'path': '/secret'}),
    ('read_dashboard_backup', {'backup_id': str(UUID(int=1)), 'limit': 32001}),
    ('read_dashboard_backup', {'backup_id': str(UUID(int=1)), 'offset': -1}),
])
def test_strict_bounded_schema_rejects_scope_path_and_type_overrides(backups, name, args):
    tools, _ = backups
    with pytest.raises(ValidationError):
        call(tools, name, **args)


def test_maximum_size_document_is_readable_in_bounded_chunks(backups):
    from app.dashboard_backups import MAX_DOCUMENT
    tools, store = backups
    _, base = save(store, number=2)
    # A legitimate 32 MiB backup, including insignificant trailing JSON whitespace.
    original = base + ' ' * (MAX_DOCUMENT - len(base.encode()))
    identity, _ = save(store, document=original)
    with account_scope('a' * 32):
        tail = call(tools, 'read_dashboard_backup', backup_id=identity,
                    offset=len(original) - 32001, limit=32000)
        assert tail['text'] == original[-32001:-1]
        assert len(tail['text']) == 32000 and tail['next_offset'] == len(original) - 1
        assert tail['size'] == MAX_DOCUMENT
        assert tail['sha256'] == hashlib.sha256(original.encode()).hexdigest()
