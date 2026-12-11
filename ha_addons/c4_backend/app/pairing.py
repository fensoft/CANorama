"""Volatile pairing inbox and durable device authorizations. Never store raw tokens."""
import hashlib
import json
import re
import secrets
import threading
import time
import uuid
from collections import OrderedDict, deque
from datetime import datetime, timezone

from fastapi import APIRouter, HTTPException, Request, Response
from pydantic import BaseModel, ConfigDict, Field
from .ownership import owner_id


def digest(token):
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def ingress(scope):
    # Supervisor is the only trusted Ingress peer. Browser-supplied headers alone
    # are not authentication. The runner disables forwarded-header rewriting.
    headers = dict(scope.get("headers", []))
    return (scope.get("client", (None,))[0] == "172.30.32.2"
            and bool(headers.get(b"x-ingress-path")))


class DeviceInfo(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)
    device_id: str = Field(min_length=1, max_length=128, pattern=r"^[A-Za-z0-9._:-]+$")
    device_name: str = Field(min_length=1, max_length=256)
    manufacturer: str = Field(default="", max_length=128)
    model: str = Field(default="", max_length=128)
    android_version: str = Field(default="", max_length=64)
    app_version: str = Field(default="", max_length=64)


class AccountSelection(BaseModel):
    account_id: str = Field(min_length=1, max_length=128)


class Pairing:
    def __init__(self, store):
        self.store = store
        self.lock = threading.RLock()
        self.requests = OrderedDict()
        self.sessions = OrderedDict()
        self.recent_submissions = deque()
        with store.connection() as db:
            db.execute("""CREATE TABLE IF NOT EXISTS paired_accounts (
                id TEXT PRIMARY KEY, device_id TEXT UNIQUE NOT NULL,
                token_digest TEXT UNIQUE NOT NULL, metadata TEXT NOT NULL,
                accepted_at TEXT NOT NULL)""")

    @staticmethod
    def account(row):
        import json
        return {**json.loads(row["metadata"]), "id": row["id"], "accepted_at": row["accepted_at"]}

    def accounts(self):
        with self.store.connection() as db:
            return [self.account(r) for r in db.execute("SELECT * FROM paired_accounts ORDER BY accepted_at DESC")]

    def expire(self):
        now = time.monotonic()
        for key in [k for k, v in self.requests.items() if now - v["started"] >= 600]:
            del self.requests[key]
        for key in [k for k, v in self.sessions.items() if now - v[1] >= 86400]:
            del self.sessions[key]

    def device_account(self, token):
        with self.store.connection() as db:
            row = db.execute("SELECT * FROM paired_accounts WHERE token_digest=?", (digest(token),)).fetchone()
            return self.account(row) if row else None

    def browser_authorized(self, token):
        with self.lock:
            self.expire()
            session = self.sessions.get(digest(token))
            if not session:
                return False
            with self.store.connection() as db:
                return db.execute("SELECT 1 FROM paired_accounts WHERE id=?", (session[0],)).fetchone() is not None

    def principal(self, token):
        with self.lock:
            if self.browser_authorized(token):
                identity = self.sessions[digest(token)][0]
                with self.store.connection() as db:
                    row = db.execute('SELECT device_id FROM paired_accounts WHERE id=?', (identity,)).fetchone()
                return ("browser", row['device_id'], identity)
        account = self.device_account(token)
        return ("device", account["device_id"], account['id']) if account else None

    def status(self, token):
        with self.lock:
            self.expire()
            account = self.device_account(token)
            if account:
                return {"id": account["id"], "status": "accepted", "account": account}
            request = self.requests.get(digest(token))
            if not request:
                raise HTTPException(404, "Demande expirée ou oubliée ; générez une nouvelle demande.")
            # A newer acceptance for this device supersedes an older token.
            return {"id": request["id"], "status": "rejected" if request["status"] == "accepted" else request["status"]}

    def submit(self, token, info):
        with self.lock:
            self.expire()
            if self.device_account(token) or digest(token) in self.requests:
                return self.status(token), False
            now = time.monotonic()
            while self.recent_submissions and now - self.recent_submissions[0] >= 60:
                self.recent_submissions.popleft()
            if len(self.recent_submissions) >= 30:
                raise HTTPException(429, "Trop de nouvelles demandes ; réessayez dans une minute.", headers={"Retry-After": "60"})
            self.recent_submissions.append(now)
            while len(self.requests) >= 10:
                self.requests.popitem(last=False)
            request = {**info, "id": uuid.uuid4().hex, "status": "pending",
                       "requested_at": datetime.now(timezone.utc).isoformat(), "started": time.monotonic()}
            self.requests[digest(token)] = request
            return {"id": request["id"], "status": "pending"}, True

    def listing(self):
        with self.lock:
            self.expire()
            return {"accounts": self.accounts(), "requests": [
                {k: v for k, v in r.items() if k != "started"}
                for r in reversed(self.requests.values())]}

    def decide(self, request_id, accept):
        import json
        with self.lock:
            self.expire()
            for token_digest, item in self.requests.items():
                if item["id"] != request_id:
                    continue
                if item["status"] != "pending":
                    raise HTTPException(409, "Cette demande a déjà été traitée.")
                if not accept:
                    item["status"] = "rejected"
                    return {"id": request_id, "status": "rejected"}
                metadata = {k: item[k] for k in DeviceInfo.model_fields}
                with self.store.connection() as db:
                    old = db.execute("SELECT id FROM paired_accounts WHERE device_id=?", (item["device_id"],)).fetchone()
                    account_id = old["id"] if old else request_id
                    db.execute("""INSERT INTO paired_accounts VALUES (?,?,?,?,?)
                        ON CONFLICT(device_id) DO UPDATE SET token_digest=excluded.token_digest,
                        metadata=excluded.metadata, accepted_at=excluded.accepted_at""",
                        (account_id, item["device_id"], token_digest, json.dumps(metadata), datetime.now(timezone.utc).isoformat()))
                    row = db.execute("SELECT * FROM paired_accounts WHERE id=?", (account_id,)).fetchone()
                item["status"] = "accepted"
                return self.account(row)
            raise HTTPException(404, "Demande expirée ou inconnue.")

    def login(self, account_id):
        with self.lock:
            if not any(a["id"] == account_id for a in self.accounts()):
                raise HTTPException(404, "Compte introuvable.")
            self.expire()
            while len(self.sessions) >= 128:
                self.sessions.popitem(last=False)
            token = secrets.token_urlsafe(32)
            self.sessions[digest(token)] = (account_id, time.monotonic())
            return {"token": token}


def pairing_router(pairing):
    router = APIRouter(prefix="/api/v1")

    @router.get('/session')
    def session_context():
        # ApiBoundary selects the authenticated browser's scope. Never accept a
        # caller account/device ID or expose the pairing inventory here.
        identity = owner_id.get()
        if not identity:
            raise HTTPException(401, 'Session account unavailable')
        with pairing.store.connection() as db:
            row = db.execute('SELECT metadata FROM paired_accounts WHERE id=?', (identity,)).fetchone()
        if row is None:
            raise HTTPException(401, 'Session account unavailable')
        return {'account': {'id': identity, 'device_name': json.loads(row['metadata'])['device_name']}}

    def candidate(request):
        value = request.headers.get("authorization", "")[7:]
        if not re.fullmatch(r"[A-Za-z0-9_-]{32,256}", value):
            raise HTTPException(422, "Générez un token aléatoire d’au moins 32 caractères.")
        return value

    @router.post("/pairing/requests")
    def submit(info: DeviceInfo, request: Request, response: Response):
        result, created = pairing.submit(candidate(request), info.model_dump())
        response.status_code = 201 if created else 200
        return result

    @router.post("/pairing/status")
    def status(request: Request):
        return pairing.status(candidate(request))

    @router.get("/access")
    def listing():
        return pairing.listing()

    @router.post("/access/requests/{request_id}/accept")
    def accept(request_id: str):
        return pairing.decide(request_id, True)

    @router.post("/access/requests/{request_id}/reject")
    def reject(request_id: str):
        return pairing.decide(request_id, False)

    @router.post("/access/login")
    def login(selection: AccountSelection):
        return pairing.login(selection.account_id)

    return router
