# CANorama (C4 VTS Backend): working instructions

## Localization learnings

Keep canonical message keys and parameters in reactive state, rather than eagerly
translated fragments: a notice created in English must still switch to German.
Locale switching must preserve account identity, unsaved drafts and pending work
without extra API calls; unknown technical detail remains verbatim. OAuth locale
assets stay inline under the existing nonce CSP; never relax that policy to load
translations. See [localization maintenance](../../LOCALIZATION.md).

This folder contains the local Home Assistant OS application (add-on), its Ingress interface and the custom integration that relays Android uploads. Read `README.md` and `DOCS.md` before changing contracts or deployment; check the code if these documents describe an older version. Subsequent user requests take precedence over this file.

## Organization

- `app/`: FastAPI API, storage, Ingress interface, DBC editing and decoding, MQTT publishing and integration installation. Persistent data lives in add-on storage; do not confuse it with source files.
- `integration/c4_vts/`: Home Assistant integration and public HTTPS relay to the add-on's internal API. Android sends trips, captures and DBCs to `/api/c4_vts/trips`, `/api/c4_vts/captures` and `/api/c4_vts/dbcs`; the relay forwards them to the corresponding `/api/v1/` routes.
- `tests/`: tests for the API, relay, installation, storage and related functionality. `config.yaml`, `Dockerfile` and `package.ps1` define the add-on and its package.
- The Android application is in `../../android/app/` relative to this folder. Its server setting accepts an HTTPS prefix and constructs suffixes in code; preserve contract compatibility on both sides.

## Functional constraints

- Vehicle communication is currently simulated in this project. Do not add hardware communication or CAN transmission without an explicit request; community DBC references are hypotheses to validate, not confirmed data.
- Preserve both target buses: Confort and Chargeur CD. Do not assign a DBC definition to a frame from another bus without a verified match. Keep unknown frames and incompatible DLCs visible.
- Preserve existing data and queues: successful synchronization must mean confirmed storage and match the submitted identifier. Retries must be idempotent, including capture chunks and DBCs. Do not mark an upload as received on an error or redirect.
- Raw captures and DBC files may contain private information. Respect the user's upload choices; do not expose tokens, credentials or vehicle data in logs, tests or archives. The `test` token is an owner-requested test configuration, not a production secret.
- The Android API uses HTTPS and its C4 token; the add-on communicates over the internal HA network. Do not bypass authentication checks, request limits or acknowledgment validation. MQTT is an optional internal add-on feature, separate from Android transport.

## Verification

### Lesson learned: Home Assistant HTTP preflights

Home Assistant adds OPTIONS/CORS to `HomeAssistantView` itself: do not
declare an `options()` method in an integration view, even if the standalone
aiohttp relay supports OPTIONS. Otherwise the duplicate route prevents the
component from loading. Mounting tests must use the real aiohttp router with
automatic preflight registration, and deployment must verify the C4 entry's
**loaded** state: an MCP GET 405 can exist after partially failed setup and does
not, on its own, prove that the relay is operational.

In PowerShell, from this folder, with Python 3.13 and `uv`:

```powershell
uv run --python 3.13 --with-requirements requirements-test.txt python -m pytest -q
```

Run at least the tests targeting the changed areas; use the full suite if the change affects a shared contract or storage. MQTT tests use a local peer. If dependencies or permissions are unavailable, state precisely which checks were not performed.

## Packaging and installation

`powershell -NoProfile -ExecutionPolicy Bypass -File ./package.ps1` creates an archive in `dist/` containing the `c4_backend/` folder. For a new release, keep `config.yaml`, the archive name in `package.ps1`, release notes and deployment instructions consistent. Check archive contents: never include secrets, local databases or user data.

On HAOS, the add-on is installed under `/addons/c4_backend/`, then rebuilt/restarted from the application store. The add-on installs the integration when `install_integration` is enabled; changes to its files may require a Home Assistant restart to load new routes. Follow `DOCS.md`, preserve configuration and data, then verify the routes and acknowledgments actually deployed. Do not claim a local change is installed on HA without verifying it on the instance.

A rename preserves existing slugs, domains and routes. If the Ingress panel title
remains cached after an update, refresh only that panel by toggling `ingress_panel`
off/on and restoring its initial visibility, without a global HA restart; do not
enable a panel that was initially hidden. Update the existing entry's title through
WebSocket `config_entries/update`, without recreating the entry or its data.

### Lesson learned: MCP sharing and code-server transfer

A multi-device MCP token is never a global context: keep one owner per operation,
a separate list of authorized devices and explicit evidence provenance. Changing
the default selection must not broaden existing connections or their refresh family.

An HA session may be tab-scoped: a new tab may require sign-in while the shared tab
remains authenticated; reuse the latter without touching other tasks' authentication
flows. In code-server, explicitly create a new terminal and check its number before
typing anything. For a long text patch, avoid a huge single-line zsh command: a short
Python receiver reading Base64 chunks of fewer than 4096 characters until an end
marker avoids shell highlighting/editing overhead; wait for its ready signal and
validate all hashes before writing, then again after transfer.
