"""Privileged HA review/coverage routes; never relay these as public MCP APIs."""
import hashlib
import json
from contextlib import contextmanager
from typing import Annotated, Literal

from fastapi import APIRouter, Query

from .dbc_models import Strict
from .mcp_coverage import Coverage, CoverageTools
from .mcp_proposals import ProposalStore
from .ownership import account_scope


class ProposalDecision(Strict):
    decision: Literal['accept', 'reject']


def receipt_for_ui(receipt):
    if not receipt:
        return None
    result = dict(receipt)
    if isinstance(receipt.get('artifact'), str):
        result['artifact'] = {'kind': receipt['artifact'], **{k: receipt[k] for k in
            ('backup_id', 'project_id', 'revision', 'sha256') if k in receipt}}
    return result


def mcp_research_router(manager, editor):
    router = APIRouter(prefix='/api/v1/mcp-admin/research/accounts/{account_id}')
    proposals = ProposalStore(editor)
    coverage = CoverageTools(editor)

    @contextmanager
    def selected(identity):
        # Caller must already be an administrator/Ingress; no device/AI token
        # can use this selection to cross the MCP bearer account boundary.
        with manager.store.connection() as db:
            owner = manager._owner(db, identity)
        with account_scope(owner):
            yield

    @router.get('/proposals')
    def listing(account_id: str, offset: Annotated[int, Query(ge=0, le=100_000_000)] = 0,
                limit: Annotated[int, Query(ge=1, le=100)] = 25,
                status: Literal['pending', 'accepted', 'rejected'] | None = None):
        with selected(account_id):
            return proposals.list(offset, limit, status)

    @router.get('/proposals/{proposal_id}')
    def detail(account_id: str, proposal_id: str):
        with selected(account_id):
            record = proposals.read(proposal_id)
            proposal, diff = record['proposal'], record['diff']
            return record | {'rationale': proposal['rationale'], 'evidence': proposal['evidence'],
                'payload': {k: proposal[k] for k in ('document', 'messages') if proposal.get(k) is not None},
                'comparison': {'items': diff['changes'], 'total': diff['change_total'],
                               'truncated': diff['changes_truncated'], 'counts': diff['counts']},
                'receipt': receipt_for_ui(record['decision_receipt'])}

    @router.post('/proposals/{proposal_id}/decision')
    def decide(account_id: str, proposal_id: str, payload: ProposalDecision):
        with selected(account_id):
            return receipt_for_ui(proposals.decide(proposal_id, payload.decision == 'accept'))

    @router.get('/dumps')
    def dumps(account_id: str, offset: Annotated[int, Query(ge=0, le=100_000_000)] = 0,
              limit: Annotated[int, Query(ge=1, le=200)] = 200):
        with selected(account_id):
            items = editor.dumps()
            end = offset + limit
            return {'items': items[offset:end], 'total': len(items), 'next_offset': end if end < len(items) else None}

    @router.post('/coverage')
    def report(account_id: str, payload: Coverage):
        with selected(account_id):
            result = coverage.dbc_coverage(payload)
            snapshot = {k: result[k] for k in ('dbc', 'snapshots', 'filters')}
            identity = hashlib.sha256(json.dumps(snapshot, sort_keys=True, ensure_ascii=False,
                                                  separators=(',', ':'), allow_nan=False).encode('utf-8')).hexdigest()
            warnings = [result['interpretation']]
            for item in result['snapshots']:
                origin = item.get('origin') or {}
                if origin.get('complete') is False:
                    warnings.append(f"Capture {item['dump_id']} en cours d’envoi : "
                                    f"{origin.get('received_chunks', '?')}/{origin.get('chunk_count', '?')} fragments.")
                warnings.extend(f"Capture {item['dump_id']} : {warning}" for warning in item.get('warnings', []))
                if item.get('warnings_truncated'):
                    warnings.append(f"Capture {item['dump_id']} : avertissements abrégés ({item['warning_total']} au total).")
            return result | {'snapshot_hash': identity, 'warnings': warnings}

    return router
