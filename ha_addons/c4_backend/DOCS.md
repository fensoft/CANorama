# Installation on HAOS

## Multi-device MCP connection (0.11.8)

The same MCP connection can receive access to multiple paired devices,
explicitly selected in **Assistant IA → Appareils accessibles**.
The selection is a sharing setting, separate from the workshop's current account.
It neither moves nor merges any capture, backup or proposal.

New OAuth access and manual keys inherit this selection when authorized.
Existing connections keep their devices until **Appareils autorisés** is explicitly
edited on the relevant connection. Editing OAuth access also affects its refresh
family, without reactivating revoked access. The historical configuration key
remains single-device; use OAuth or a manual key for new multi-device sharing.
No device is added automatically when newly paired, and no wildcard is accepted.

For the AI, `list_accounts` returns only the devices authorized for its token.
Private-data tools accept `account_id`: it is required if the connection covers
multiple devices and remains optional for a single-device connection.
Common DBCs and the catalogue do not require this selection.
Private lists and documents identify their device; pagination remains specific
to that device. A request for an unauthorized device is rejected.

A dashboard draft has one recipient device, designated by `account_id`.
Its reference backup belongs to that device. Evidence can cite captures from
another device that is also authorized, specifying its `account_id` in each
`evidence` item. This authorization does not prove it is the same vehicle:
the AI must preserve provenance and justify any correspondence.
Decisions remain exclusively human in Home Assistant and create a copy.

The current account displayed in **Propositions IA** remains the session account.
Adding multiple devices to a token does not reintroduce a “Compte à examiner”
selector on this page.

## Prompt for AI proposals

The **Propositions IA** page contains a complete prompt to copy into the AI client
connected to MCP. **Copier le prompt** uses the clipboard; if the browser or iframe
blocks it, the text is displayed for manual copying. This button does not start
any analysis, data transmission or proposal write.

The prompt is limited to targeted changes to existing dashboards, justified by
data actually received. The DBC serves as a dictionary, never as a list of signals
assumed to be present. Without an accessible real capture or a reference dashboard,
no new dashboard draft should be submitted. DBC anomalies can be reported, but no
DBC correction should be proposed.

Draft submission is included in every authenticated account connection,
including existing keys and OAuth authorizations. No additional checkbox or
permission is necessary. Authentication, authorized accounts, expiration and
revocation remain enforced. Accepting or rejecting a draft remains reserved
for the user in Home Assistant.

OAuth keeps its connection scope `canorama.read` for compatibility. The old
additional scope `canorama.proposals` remains accepted for old clients, but is
normalized to the connection scope and is no longer a submission requirement.
No additional scope needs to be entered in the Codex configuration.

An **Insufficient scope** error can come from a server still running the old
version: undeployed local changes do not change its behavior.
No rejected proposal is stored.

## Current account only (0.11.6)

**Propositions IA** uses the authenticated account, without a “Compte à examiner”
selector. No historical selection or accountless access is available.
The global token remains limited to management and common DBCs; private data
requires a session or paired device. Existing MCP permissions remain attached
to the authorized account, without automatic reassignment.

On upgrade, old ownerless records and their captures, dumps, annotations,
favorites and proposals are deleted. Old SQLite migration copies are also
cleaned up without erasing their assigned rows. Dashboard archives without a
paired device and old accountless permissions are removed. Shared DBCs and all
assigned data are preserved. Global reassignment routes have been removed;
the only retained mappings let already authorized devices finish their assigned
batches and receive idempotent acknowledgments.

## OAuth connection and Advanced tab (0.11.5)

Assistant IA opens **Connexion OAuth** by default: activation, OAuth configuration
and authorization requests. The **Avancé** subtab groups network settings, public
test, personal keys and their Windows guide, registered applications and dashboard
tools. Switching tabs changes no existing access or setting.
Returning to OAuth clears the newly displayed key.

## Last DBC and guided connection (0.11.4)

The editor remembers only the identifier of the last database actually opened,
in this browser and for the authenticated account. After reconnecting or
refreshing, it loads the latest server revision. No draft or DBC content is
cached, and restoration never replaces an open draft. A deleted database is
forgotten; a temporary network error preserves the choice. Switching accounts
does not open another account's choice, and the list is never used to guess an
initial selection. Blocked browser storage must not prevent manual editor use.

The first **Assistant IA** section groups activation and the current account.
The HA address is still retrieved automatically, but its field is hidden in the
**Avancé** tab, closed by default; manual fallback remains available outside HA
or if the external URL is not configured.

### After creating a personal key

The key authenticates Codex to CANorama; it is not an OpenAI API key.
On the **Windows PC running Codex**, open PowerShell:

```powershell
$env:CANORAMA_MCP_TOKEN = Read-Host 'Collez la clé CANorama'
[Environment]::SetEnvironmentVariable('CANORAMA_MCP_TOKEN', $env:CANORAMA_MCP_TOKEN, 'User')
```

Paste the key into the local prompt, not into the command, a URL or a conversation.
Then add the configuration displayed by CANorama to Codex's MCP configuration;
it contains the MCP address and `bearer_token_env_var = "CANORAMA_MCP_TOKEN"`,
never the key itself. Fully close and restart Codex/VS Code to pick up the
environment, then ask “List the DBCs available through CANorama.”
If Codex runs on another host, configure that host's environment instead.
The [official Codex options](https://learn.chatgpt.com/docs/extend/mcp?surface=cli)
describe HTTP configuration and the Bearer variable.

OAuth remains the recommended flow without a manual key: add the address once,
authenticate from Codex, then approve the request in HA.

## Silent AI assistant refresh (0.11.3)

Periodic refresh updates lists in the background without graying out buttons or
fields. Real user actions retain their lock until their response and final update.
Automatic requests do not overlap, and their stale responses do not replace an
action's result. Install the fix with `c4_backend-0.11.3.zip`, without data or
permission changes and without a global HA restart for these interface adjustments.

## CANorama and session values (0.11.2)

The app and its panel are named **CANorama**. Use `c4_backend-0.11.2.zip`:
the slug `c4_vts_backend`, domain `c4_vts`, routes and data remain unchanged;
do not uninstall or create a second add-on for this rename.

After login, **Assistant IA** and **Propositions IA** use the account actually
authenticated in this session. It is resolved server-side, not guessed from the
first account row. A restored session repeats this resolution; logging out or
switching accounts cancels old results.

The public address comes from Home Assistant's **URL externe** network setting
(`external_url`) when the workshop is opened in HA. No automatic fallback takes
the Host, Ingress URL or an arbitrary origin. If this setting is absent or the
workshop is opened outside HA, manual entry remains available.

These are form values: they do not enable MCP or retroactively change the accounts
of existing keys/authorizations. Explicitly save settings to change the sharing
configuration.

## HA loading fix (0.11.1)

Use `c4_backend-0.11.1.zip` instead of 0.11.0. This fix removes duplicate OPTIONS
handlers from OAuth views: Home Assistant installs preflight/CORS routes itself.
Rebuild the add-on, then restart HA. No storage, account or permission changes;
the 0.11.0 features below are preserved.

## AI proposals and DBC coverage (0.11.0)

Install `c4_backend-0.11.0.zip`, rebuild/restart the add-on, then restart
Home Assistant to load the **0.11.0** MCP relay, including the permission challenge
on HTTP 403. Existing databases, captures, backups and authorizations are
preserved; draft submission is now included in every authorized connection,
without changing human acceptance rules.

### Submitting and reviewing a proposal

The `list_proposals`, `read_proposal` and `submit_proposal` tools extend MCP.
Only the last one writes, and only a **pending draft**. It creates no final backup,
active DBC revision or CAN transmission. The draft contains a title, explanation,
DBC and pinned revision, any evidence, validation, a representative preview for
dashboards and a summary of differences. Evidence references only account captures,
with verified indexes and a data hash at submission time; a capture completed
later does not retroactively become the original evidence.

Any authenticated MCP connection can submit a draft for its account.
This includes existing keys, the configured key and already-issued OAuth
authorizations. No separate permission is requested; old scope names remain
compatible. Submission never grants access to acceptance or another account's
data. Decisions remain reserved for Home Assistant.

In **Propositions IA**, open the current account's draft, review the explanation,
evidence, comparison and full content, then:

- **Accepter un dashboard** creates a new named backup in the account.
  The Android application keeps its current dashboard; explicitly restore the
  copy through its usual screen, with preview and undo available.
- **Accepter une DBC** creates a separate new project, revision 1, in the common
  DBC editor. The original database/revision is unchanged; new or modified signals
  remain candidates, without automatic validation of their meaning.
- **Refuser** keeps the proposal and its decision without creating a copy.

The decision and its copy are stored atomically. Replaying the same decision
returns the same receipt without duplicates; a contrary decision on an already
processed proposal returns a conflict. No MCP accept/reject tool is exposed.
These HA routes remain restricted to Ingress/administrators, even when the AI
client has submission permission.

A canonical UUID `request_id` identifies the submission: the same account and
request return the same proposal; reusing the identifier with different content
is rejected. For a DBC, `messages` contains complete messages to add or replace
by standard/extended identity, with everything else preserved from the reference
revision. For a dashboard, `document` contains the proposed JSON and
`base_backup_id` can identify an account backup for comparison.

Limits: content 128 KiB, normalized request 192 KiB, stored review 256 KiB,
32 changed DBC messages, 16 evidence references and eight indexes per reference.
Evidence analysis is limited to 200000 records and rejects overflow.
The difference summary displays at most 100 changes, indicating the total and
truncation; the proposal's full content remains viewable. These limits do not
allow silent submission of a partial proposal.

### Coverage report

The **`dbc_coverage`** tool and **Couverture de la base DBC** section compare an
explicit DBC/revision with 1 to 16 captures from the selected account. Choose the
database, captures and a section: **Messages DBC**, **Signaux DBC**, **Trames inconnues**,
**Longueurs incompatibles**, **Pistes à examiner**. Older captures are accessible
with **Charger d'autres captures**. The bus must match exactly; no assumption
merges Confort, Chargeur CD, LS.CONF or an arbitrary channel.

The summary covers all filtered frames, not just the displayed page.
The sections distinguish:

- Observed messages and signals or those without a decoded sample.
- Unknown CAN signatures, with standard/extended identities kept separate.
- Incorrect DLCs, decoding errors, unavailable/non-finite values and inactive
  multiplexed signals, which are not treated as missing definitions.
- Candidate/unknown confidence already stored in signals; the report does not
  invent a meaning or promote the confidence level.

Each page repeats totals, the pinned DBC, filters and snapshot hashes, along with
warnings and captures' complete/partial upload state. Hashes also include this
metadata: finalization without a new frame is therefore detected. The interface
refuses to continue pagination if captures have changed and asks for recalculation.
In MCP, compare `snapshots[].sha256` between pages and restart if they change.
Evidence is limited to eight items with a total count and truncation indicator,
without sampling statistics.

Bounds: 100000 records per dump, 200000 total, two million signal evaluations,
pages of at most 100 results. Exceeding a limit rejects the report without partial
results. **Not observed means only not observed in the selected captures/filters**,
not absent from the vehicle or incorrectly defined.

## AI assistant MCP (0.10.0)

Install `c4_backend-0.10.0.zip`, rebuild/restart the add-on, then restart
Home Assistant to load integration **0.10.0**'s new relays.
Preserve data and configuration. Local repository checks do not perform any
installation on HA.

### Configuration from Home Assistant

1. Open the workshop from **Home Assistant Ingress**, select an account,
   then the **Assistant IA** tab.
2. Select the **appareils accessibles** and verify the public HTTPS origin from
   HA settings, then enable and save. Manual fallback is in **Avancé**
   (for example `https://ma-maison.example`, without a path).
3. The panel displays the MCP address and a Codex configuration to copy. The
   **Tester la connexion publique** button performs an actual authenticated HTTPS
   ping from the add-on, with a temporary key that expires in 60 seconds and is
   then revoked. This test does not prove reachability from another app's cloud.
4. Connect the AI application, then verify its name and **adresse de retour**
   in authorization requests before approving the selected devices.

The management panel is not accessible with a device token, an ordinary browser
session outside Ingress or an MCP token. Changes require a dedicated header in
addition to Ingress/administrator permissions. Do not expose `/api/v1/mcp-admin`
routes in a public proxy.

Settings and authorizations are stored locally in SQLite. After the first save
in the panel, **these settings take precedence** over MCP V1 options at restart.
The configured V1 token continues working until explicitly revoked; once revoked
in the panel, it stays disabled. Prefer a new panel-generated key as its replacement.
Disabling MCP in this panel blocks all keys and OAuth authorizations, without
removing data.

A personal key is displayed **only once**, in page memory, and expires after
90 days. Copy its value into the client's environment, not the repository.
OAuth keys/tokens are stored only as hashes. Each authorization keeps its device
list; changing the default selection prepares **future** access, without changing
access already granted. Use **Connexions existantes → Appareils autorisés** to edit
specific access, or revoke it. Changing the HTTPS origin invalidates existing
OAuth authorizations so their audience never changes silently.

### OAuth and compatible applications

The server provides OAuth authorization code + **PKCE S256** for public clients,
without a client secret, with the single scope `canorama.read`. The page opened by
the client waits for approval in **Assistant IA**; it cannot choose an owner itself
or log in with the Android/HA token. The request expires in 10 minutes and the
single-use code is valid for 2 minutes. Access tokens expire after 1 hour; refresh
tokens after 30 days and are replaced on every use. Replaying a refresh token
revokes its authorization family.

Public discovery (dedicated routes on the same HA HTTPS):

- `/.well-known/oauth-protected-resource/api/c4_vts/mcp`
- `/.well-known/oauth-authorization-server/api/c4_vts/oauth`
- `/api/c4_vts/oauth/register`, `/authorize`, `/wait`, `/token`, `/revoke`

MCP 401 responses advertise discovery in `WWW-Authenticate`. Clients register
with **DCR**, then send the same `resource` URI and redirect address throughout the
exchange. No generic callback, wildcard, token in the URL, implicit redirect or
forwarding of HA cookies. Registrations never authorized expire/can be evicted;
they do not permanently occupy the registry's 128 slots. Clients that received
consent are not evicted.

The complete flow is tested with the official Python MCP SDK (discovery, DCR,
consent, PKCE exchange, then tool call). Codex can use this flow or the manual V1
Bearer. **No universal promise for every AI interface**: the client must support
Streamable HTTP and public OAuth with DCR (or a personal key). Remote loading of
CIMD documents, confidential clients and provider-specific identifiers are not
implemented. A cloud client must be able to reach the HTTPS URL and both discovery
routes; check the external proxy if it filters `/.well-known/`.

The Codex OAuth configuration is simply:

```toml
[mcp_servers.canorama]
url = "https://<adresse-HA>/api/c4_vts/mcp"
tool_timeout_sec = 45
```

Personal-key mode remains available with `bearer_token_env_var = "CANORAMA_MCP_TOKEN"`.
Do not configure a revoked Bearer alongside OAuth. See the [official MCP
options](https://learn.chatgpt.com/docs/extend/mcp?surface=cli).

### Advanced analyses and evidence

The new tools are `signal_statistics`, `signal_timeseries`, `compare_marker`,
`correlate_channels` and `detect_signal_patterns`. Provide explicit DBC signal
selectors (`kind:signal`, bus, standard/extended CAN identity, name), or raw
byte/bit selectors (`kind:byte|bit`, `byte_index`, `bit_index` LSB=0). Decoded signals
require a `project_id` and a **pinned revision**, with an exactly matching bus.

- Complete statistics over selected samples, coverage/rejections,
  min/max/mean/quantiles, transitions, periods and evidence indexes.
- Paginated time series, maximum 2000 points per response. Reduce `limit` if the
  MCP response exceeds 1 MiB; no data is silently discarded.
- Before/after a marker identified by index, session and bus, within an explicit
  time window; no comparisons between sessions based simply on proximity.
- Correlations across at most 16 selectors/120 pairs, unique temporal matching
  within the same session and explicit tolerance, without interpolation. At least
  three pairs; coverage limitations and session aggregation are reported.
- +1 counters (wrapping only with an explicit modulus), frozen sequences and
  median/MAD outliers: **hypotheses**, not diagnoses or a signal's meaning.

General limits: 32 selectors, 100000 records and 200000 selected observations per
call. Exceeding a limit rejects the analysis rather than returning partial
statistics. Evidence is bounded and marked as such. Large integers remain exact
in series/comparisons; their float64 aggregates are explicitly marked approximate.
Missing timestamps, non-finite values, incompatible DLCs and inactive multiplexed
branches are counted.

### Local backups and dashboard proposals

The Android code confirms that **Fichier local** already exports a
`CANorama.dashboard` document, identical to the format of backups stored locally
in SQLite by the add-on. No local user file was found in the repository during
the bounded search; the head unit's private data is not accessible from this
project and is not guessed.

`list_dashboard_backups` and `read_dashboard_backup` read the paired account's
snapshots, including beyond the first 100. Downloads paginate the exact text:
concatenate chunks, preserve BOM/spaces/line breaks and verify SHA-256 over UTF-8.
These are **backups**, not proof of the dashboard currently displayed on Android.
Only backups attributable to a paired device are retained and exposed.

In **Assistant IA → Avancé → Tableau de bord local**, choose a JSON export from
the PC, then click **Importer une copie dans le compte courant**. Merely selecting
the file imports nothing; the exact text is validated, an immutable copy receives
an UUID tied to the account, content and name, then MCP can read it. Retrying the
same import creates no duplicate and never replaces a document. No arbitrary path
is accepted by the API or MCP.

Validation now checks Android fields, renderers, sizes, types, triggers, known
runtime sources, panel inputs, conversion recipes and their dependencies,
conditions and guards, as well as explicit DBC hash/bus. Recipe syntax is checked
**without executing recipes**. Obsolete types are rejected conservatively, and
missing sources/fields are not given fabricated values.

`preview_dashboard` (also available in the panel) produces a **representative SVG
diagram** of a page: grid and dimensions, dials/gauges/bars/indicators, without
inventing measurements. Floating windows are summarized, not triggered.
Text is escaped and the SVG displayed as an inert image. This is not the Android
rendering engine: verify final rendering and vehicle meanings on the device
before any replacement. MCP still does not write to DBCs, Android dashboards,
captures or the CAN bus.

### Local checks

```powershell
uv run --python 3.13 --with-requirements requirements-test.txt --with mcp==1.30.0 python -m pytest -q
```

Targeted UI tests are `tests/editor_mcp.cjs` (Node), along with existing navigation
and favorite-address regressions. Regenerate the catalogue from Android sources
after they change: `uv run --python 3.13 python tests/export_dashboard_catalogue.py`.

## AI assistant MCP (0.9.0)

### Installation and activation

Install `c4_backend-0.9.0.zip`, rebuild/restart the add-on, then restart
Home Assistant to load integration **0.9.0**. Preserve existing configuration and
storage. No additional host port needs to be opened.

The MCP server is **disabled while `mcp_token` is empty**. Add the following to the
add-on configuration, preserving other options:

```yaml
mcp_token: "<jeton aléatoire dédié de 32 à 256 caractères ASCII sans espace>"
mcp_account_id: "<id du compte C4 autorisé, 32 caractères hexadécimaux>"
```

Generate the token locally, for example `uv run --python 3.13 python -c "import
secrets; print(secrets.token_urlsafe(32))"` (on one line). Do not reuse `api_token`,
an Android token, an HA token or a browser session; do not commit the token to the
repository or put it in a URL.

To find the account identifier, open the **Appairage** tab through Ingress:
the network response to `GET api/v1/access`, visible in the browser's developer
tools, contains `accounts[].id`. Choose the account that owns the dumps.
This is **not** `device_id` or a Home Assistant user identifier.
There is no accountless or all-accounts mode. Deleting an account invalidates its
MCP access. DBCs remain common, as in the existing editor.

The MCP token does not work on write APIs. To revoke access, clear `mcp_token`
and restart the add-on; to rotate it, replace its value in the add-on and client.
No new data is sent to an AI until a client connects and calls tools. The results
it reads may be sent to its model provider: local statistical processing does not
mean a fully local AI.

### Connecting from Codex

In the Codex MCP configuration, declare:

```toml
[mcp_servers.canorama]
url = "https://<adresse-HA>/api/c4_vts/mcp"
bearer_token_env_var = "CANORAMA_MCP_TOKEN"
tool_timeout_sec = 45
```

Provide `CANORAMA_MCP_TOKEN` in the environment of the process launching the client
(VS Code/Codex), with the same value as `mcp_token`, then restart that process if
necessary. This guide does not automatically install the server in the client.
See the [official Codex configuration](https://learn.chatgpt.com/docs/extend/mcp?surface=cli).

Example request: “Read the DBC and dumps from my account. Compare the captures,
separate observations from hypotheses, then propose a CANorama dashboard and three
useful improvements. Cite the dumps, frame indexes and DBC revisions used.”

### Tools and pagination

| Tool | Function |
| --- | --- |
| `list_dbcs` | Inventory of common DBCs and latest revision |
| `read_dbc` | Messages and signals, comments, units, enumerations, confidence |
| `read_signals` | Independent signal pagination, filter by CAN identity |
| `export_dbc` | Exact DBC text in character chunks and its SHA-256 |
| `list_dumps` | Dump inventory for the configured account only |
| `read_dump` | Metadata, frames, markers, annotations and optional decoding |
| `analyze_dump` | Counts, DLC, median period, variable-bit mask, DBC coverage |
| `compare_dumps` | Added/absent/common signatures, payload/statistics differences |
| `dashboard_catalogue` | Android types, default dimensions and source format |
| `validate_dashboard` | Grid, types, DBC sources, hashes, guards, conditions and favorites, without saving |

Lists use `offset`, `limit` and `next_offset` (null at the end). In `read_dump`,
frames, markers and annotations have independent totals and cursors:
`next_offset`, `marker_next_offset`, `annotation_next_offset`.
Markers follow the bus/time window but are not filtered by CAN identity;
annotations describe the entire capture. Pin the returned `revision` when
reading DBC/export pages, otherwise the latest may change. If a response is too
large, reduce `limit`. For a heavily documented DBC message, use
`read_dbc(include_signals=false)` then `read_signals(limit=1)`.

Analysis covers **all filtered frames**, not just the displayed page.
Returned evidence indexes (at most the first eight per signature) are an explicit
sample for locating frames with `read_dump`, not a truncated capture. Periods
reuse parser rules: no calculation between distinct sessions and no invented
missing timestamps. The mask measures bits that varied relative to the first
observed byte; it is not proof of a signal's meaning.

To decode, provide `project_id`, `revision` and a `channel` matching the DBC's
declared bus **exactly**. If a dump has another channel name, explicitly create a
DBC reference with the correct bus in the editor; MCP does not merge
Confort/Chargeur CD/LS.CONF or can0/can1 by assumption. Standard and extended
identifiers remain distinct, and incompatible DLCs are reported without decoding.

### Dashboards and V1 limitations

Android sources use `<decimal BO_ identifier>:<signal name>`, not a hexadecimal
identifier. For an extended frame, BO_ includes the DBC flag `0x80000000`.
A source's `dbc` field is the SHA-256 of the **exact text loaded on Android**.
The backend's canonical export may differ byte-for-byte from the originally
imported DBC: load the corresponding export on Android before using its hash,
without silently replacing an existing DBC.
Decoded values already include the DBC factor and offset: do not apply them again.

Validation writes nothing, does not import the dashboard and guarantees neither
rendering, conversion recipes, complete panel inputs, Android runtime sources nor
assumed vehicle meanings. These limitations are also returned in tool warnings.
Prefer generic instruments with explicit DBC sources for an initial portable
proposal, then preview on Android. The catalogue is generated from Android sources;
regenerate it after changes using
`uv run --python 3.13 python tests/export_dashboard_catalogue.py`.

V1 transport: stateless Streamable HTTP with JSON responses, protocol `2025-11-25`
(also `2025-06-18` and `2025-03-26`), without SSE, session, OAuth or write tools.
Native clients capable of sending a Bearer are targeted. Requests carrying a
browser `Origin` are rejected. Compatibility with every Claude/ChatGPT cloud
connector is **not** claimed; some require OAuth or access from their cloud,
to be added separately if necessary.

Internal endpoint: `/api/v1/mcp`; public: `/api/c4_vts/mcp`. JSON-RPC POST requires
`Accept: application/json, text/event-stream`; GET/DELETE return 405. Limits:
256 KiB input, 1 MiB per response, 10 s reception, eight simultaneous relays and
four simultaneous analysis calls, backend network timeout 30 s. No token, cookie
or Supervisor credential is included in results. The relay forwards only necessary
Bearer and protocol headers, never cookies, and rejects redirects.
Existing import limits remain unchanged.

Optional verification with the official Python MCP client:

```powershell
uv run --python 3.13 --with-requirements requirements-test.txt --with mcp==1.30.0 python -m pytest -q tests/test_mcp_sdk.py
```

## Favorite addresses HA ↔ head unit (0.8.1)

Install `c4_backend-0.8.1.zip`, rebuild/restart the add-on, then restart
Home Assistant to load the new relay. Configuration and `/data` storage stay in
place. Do not remove the add-on or paired accounts.

In the C4 panel, choose the head unit's account, then **Adresses favorites**.
Each row has a name of 1 to 80 characters, an address/place of 1 to 500 characters
and an enable checkbox. Maximum 200 rows per account; spoken-equivalent names
(case, accents and punctuation normalized) are not duplicated.
Enter an address, not a link or credentials. No personal example is prefilled.
Fields are escaped for display, never interpreted as HTML.

Independent SQLite storage, isolated by owner. The authenticated browser manages
its rows; accepted device tokens can read their own list and send mutations only
to the dedicated synchronization endpoint. No access is added to another account's
favorites or other trip/capture reads. The administrative token cannot read or
write this data without an account session.

Internal routes: GET/POST `/api/v1/favorite-addresses`, PUT/DELETE
`/api/v1/favorite-addresses/{uuid}`. POST creates the UUID and responds 201;
PUT responds 200; DELETE responds 204. Each mutation increments a durable revision.
Name conflict: 409; validation: 422; missing/foreign row: 404.

The public read HTTPS relay is:
`/api/c4_vts/favorite-addresses?device_id=<identifiant existant>`, with C4 Bearer.
Response `{device_id,revision,items:[{id,name,address,enabled,updated_at}]}`;
JSON bounded to 1 MiB, without HTTP cache or redirects. No token is put in the URL.

### Bidirectional FIFO synchronization

Public POST `/api/c4_vts/favorite-addresses/sync`, internal
`/api/v1/favorite-addresses/sync`, with C4 Bearer and body
`{device_id,operation_id,id,action,value}`. Both identifiers are canonical UUIDs;
action is `add`, `edit` or `remove`. `value` contains `{name,address,enabled}`,
or null for remove. Response 200 `{operation_id,snapshot}` with the GET schema
for snapshot.

The receipt is stored in the same transaction as the mutation, per account and
device. A strictly identical retry never reapplies the mutation and returns the
current state. Reusing an operation_id with different content gives 409.
Editing an already deleted row gives 409; deleting a missing row has no effect
and is acknowledged. Duplicate names remain rejected.

Android keeps the queue on disk, replays only its head and removes it only after
a validated acknowledgment and saved cache. Pending changes are visible locally.
Any error blocks subsequent operations; the user can retry or explicitly discard
the queue after confirmation. FIFO order applies to the Android queue; across
multiple devices/browsers, the common order is HA reception/transaction order,
not offline time. The HA list reloads every 10 seconds without clearing the draft.

In CANorama Android, open **Adresses favorites · Home Assistant** from Vocal:
refresh, then tap the destination. The existing server/pairing is used.
A network error preserves the same account's last cache; a confirmed empty list
clears it. Changing server, device or token makes the old cache unusable.
Enabled names also support “va à mon favori garage”. Addresses are private:
do not include them in logs or shared test files.

## Per-account private data and Pairing (0.7.0)

A session opened by selecting an account displays only its trips, captures and
CAN dumps. Isolation is checked server-side: knowing another account's dump ID
gives access neither to its frames, its source file nor its deletion.
DBC definitions remain common.

The **Appairage** tab contains recent requests and accepted accounts.
From the login screen, the Appairage button works even without an accepted account.
The banner appears only while a request is pending; accepted/rejected requests
in history do not keep it on screen. Capture lists, dialogs and downloads no
longer display the device name or identifier, which remains in raw data as provenance.

Private data belongs to its paired account. Old accountless access and global
reassignment routes are no longer available since 0.11.6. Mappings for already
assigned batches are retained only to finish ongoing uploads and acknowledge
their replays without duplication.

## Cloud dashboard backups (0.7.0)

Install `c4_backend-0.7.0.zip`, rebuild/restart the add-on, then restart
Home Assistant to load integration **0.7.0**. No new server, port, account or token:
backups use existing HA HTTPS and the already accepted C4 token.
Old trips/captures/DBCs and their limits remain unchanged.

The public relay provides POST/GET `/api/c4_vts/dashboard-backups` and
GET `/api/c4_vts/dashboard-backups/{uuid}`; equivalent internal routes are
`/api/v1/dashboard-backups`. Both GETs require `?device_id=...`.
Every request requires `Authorization: Bearer <token>` and is never cached.
An accepted device token reads/writes only its own backups; it gains no general
read access to trips, captures, DBCs or exports. Existing browser permissions are
limited to the selected account's device. The administrative token does not
replace a paired session for reading or writing these private backups.

POST receives `{id,device_id,name,document,sha256}`: canonical UUID, normal device
identifier, name of 1 to 80 characters, JSON document **as a string** and lowercase
hexadecimal SHA-256 of its exact UTF-8 bytes. The document must use
`CANorama.dashboard` format, version 1, 2 or 3, 8×5 grid, with widgets/overlays
arrays and valid sections (`pages`, `overlays`, `favorites`). Version 3 supports
favorites-only backups: `sections:["favorites"]`, empty widgets/overlays, and
`favoriteSignals` containing up to 2048 `{dbc,bus,signal,name}` objects.
`dbc` is a lowercase SHA-256 hash; `bus` is `Confort` or `Chargeur CD`;
`signal` is a nonempty DBC key of at most 256 characters, `name` a nonempty name
of at most 128 characters. Duplicate DBC/bus/signal identities are rejected.
An absent section preserves local favorites during Android restoration; an
explicit empty list can replace them. Merge and undo remain Android-side.
The updated backend is required to accept these new cloud exports; no route or
configuration change is necessary. Its original string is stored without
normalization, preserving unknown fields. Do not include tokens or login
credentials; only dashboard configuration is needed.

Durable creation responds 201 `{id,sha256,created:true}`; an identical replay for
the same device and UUID responds 200 with `created:false`. A different name or
content under the same identity responds 409. Backups are immutable: no
replacement/deletion API. The `{items:[...]}` list returns the latest 100 with
`id,device_id,name,created_at,size,sha256,sections`, without document.
Download returns `id,device_id,name,created_at,sha256,document`; the client
checks identity and checksum before offering local restoration.

Limits specific to these routes: UTF-8 document 32 MiB, envelope and download
64 MiB + 64 KiB, list 256 KiB, eight simultaneous requests, reception 10 seconds,
backend 6 seconds. The document accepts 2560 widgets and 2624 page metadata
entries (64 active pages plus Android recovery margin); overlays remain limited
to 64. These limits change no other API. The relay rejects redirects, false
acknowledgments, incorrect identity and incorrect download checksum.
Backups persist in `/data/c4.sqlite3` and are included in the add-on's HA backups.
No local change constitutes deployment to the HA instance.
## Android pairing and accounts (0.6.0)

Install the `c4_backend-0.6.0.zip` package, rebuild/restart the HAOS application,
then **restart Home Assistant** to load integration 0.5.0.
Also install the updated Android APK.

1. Open the C4 interface from Home Assistant (Ingress).
2. Android: **Réglages → Synchronisation → Configurer le serveur HTTPS**.
   Enter the server address, check the device name, then press
   **Générer un token et demander l’accès**. Keep the dialog open.
3. The request automatically appears in HA with name, manufacturer, model,
   identifier, Android version and application version. Click **Accepter**
   or **Refuser**; this information is declared by the device.
4. After confirmed acceptance, Android saves the token and enables uploads.
   In HA, click the account card to open the workshop without typing.

Only the **last ten requests** are kept **in RAM**, for at most ten minutes.
Restarting the backend forgets them; an eleventh request evicts the oldest.
Processed requests may remain in this volatile history.
**Accepted accounts remain on disk** in SQLite, with the token's SHA-256 hash,
never its raw value. A new acceptance of the same device identifier replaces
its old token. Captures/trips are not deleted.

Android does not save a candidate token before acceptance. Closing the dialog
stops local waiting; reopening it in the same process resumes the request held
in RAM. The request remains visible in HA until expiration or eviction.
If Android kills the process before the accepted token is saved, generate a
new request; the stable identifier prevents account duplication.
A network problem (including HTTP 408/429/5xx) retries the same token.

The list and decisions are private: only through the actual Supervisor Ingress
proxy or the existing administrative token. A browser session cannot administer
pairings outside Ingress. Paired Android tokens authorize only that device's
uploads, not data reading, export or deletion. The two new public HTTPS routes
are POST `/api/c4_vts/pairing/requests` and POST `/api/c4_vts/pairing/status`,
with the candidate token in Authorization.
Do not enable forwarded headers on the backend. The direct port remains closed
by default. Outside Ingress, the existing administrative token remains a fallback.
C4 accounts are devices, not Home Assistant user accounts.
Old shared-token uploads remain compatible; they are not paired accounts and
are not converted into individual authorizations.

Inbox protection: eight new candidates per minute per address at the relay,
thirty per minute overall on the backend. Retries of a known candidate and
status reads do not consume these limits.

The browser session created by a selection lasts at most 24 h and is volatile
server-side; after a backend restart, select the account again.

## DBC navigation since 0.5.2

The message list has its own scrolling. Search accepts message names,
hexadecimal or decimal CAN identifiers and signal names. Clicking a signal
result opens its message and that signal. The counter shows the number of
matching messages. On mobile, the compact list sits above the detail view.
A filter that hides the open message preserves its details; the recall button
lets you find it again.


## DBCs generated on Android since 0.5.0

After updating the backend, restart the HAOS application, then **restart
Home Assistant** to load integration 0.4.0's new route.
The relay now receives DBCs at `/api/c4_vts/dbcs` and forwards them to
`/api/v1/dbcs`. No new port or token is necessary.

Generating or restoring a PSA-RE vehicle profile on Android places its DBC in
a durable queue. Upload uses the existing trip HTTPS address and C4 token;
the `/trips` path automatically becomes `/dbcs`. Failures remain pending and
are retried with periodic synchronization. Android acknowledges the upload
only after receiving the correct identifier and SHA-256.

In **Dumps CAN**, reload data, open a dump, then select the received reference
in **DBC enregistrée active**. If only one compatible reference exists,
decoding selects it automatically. Channel names Confort, Chargeur CD and
LS.CONF are compatible; an existing manual choice is preserved. The PSA-RE
repository is not uploaded: only the generated DBC file and its provenance
are transmitted.

Resending the same file creates no duplicate and never replaces revisions
edited in the viewer. Project provenance identifies the Android device and
PSA-RE revision; signals remain at “candidate” confidence.
Local saving and generation remain possible without a network connection.

## Regular Home Assistant HTTPS — bundled installation since 0.2.0

The app now contains the `C4 VTS Backend` integration. Leave
`install_integration: true` in its configuration. On first startup, it copies
its managed files into HA's custom integrations folder, then advertises its
presence to Supervisor. **Restart Home Assistant once** if the integration is
not yet loaded. Discovery automatically creates a single entry in
**Paramètres → Appareils et services**.

If discovery has not completed after restarting, use **Ajouter une intégration
→ C4 VTS Backend**, then submit the form with no fields. This fallback targets
the local backend; no file copying or HA administrator key is required.

Example Android reception URL (replace the domain with your own):

`https://ha.example.org/api/c4_vts/trips`

It uses HTTPS already in service, without a new port or NPM change.
Android keeps its C4 token, including `test` for explicitly requested testing.
The relay forwards trip POSTs and, since 0.3.0, captures through
`/api/c4_vts/captures`: it does not publish the backend's read, export or deletion
routes. The viewing interface remains accessible through Ingress in HA.

The relay waits for storage before a 200/201 success. A backend outage, false
acknowledgment, redirect or unloaded integration produces an error so Android
keeps the trip pending. Limits: 2 MiB per request, 64 KiB per response, eight
simultaneous uploads, 10 seconds for body reception and 6 seconds waiting for
the backend after reception.

The app has write access to the HA configuration folder only to install and
update its integration. It does not edit HA YAML or private storage.
A hash marker identifies its files; any unexpected local modification blocks
overwriting. Replaced versions are backed up in `/data/integration_backups/`.
Updating integration files may require another HA restart; the app never
triggers it automatically. Uninstalling the app does not automatically remove
the integration: remove it in Appareils et services and delete its managed
files if desired.

## Local installation

1. Copy **the entire `c4_backend` folder** into `/addons/` on HAOS. The files
   `config.yaml` and `Dockerfile` must therefore be in `/addons/c4_backend/`.
   The archive produced by `package.ps1` already contains this parent folder.
2. In **Paramètres → Applications → Installer une application**, use
   **Rechercher des mises à jour** or reload the store if the local application
   does not appear. Open **C4 VTS Backend** and choose **Installer**.
3. In its configuration, set `api_token` to a private random secret of at least
   32 characters. Do not use the HA administrator token.
   To generate one on a machine with Python:
   `python -c "import secrets; print(secrets.token_urlsafe(32))"`.
   Keep it in a password manager and also enter it in Android.
   For testing, version 0.1.1 also accepts exactly `test`, at the owner's request.
   Do not keep this predictable token for an Internet-exposed API.
4. Leave `mqtt_enabled: true` to use HAOS Mosquitto. Credentials are requested
   from Supervisor; no MQTT password needs copying into the project.
5. Start the application, then open its web interface. Enter the token to view
   data. The token is retained in this browser until the **Se déconnecter** button.
   **Recharger les données** refreshes lists without requesting it again.

The backend listens over HTTP on its internal network, port **8099**. No host
port is published by default. The Ingress interface alone is not a stable
Android API URL.

## Android Saves and automatic decoding (0.4.0)

In the Android logger, **Sauvegarder et envoyer** freezes new entries and starts
their HTTPS upload immediately. Capture can continue. Each Save is sent in
chunks of 250 entries with a stable identity; the local queue retains chunks
until the server confirms storage. An unavailable network leaves the Save
pending and synchronization resumes it. CSV export remains separately available.

Saves appear directly in **Dumps CAN**, with the source device and reception
progress. No import or conversion button is necessary.
**Recharger les données** also refreshes the open dump. Chunks received before
an interruption are preserved; replay does not create a new dump.

Choosing a channel displays its decoding with the **DBC enregistrée active**
for that channel. If only one database exactly matches the bus, it is selected
by default; otherwise use the selector. Subsequent database saves are picked
up on reload. The revision used is displayed. Unknown messages and incorrect
DLCs remain visible without invented values. The editor draft remains reserved
for the experimental preview.

Deleting a received Save also erases its component raw captures.
Deletion is remembered so a retry after a lost acknowledgment does not recreate it.

## DBC editor (0.3.0)

In **DBC**, create a database for a logical bus or import a `.dbc` file.
Select a message then a signal to edit its position in the bit grid,
Intel/Motorola order, signedness, factor, offset, unit, enumerated values and
multiplexing. Names follow DBC syntax. Saving creates an immutable revision;
restoring a version creates a new revision. DBC export preserves imported
attributes. The JSON archive also contains source/confidence notes and history.

In **Dumps CAN**, import an Android-exported CSV or a classic candump file after
consenting to raw storage. Already synchronized captures also open from
**Trajets**. Choose the channel explicitly; the same ID on two channels or in
standard/extended format remains distinct. Associate the dump with a revision
to retrieve the reference used. Preview applies the current draft without
saving it and shows DLC/multiplexing errors.

Limits: DBC 1 MiB / 1 000 messages, classic CAN 0–8 bytes; dumps 8 MiB /
100 000 records / 32 channels. CAN FD and RTR are explicitly rejected.
Frame lists and previews are paginated, with the total displayed.
Single-level multiplexing is supported; nested selectors are rejected before
decoders are constructed. Simulated data and signal hypotheses do not constitute
vehicle validation. No CAN command is transmitted.

Projects and revisions are in SQLite; dump sources and normalized frames are
in `/data/editor/dumps/`. The app's HA backups include them. Deleting a dump
actually erases its files; if storage is locked, deletion remains pending and
resumes at restart. This release also includes Android capture relay files:
the integration also moves to 0.3.0. Restarting Home Assistant loads the new
reception route.

All `api/v1/editor/` routes remain private in Ingress, with the C4 token.
The public trip HTTPS relay remains unchanged.

## Alternative: HTTPS access with Nginx Proxy Manager

This alternative is unnecessary with the bundled integration described above.

First check the instance's configuration: the presence of Nginx Proxy Manager
does not prove that it already terminates HTTPS for `ha.example.org`.

Two possibilities, depending on existing routing:

- Dedicated host, for example `canorama.example.org` **if its DNS and certificate
  are configured**: route to the backend's internal address and port 8099.
  The expected Supervisor name for a local installation is
  `local-c4-vts-backend`; verify resolution from Nginx Proxy Manager.
- Dedicated route on the existing domain, for example `/c4/`: strip this prefix
  before forwarding to the backend. Preserve existing HA routes.

Configure TLS with a valid certificate and a body limit of at least `2m`.
Forward the `Authorization` header and do not enable API caching.
The backend itself limits the body to **2 MiB**, even without Content-Length.
Do not expose the HTTP port directly to the Internet.

If the proxy cannot resolve the container, a host port can be configured in
the application's Network section and targeted from the local network.
This option broadens network access: enable it only after checking routing
and firewall configuration. The token remains required even over internal
HTTP and through Ingress.

## Android settings

In **Réglages → Configurer la synchronisation HTTPS**, enter:

- the Home Assistant HTTPS prefix, for example `https://ha.example.org`, or
  `https://ha.example.org/c4` if integration routing uses this prefix;
- this HAOS application's private token.

Android constructs the suffixes `/api/c4_vts/trips`, `/api/c4_vts/captures` and
`/api/c4_vts/dbcs`. Do not enter an internal `/api/v1/` route: it belongs to the
backend, behind the integration relay. The old full address ending in
`/api/c4_vts/trips` remains accepted.

The Android application sends pending completed trips about every 30 seconds.
Without a network or on error, they remain in SQLite on Android. The backend
deduplicates by `(device_id, id)` even after restarting. An identical replay
responds 200; creation 201; different content for the same identifier 409.
Android clears the “pending” state only after a 2xx code.

**Current trips come from the simulator** and are published as such.
The `source: vehicle` field, when sent by future real acquisition, remains a
sender declaration, not validation of CAN decoding.

## API v1

All `/api/` routes require `Authorization: Bearer <jeton>`. There is no bypass
through Ingress headers. `/health` reveals only version/status, and `/` serves
the empty interface. Responses are not cached.

| Method | Route | Function |
|---|---|---|
| POST | `/api/v1/trips` | Receive an Android trip |
| GET | `/api/v1/trips?limit=100&offset=0` | Trips, newest first |
| POST | `/api/v1/captures` | CAN statistics, optional samples |
| GET | `/api/v1/captures?limit=20&offset=0` | Paginated captures |
| POST | `/api/v1/captures/{device_id}/{id}/annotations` | Annotate a capture |
| GET | `/api/v1/export` | All data and annotations as JSON |
| DELETE | `/api/v1/trips/{device_id}/{id}` | Delete a trip |
| DELETE | `/api/v1/captures/{device_id}/{id}` | Delete capture, file and annotations |

If a file is locked or inaccessible during deletion, the API responds **503**
and keeps a durable deletion intent. Retry the same request after restoring
storage access; restarting also attempts to finish interrupted deletions.
Captures being deleted are no longer offered for reading/export, but their
files may remain until success. A **204** confirms actual file deletion.

Accepted Android format (Unix timestamps in **milliseconds**):

```json
{"device_id":"radio-123","id":7,"started":1796166000000,"ended":1796169600000,"distance_km":50.0,"fuel_litres":3.5,"complete":true}
```

The optional `Idempotency-Key` header must be exactly `device_id-id`, as in the
existing Android client. Device identifiers accept only ASCII letters, digits,
hyphens and underscores, with a length of 1 to 64 characters.
Unknown fields, negative/non-finite numbers and reversed times are rejected.
Distance, fuel and estimated period are bounded to one billion in their unit.
An unrepresentable derived result is reported as unavailable.

Statistical capture example:

```json
{"device_id":"radio-123","id":3,"started":1796166000000,"ended":1796169600000,"frames":[{"bus":"Confort","can_id":416,"extended":false,"dlc":4,"count":100,"period_ms":100.0}]}
```

Classic CAN, at most 10 000 statistics per capture, DLC 0–8; 11-bit identifiers
or 29-bit if `extended: true`. To add `samples: ["01020304"]`, explicitly include
`raw_consent: true` at the root. Each sample must contain exactly DLC hexadecimal
bytes; at most 16 samples per signature. Consent is never inferred from the
presence of data.

Annotation: `{"text":"Bouton volume observé","confidence":"candidate"}`.
The levels are `observation`, `candidate`, `confirmed`; these are manual labels.
The backend does not automatically declare a CAN correspondence.

## Home Assistant sensors

Enable the MQTT integration and its discovery. The first device's sensors
appear after its first received trip: distance, fuel, duration, average speed,
consumption, end date and **source** of the last trip.
They describe the chronologically latest trip, not the latest received request.
Incomplete consumption/average speed or values without distance/duration are
unavailable. The sensors are not cumulative odometers.

Retained topics: `homeassistant/sensor/c4_vts_<appareil>/.../config`,
`c4_vts/<appareil>/last_trip`, `c4_vts/backend/availability`.
Availability refers to the backend, **not vehicle presence**.
Republishing every 30 seconds and after reconnecting; received trips stay
stored even if MQTT is down. After deletion, retained state is recalculated
on the next cycle and becomes unknown if no trip remains.
The device identifier is kept in a small technical table to enable this reset.
HA backups and history already recorded by Recorder are not erased by the
backend API. If broker credentials or address change, restart the backend
to request its configuration from Supervisor again.

## Backup and token

Data is in `/data/c4.sqlite3` and `/data/captures/*.json`, included in application
backups. `backup: cold` asks Supervisor to stop the application during backup
to ensure file/database consistency.

Changing `api_token`, saving and restarting the application immediately revokes
the old token after restart; update Android too. This personal backend does not
offer per-device accounts or permissions. No token value or MQTT credential is
written in application logs.

## Scope of this delivery

No DBC editor, statistical learning or automatic CAN transfer from Android.
Capture routes already allow voluntary ingestion through the API.
No CAN command, no VIN/GPS/audio required. Vehicle validation, building the
container on HAOS and remote HTTPS testing remain necessary before considering
the installation operational.
