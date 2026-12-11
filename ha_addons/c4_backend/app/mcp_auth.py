"""Account-scoped MCP grants and OAuth code/PKCE authorization server.

Only the Ingress/admin management plane approves a grant. Public endpoints cannot
choose an owner. Tokens and authorization tickets/codes are stored as SHA-256 only.
"""
import base64
import hashlib
import hmac
import json
import re
import secrets
import time
import uuid
from collections import deque
from urllib.parse import parse_qsl, urlencode, urlsplit, urlunsplit

SCOPE = 'canorama.read'
# Accepted only as an alias for previously issued clients and credentials.
PREVIOUS_PROPOSALS_SCOPE = 'canorama.proposals'
PUBLIC_MCP = '/api/c4_vts/mcp'
PUBLIC_OAUTH = '/api/c4_vts/oauth'
RESOURCE_METADATA = '/.well-known/oauth-protected-resource/api/c4_vts/mcp'
SERVER_METADATA = '/.well-known/oauth-authorization-server/api/c4_vts/oauth'


def scopes(value):
    if not isinstance(value, str) or len(value) > 128:
        raise ValueError('invalid_scope')
    requested = set(value.split())
    if SCOPE not in requested or not requested <= {SCOPE, PREVIOUS_PROPOSALS_SCOPE}:
        raise ValueError('invalid_scope')
    return SCOPE


def digest(value):
    return hashlib.sha256(value.encode('utf-8')).hexdigest()


def public_origin(value):
    if not isinstance(value, str) or len(value) > 1024 or any(not 33 <= ord(c) <= 126 or c in '\\"<>' for c in value):
        raise ValueError('URL HTTPS publique invalide')
    if not value:
        return ''
    try:
        uri = urlsplit(value)
        if (uri.scheme.lower() != 'https' or not uri.hostname or uri.username or uri.password or
                uri.path not in ('', '/') or uri.query or uri.fragment or not uri.port and uri.netloc.endswith(':')):
            raise ValueError()
        uri.netloc.encode('ascii')
        return 'https://' + uri.netloc.lower()
    except (ValueError, UnicodeError):
        raise ValueError('Saisir uniquement l’origine HTTPS de HA, sans chemin ni identifiants') from None


def redirect_uri(value):
    if not isinstance(value, str) or not 1 <= len(value) <= 2048 or any(not 33 <= ord(c) <= 126 or c in '\\*"<>' for c in value):
        raise ValueError('invalid_redirect_uri')
    try:
        uri = urlsplit(value)
        if (not uri.hostname or uri.username or uri.password or uri.fragment or
                (uri.scheme != 'https' and not (uri.scheme == 'http' and uri.hostname in ('127.0.0.1', 'localhost', '::1')))):
            raise ValueError()
        _ = uri.port
        if any(key in ('code', 'state', 'error') for key, _ in parse_qsl(uri.query)):
            raise ValueError()
    except ValueError:
        raise ValueError('invalid_redirect_uri') from None
    return value


class McpManager:
    def __init__(self, store, pairing, bootstrap_token='', bootstrap_account_id='', clock=time.time):
        self.store, self.pairing, self.clock = store, pairing, clock
        self.bootstrap_token = bootstrap_token
        self.bootstrap_owner = bootstrap_account_id
        self.rates = {}
        with store.connection() as db:
            if bootstrap_token:
                self._owner(db, bootstrap_account_id)
            db.executescript('''
                CREATE TABLE IF NOT EXISTS mcp_settings (id INTEGER PRIMARY KEY CHECK(id=1), body TEXT NOT NULL);
                CREATE TABLE IF NOT EXISTS mcp_credentials (
                    id TEXT PRIMARY KEY, digest TEXT UNIQUE NOT NULL, owner_id TEXT NOT NULL,
                    kind TEXT NOT NULL, label TEXT NOT NULL, client_id TEXT NOT NULL,
                    family TEXT NOT NULL, resource TEXT NOT NULL, expires REAL NOT NULL,
                    created REAL NOT NULL, revoked INTEGER NOT NULL DEFAULT 0);
                CREATE INDEX IF NOT EXISTS mcp_credentials_family ON mcp_credentials(family);
                CREATE TABLE IF NOT EXISTS mcp_oauth_clients (
                    id TEXT PRIMARY KEY, metadata TEXT NOT NULL, created REAL NOT NULL,
                    authorized INTEGER NOT NULL DEFAULT 0);
                CREATE TABLE IF NOT EXISTS mcp_oauth_pending (
                    id TEXT PRIMARY KEY, ticket_digest TEXT UNIQUE NOT NULL, body TEXT NOT NULL,
                    status TEXT NOT NULL, owner_id TEXT, expires REAL NOT NULL);
                CREATE TABLE IF NOT EXISTS mcp_oauth_codes (
                    digest TEXT PRIMARY KEY, body TEXT NOT NULL, expires REAL NOT NULL);
            ''')
            if 'authorized' not in {row['name'] for row in db.execute('PRAGMA table_info(mcp_oauth_clients)')}:
                db.execute('ALTER TABLE mcp_oauth_clients ADD COLUMN authorized INTEGER NOT NULL DEFAULT 0')
            if 'scopes' not in {row['name'] for row in db.execute('PRAGMA table_info(mcp_credentials)')}:
                db.execute("ALTER TABLE mcp_credentials ADD COLUMN scopes TEXT NOT NULL DEFAULT 'canorama.read'")
            if 'account_ids' not in {row['name'] for row in db.execute('PRAGMA table_info(mcp_credentials)')}:
                db.execute('ALTER TABLE mcp_credentials ADD COLUMN account_ids TEXT')
            db.execute('INSERT OR IGNORE INTO mcp_settings VALUES (1,?)', (json.dumps({
                'enabled': bool(bootstrap_token), 'account_id': bootstrap_account_id,
                'public_url': '', 'bootstrap_disabled': False, 'managed': False}),))
            initial = self._settings(db)
            if not initial.get('managed', False):
                initial.update(enabled=bool(bootstrap_token), account_id=bootstrap_account_id,
                               account_ids=[bootstrap_account_id] if bootstrap_account_id else [])
                db.execute('UPDATE mcp_settings SET body=? WHERE id=1', (json.dumps(initial),))
            self.enabled = initial['enabled']

    def _settings(self, db):
        settings = json.loads(db.execute('SELECT body FROM mcp_settings WHERE id=1').fetchone()[0])
        settings.setdefault('account_ids', [settings['account_id']] if settings.get('account_id') else [])
        return settings

    def settings(self):
        with self.store.connection() as db:
            settings = self._settings(db)
        return {k: settings[k] for k in ('enabled', 'account_id', 'account_ids', 'public_url')} | {
            'account_selection_configured': bool(settings.get('managed', False)),
            'configured_token_active': bool(self.bootstrap_token) and not settings['bootstrap_disabled'],
            'mcp_url': settings['public_url'] + PUBLIC_MCP if settings['public_url'] else '',
            'oauth_available': settings['enabled'] and bool(settings['public_url'])}

    def _owner(self, db, identity):
        if not isinstance(identity, str) or not db.execute('SELECT 1 FROM paired_accounts WHERE id=?', (identity,)).fetchone():
            raise ValueError('Choisir un compte C4 accepté')
        return identity

    def _accounts(self, db, account_id=None, account_ids=None, *, allow_empty=False):
        selected = account_ids if account_ids is not None else ([account_id] if account_id else [])
        if (not isinstance(selected, list) or len(selected) > 16 or
                (not selected and not allow_empty) or
                any(not isinstance(identity, str) or not identity for identity in selected) or
                len(set(selected)) != len(selected)):
            raise ValueError('Select 1 to 16 distinct paired accounts')
        return [self._owner(db, identity) for identity in selected]

    def _granted_accounts(self, db, owner, encoded_accounts):
        # NULL means a pre-upgrade single-account grant; an explicit [] is invalid.
        selected = json.loads(encoded_accounts) if encoded_accounts is not None else None
        if encoded_accounts is not None and not isinstance(selected, list):
            raise ValueError('Invalid grant account list')
        selected = self._accounts(db, owner, selected)
        if not owner or selected[0] != owner:
            raise ValueError('Invalid grant primary account')
        return selected

    def configure(self, enabled, account_id, public_url, account_ids=None):
        if type(enabled) is not bool:
            raise ValueError('enabled must be boolean')
        origin = public_origin(public_url)
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            selected = self._accounts(db, account_id, account_ids, allow_empty=not enabled)
            account_id = selected[0] if selected else ''
            old = self._settings(db)
            # Audience changes invalidate existing OAuth grants, never retarget them.
            if old['public_url'] != origin:
                db.execute("UPDATE mcp_credentials SET revoked=1 WHERE kind IN ('access','refresh')")
                db.execute('DELETE FROM mcp_oauth_pending')
                db.execute('DELETE FROM mcp_oauth_codes')
            old.update(enabled=enabled, account_id=account_id, account_ids=selected, public_url=origin, managed=True)
            db.execute('UPDATE mcp_settings SET body=? WHERE id=1', (json.dumps(old),))
        self.enabled = enabled
        return self.settings()

    def issue_probe(self):
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            settings = self._oauth_settings(db)
            selected = self._accounts(db, settings['account_id'], settings['account_ids'])
            return self._new_credential(db, selected[0], 'manual', 'Test HTTPS temporaire', lifetime=60, account_ids=selected)

    def _cleanup(self, db):
        now = self.clock()
        for table in ('mcp_credentials', 'mcp_oauth_codes', 'mcp_oauth_pending'):
            db.execute(f'DELETE FROM {table} WHERE expires<?', (now,))

    def _new_credential(self, db, owner, kind, label, client_id='', family=None, resource='', lifetime=3600, grant_scope=SCOPE, account_ids=None):
        selected = self._accounts(db, owner, account_ids)
        owner = selected[0]
        self._cleanup(db)
        if db.execute('SELECT COUNT(*) FROM mcp_credentials').fetchone()[0] >= 2048:
            raise ValueError('Limite de jetons atteinte ; révoquer les anciens accès')
        raw = 'cm_' + secrets.token_urlsafe(40)
        identity = uuid.uuid4().hex
        expiry = self.clock() + lifetime
        grant_scope = scopes(grant_scope)
        db.execute('INSERT INTO mcp_credentials(id,digest,owner_id,kind,label,client_id,family,resource,expires,created,scopes,account_ids) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)',
                   (identity, digest(raw), owner, kind, label, client_id, family or identity, resource, expiry, self.clock(), grant_scope, json.dumps(selected)))
        return {'token': raw, 'id': identity, 'expires_at': expiry, 'account_id': owner, 'account_ids': selected, 'label': label, 'scope': grant_scope}

    def issue_manual(self, label, account_id=None, account_ids=None):
        if not isinstance(label, str) or not 1 <= len(label.strip()) <= 80:
            raise ValueError('Nom du client requis (80 caractères maximum)')
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            if not self._settings(db)['enabled']:
                raise ValueError('Activer le MCP avant de générer un jeton')
            selected = self._accounts(db, account_id, account_ids)
            return self._new_credential(db, selected[0], 'manual', label.strip(), lifetime=90 * 86400, account_ids=selected)

    def resolve(self, raw):
        result = self.authorization(raw)
        return result['owner'] if result is not None else None

    def authorization(self, raw):
        if not isinstance(raw, str) or not 1 <= len(raw) <= 256:
            return None
        with self.store.connection() as db:
            settings = self._settings(db)
            if not settings['enabled']:
                return None
            # Never grant additional read rights by reusing an Android token.
            if db.execute('SELECT 1 FROM paired_accounts WHERE token_digest=?', (digest(raw),)).fetchone():
                return None
            if self.bootstrap_token and not settings['bootstrap_disabled'] and hmac.compare_digest(raw.encode(), self.bootstrap_token.encode()):
                owner = self.bootstrap_owner
                encoded_accounts = None
                grant_scope, label = SCOPE, 'Clé configurée V1'
            else:
                row = db.execute("SELECT * FROM mcp_credentials WHERE digest=? AND kind IN ('manual','access') AND revoked=0 AND expires>?",
                                 (digest(raw), self.clock())).fetchone()
                if row is None:
                    return None
                if row['kind'] == 'access' and row['resource'] != settings['public_url'] + PUBLIC_MCP:
                    return None
                owner = row['owner_id']
                encoded_accounts = row['account_ids']
                grant_scope, label = scopes(row['scopes']), row['label']
            try:
                selected = self._granted_accounts(db, owner, encoded_accounts)
            except (ValueError, TypeError):
                return None
            return {'owner': owner, 'account_ids': selected, 'scopes': grant_scope.split(), 'label': label}

    def recognized(self, raw):
        if not isinstance(raw, str) or len(raw) > 256:
            return False
        if self.bootstrap_token and hmac.compare_digest(raw.encode(), self.bootstrap_token.encode()):
            return True
        with self.store.connection() as db:
            return db.execute('SELECT 1 FROM mcp_credentials WHERE digest=?', (digest(raw),)).fetchone() is not None

    def tokens(self):
        with self.store.connection() as db:
            rows = db.execute("SELECT id,owner_id,kind,label,client_id,expires,created,revoked,scopes,account_ids FROM mcp_credentials WHERE kind!='refresh' ORDER BY created DESC LIMIT 200").fetchall()
        return [{**{k: row[k] for k in ('id', 'kind', 'label', 'client_id', 'revoked')},
                 'account_id': row['owner_id'],
                 'account_ids': json.loads(row['account_ids']) if row['account_ids'] is not None else [row['owner_id']], 'expires_at': row['expires'], 'created_at': row['created'], 'scope': scopes(row['scopes'])}
                for row in rows]

    def update_accounts(self, identity, account_ids):
        if identity == 'configured':
            raise ValueError('Configured credentials cannot be edited; create a managed token instead')
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            selected = self._accounts(db, account_ids=account_ids)
            row = db.execute('SELECT family FROM mcp_credentials WHERE id=?', (identity,)).fetchone()
            if row is None:
                raise ValueError('Credential not found')
            # Update active and rotated/revoked members together, without reviving any.
            db.execute('UPDATE mcp_credentials SET owner_id=?,account_ids=? WHERE family=?',
                       (selected[0], json.dumps(selected), row['family']))
        return {'id': identity, 'account_id': selected[0], 'account_ids': selected}

    def revoke(self, identity):
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            if identity == 'configured':
                settings = self._settings(db)
                settings['bootstrap_disabled'] = True
                db.execute('UPDATE mcp_settings SET body=? WHERE id=1', (json.dumps(settings),))
            else:
                db.execute('UPDATE mcp_credentials SET revoked=1 WHERE family IN (SELECT family FROM mcp_credentials WHERE id=?)', (identity,))

    def _rate(self, name, maximum):
        values = self.rates.setdefault(name, deque())
        now = self.clock()
        while values and values[0] <= now - 60:
            values.popleft()
        if len(values) >= maximum:
            raise ValueError('temporarily_unavailable')
        values.append(now)

    def _oauth_settings(self, db):
        settings = self._settings(db)
        if not settings['enabled'] or not settings['public_url']:
            raise ValueError('OAuth non activé : configurer une URL HTTPS publique')
        return settings

    def metadata(self, resource=False):
        with self.store.connection() as db:
            settings = self._oauth_settings(db)
        origin = settings['public_url']
        issuer = origin + PUBLIC_OAUTH
        if resource:
            return {'resource': origin + PUBLIC_MCP, 'authorization_servers': [issuer],
                    'scopes_supported': [SCOPE], 'bearer_methods_supported': ['header']}
        return {'issuer': issuer, 'authorization_endpoint': issuer + '/authorize',
                'token_endpoint': issuer + '/token', 'registration_endpoint': issuer + '/register',
                'revocation_endpoint': issuer + '/revoke', 'response_types_supported': ['code'],
                'grant_types_supported': ['authorization_code', 'refresh_token'],
                'code_challenge_methods_supported': ['S256'], 'token_endpoint_auth_methods_supported': ['none'],
                'scopes_supported': [SCOPE]}

    def challenge(self, grant_scope=SCOPE):
        settings = self.settings()
        grant_scope = scopes(grant_scope)
        return ('Bearer resource_metadata="' + settings['public_url'] + RESOURCE_METADATA + '", scope="' + grant_scope + '"'
                if settings['oauth_available'] else 'Bearer scope="' + grant_scope + '"')

    def register(self, metadata):
        if not isinstance(metadata, dict):
            raise ValueError('invalid_client_metadata')
        redirects = metadata.get('redirect_uris')
        if not isinstance(redirects, list) or not 1 <= len(redirects) <= 8:
            raise ValueError('invalid_redirect_uri')
        for uri in redirects:
            redirect_uri(uri)
        if metadata.get('token_endpoint_auth_method', 'none') != 'none':
            raise ValueError('Only public PKCE clients (auth method none) are supported')
        if metadata.get('grant_types', ['authorization_code', 'refresh_token']) not in (
                ['authorization_code'], ['authorization_code', 'refresh_token'], ['refresh_token', 'authorization_code']):
            raise ValueError('unsupported_grant_type')
        if metadata.get('response_types', ['code']) != ['code']:
            raise ValueError('unsupported_response_type')
        name = metadata.get('client_name', 'Client MCP')
        if not isinstance(name, str) or not 1 <= len(name) <= 100:
            raise ValueError('invalid_client_metadata')
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            self._oauth_settings(db)
            self._rate('register', 20)
            unused = '''authorized=0 AND NOT EXISTS (SELECT 1 FROM mcp_oauth_pending p
                WHERE json_extract(p.body,'$.client_id')=mcp_oauth_clients.id AND p.expires>?
                AND p.status IN ('pending','approved')) AND NOT EXISTS (SELECT 1 FROM mcp_oauth_codes c
                WHERE json_extract(c.body,'$.client_id')=mcp_oauth_clients.id AND c.expires>?)'''
            now = self.clock()
            db.execute('DELETE FROM mcp_oauth_clients WHERE created<? AND ' + unused, (now - 900, now, now))
            if db.execute('SELECT COUNT(*) FROM mcp_oauth_clients').fetchone()[0] >= 128:
                # Anonymous DCR must not permanently poison the finite registry.
                # Never evict a consented client or an in-progress authorization.
                candidate = db.execute('SELECT id FROM mcp_oauth_clients WHERE ' + unused +
                                       ' ORDER BY created,id LIMIT 1', (now, now)).fetchone()
                if candidate is None:
                    raise ValueError('Limite de clients autorisés ; révoquer un ancien client dans HA')
                db.execute('DELETE FROM mcp_oauth_clients WHERE id=?', (candidate['id'],))
            identity = uuid.uuid4().hex
            body = {'client_id': identity, 'client_name': name, 'redirect_uris': redirects,
                    'token_endpoint_auth_method': 'none', 'grant_types': ['authorization_code', 'refresh_token'],
                    'response_types': ['code'], 'scope': SCOPE}
            db.execute('INSERT INTO mcp_oauth_clients(id,metadata,created) VALUES (?,?,?)', (identity, json.dumps(body), self.clock()))
            return body

    def clients(self):
        with self.store.connection() as db:
            return [json.loads(row[0]) for row in db.execute('SELECT metadata FROM mcp_oauth_clients ORDER BY created DESC')]

    def remove_client(self, identity):
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            db.execute('UPDATE mcp_credentials SET revoked=1 WHERE client_id=?', (identity,))
            db.execute('DELETE FROM mcp_oauth_clients WHERE id=?', (identity,))
            db.execute("DELETE FROM mcp_oauth_pending WHERE json_extract(body,'$.client_id')=?", (identity,))
            db.execute("DELETE FROM mcp_oauth_codes WHERE json_extract(body,'$.client_id')=?", (identity,))

    def begin_authorization(self, params):
        client_id = params.get('client_id', '')
        challenge = params.get('code_challenge', '')
        state = params.get('state', '')
        if (not isinstance(challenge, str) or not re.fullmatch(r'[A-Za-z0-9_-]{43}', challenge) or
                params.get('code_challenge_method') != 'S256' or params.get('response_type') != 'code'):
            raise ValueError('invalid_request: code + PKCE S256 required')
        if not isinstance(state, str) or len(state) > 2048:
            raise ValueError('invalid_request')
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            settings = self._oauth_settings(db)
            self._cleanup(db)
            self._rate('authorize', 30)
            client = db.execute('SELECT metadata FROM mcp_oauth_clients WHERE id=?', (client_id,)).fetchone()
            if client is None:
                raise ValueError('invalid_client')
            metadata = json.loads(client[0])
            if params.get('redirect_uri') not in metadata['redirect_uris']:
                raise ValueError('invalid_redirect_uri')
            if params.get('resource') != settings['public_url'] + PUBLIC_MCP:
                raise ValueError('invalid_target')
            requested_scope = scopes(params.get('scope', SCOPE))
            if db.execute("SELECT COUNT(*) FROM mcp_oauth_pending WHERE status IN ('pending','approved')").fetchone()[0] >= 32:
                raise ValueError('temporarily_unavailable')
            identity, ticket = uuid.uuid4().hex, secrets.token_urlsafe(40)
            body = {key: params.get(key, '') for key in ('client_id', 'redirect_uri', 'resource', 'state')}
            body.update(challenge=challenge, client_name=metadata['client_name'], scope=requested_scope)
            db.execute('INSERT INTO mcp_oauth_pending VALUES (?,?,?,?,?,?)',
                       (identity, digest(ticket), json.dumps(body), 'pending', None, self.clock() + 600))
            return {'id': identity, 'ticket': ticket, 'client_name': metadata['client_name'],
                    'redirect_uri': body['redirect_uri'], 'expires_in': 600}

    def pending(self):
        with self.store.connection() as db:
            return [{'id': row['id'], 'expires_at': row['expires'], **json.loads(row['body'])}
                    for row in db.execute("SELECT * FROM mcp_oauth_pending WHERE status='pending' AND expires>? ORDER BY expires", (self.clock(),))]

    def decide(self, identity, approved, account_id=None, account_ids=None):
        if type(approved) is not bool:
            raise ValueError('Invalid decision')
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            self._oauth_settings(db)
            selected = self._accounts(db, account_id, account_ids) if approved else []
            owner = selected[0] if selected else None
            row = db.execute("SELECT body FROM mcp_oauth_pending WHERE id=? AND status='pending' AND expires>?", (identity, self.clock())).fetchone()
            if row is None:
                raise ValueError('Demande absente, expirée ou déjà traitée')
            body = json.loads(row['body'])
            body['scope'] = scopes(body.get('scope', SCOPE))
            body['account_ids'] = selected
            db.execute('UPDATE mcp_oauth_pending SET body=? WHERE id=?', (json.dumps(body), identity))
            changed = db.execute("UPDATE mcp_oauth_pending SET status=?,owner_id=? WHERE id=? AND status='pending' AND expires>?",
                                 ('approved' if approved else 'denied', owner, identity, self.clock())).rowcount
            if changed != 1:
                raise ValueError('Demande absente, expirée ou déjà traitée')
            if approved:
                db.execute("UPDATE mcp_oauth_clients SET authorized=1 WHERE id=(SELECT json_extract(body,'$.client_id') "
                           'FROM mcp_oauth_pending WHERE id=?)', (identity,))

    def poll(self, ticket):
        if not isinstance(ticket, str) or len(ticket) > 256:
            raise ValueError('invalid_request')
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            self._oauth_settings(db)
            row = db.execute('SELECT * FROM mcp_oauth_pending WHERE ticket_digest=? AND expires>?', (digest(ticket), self.clock())).fetchone()
            if row is None or row['status'] == 'issued':
                raise ValueError('Demande expirée ou terminée ; relancer la connexion')
            if row['status'] == 'pending':
                return {'status': 'pending'}
            body = json.loads(row['body'])
            uri = urlsplit(body['redirect_uri'])
            query = list(parse_qsl(uri.query))
            if row['status'] == 'approved':
                code = secrets.token_urlsafe(40)
                body['owner_id'] = row['owner_id']
                db.execute('INSERT INTO mcp_oauth_codes VALUES (?,?,?)', (digest(code), json.dumps(body), self.clock() + 120))
                query.append(('code', code))
            else:
                query.append(('error', 'access_denied'))
            if body['state']:
                query.append(('state', body['state']))
            db.execute("UPDATE mcp_oauth_pending SET status='issued' WHERE id=?", (row['id'],))
            return {'status': 'complete', 'redirect_uri': urlunsplit((uri.scheme, uri.netloc, uri.path, urlencode(query), ''))}

    def _grant(self, db, owner, client_id, resource, label, family=None, grant_scope=SCOPE, account_ids=None):
        family = family or uuid.uuid4().hex
        access = self._new_credential(db, owner, 'access', label, client_id, family, resource, 3600, grant_scope, account_ids)
        refresh = self._new_credential(db, owner, 'refresh', label, client_id, family, resource, 30 * 86400, grant_scope, account_ids)
        return {'access_token': access['token'], 'refresh_token': refresh['token'],
                'token_type': 'Bearer', 'expires_in': 3600, 'scope': grant_scope}

    def exchange(self, form):
        with self.store.connection() as db:
            db.execute('BEGIN IMMEDIATE')
            settings = self._oauth_settings(db)
            self._rate('token', 120)
            client_id = form.get('client_id', '')
            if not db.execute('SELECT 1 FROM mcp_oauth_clients WHERE id=?', (client_id,)).fetchone():
                raise ValueError('invalid_client')
            if form.get('resource') != settings['public_url'] + PUBLIC_MCP:
                raise ValueError('invalid_target')
            if form.get('grant_type') == 'authorization_code':
                row = db.execute('SELECT * FROM mcp_oauth_codes WHERE digest=? AND expires>?',
                                 (digest(form.get('code', '')), self.clock())).fetchone()
                if row is None:
                    raise ValueError('invalid_grant')
                body = json.loads(row['body'])
                verifier = form.get('code_verifier', '')
                if not re.fullmatch(r'[A-Za-z0-9._~-]{43,128}', verifier):
                    raise ValueError('invalid_grant')
                challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).decode().rstrip('=')
                if (body['client_id'] != client_id or body['redirect_uri'] != form.get('redirect_uri') or
                        body['resource'] != form['resource'] or not hmac.compare_digest(challenge, body['challenge'])):
                    raise ValueError('invalid_grant')
                selected = self._accounts(db, body['owner_id'], body.get('account_ids'))
                owner = selected[0]
                if owner != body['owner_id']:
                    raise ValueError('Invalid grant primary account')
                allowed_scope = scopes(body.get('scope', SCOPE))
                granted = scopes(form.get('scope', allowed_scope))
                if not set(granted.split()) <= set(allowed_scope.split()):
                    raise ValueError('invalid_scope')
                db.execute('DELETE FROM mcp_oauth_codes WHERE digest=?', (row['digest'],))
                return self._grant(db, owner, client_id, body['resource'], body['client_name'], grant_scope=granted, account_ids=selected)
            if form.get('grant_type') == 'refresh_token':
                row = db.execute("SELECT * FROM mcp_credentials WHERE digest=? AND kind='refresh' AND expires>?",
                                 (digest(form.get('refresh_token', '')), self.clock())).fetchone()
                if row is None or row['client_id'] != client_id or row['resource'] != form['resource']:
                    raise ValueError('invalid_grant')
                if row['revoked']:
                    # Preserve revocation even though the rejected exchange raises:
                    # Store.connection normally rolls the transaction back on error.
                    db.execute('UPDATE mcp_credentials SET revoked=1 WHERE family=?', (row['family'],))
                    db.commit()
                    raise ValueError('invalid_grant: refresh token reuse detected')
                selected = self._granted_accounts(db, row['owner_id'], row['account_ids'])
                owner = selected[0]
                allowed_scope = scopes(row['scopes'])
                granted = scopes(form.get('scope', allowed_scope))
                if not set(granted.split()) <= set(allowed_scope.split()):
                    raise ValueError('invalid_scope')
                db.execute('UPDATE mcp_credentials SET revoked=1 WHERE family=?', (row['family'],))
                return self._grant(db, owner, client_id, row['resource'], row['label'], row['family'], granted, selected)
            raise ValueError('unsupported_grant_type')

    def revoke_value(self, raw, client_id):
        with self.store.connection() as db:
            db.execute('UPDATE mcp_credentials SET revoked=1 WHERE client_id=? AND family IN '
                       '(SELECT family FROM mcp_credentials WHERE digest=? AND client_id=?)',
                       (client_id, digest(raw), client_id))
