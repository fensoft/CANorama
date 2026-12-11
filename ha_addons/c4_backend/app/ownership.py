"""Server-selected account scope; None is reserved for internal maintenance."""
from contextlib import contextmanager
from contextvars import ContextVar

owner_id = ContextVar('c4_account_owner', default=None)
mcp_account_ids = ContextVar('c4_mcp_account_ids', default=())


@contextmanager
def mcp_grant_scope(identities):
    """Carry MCP grants without widening the active single-account SQL scope."""
    marker = mcp_account_ids.set(tuple(identities))
    try:
        yield
    finally:
        mcp_account_ids.reset(marker)


@contextmanager
def account_scope(identity):
    marker = owner_id.set(identity)
    try:
        yield
    finally:
        owner_id.reset(marker)


def clause(alias=''):
    identity = owner_id.get()
    return ('', ()) if identity is None else (f' AND {alias}owner_id=?', (identity,))
