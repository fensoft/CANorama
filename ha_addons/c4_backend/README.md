# CANorama for HAOS

## Interface languages

The Ingress workshop and OAuth approval page support English, French, German,
Spanish and Italian. The language selector is available before and after login.
Automatic mode follows the browser language (including regional variants), with
English fallback. An explicit choice is saved locally when browser storage is
available; changing language never reloads the account, drafts or active work.

Home Assistant configuration descriptions and integration dialogs use native HA
translations. MQTT discovery metadata uses invariant English because retained
entities are shared across viewers; browser language never changes their names,
identifiers, topics or units. DBC definitions and user-entered content are not
translated.

UI catalogs are in `app/static/locales/`. After editing them or the shared runtime,
run `python app/build_i18n.py` to regenerate the self-contained offline bundle.
No translation service, external script or network dependency is used.

**New in 1.2.0:** global version alignment with the redesigned Android settings,
plugin lifecycle and confirmed single-bus CAN firmware. Existing data is retained.

**Since 1.1.0:** global version alignment with the companion Android/ESP
release, including HTTP/MCP identities and bundled integration. No data migration.

**Since 1.0.0:** five-language interfaces, localized OAuth consent and native
configuration, and English documentation. Existing accounts and data are preserved.

**Since 0.11.8:** access multiple paired devices through the same MCP connection,
with explicit selection and editing of existing connections. Data remains separate;
the AI identifies the device being consulted and the recipient of each draft. The
prompt targets only dashboard changes justified by received data, without rebuilding DBCs.
The prompt can be copied from **Propositions IA**; draft submission is included for
every authorized connection. Acceptance remains exclusively human in Home Assistant.

**Version to install: 1.2.0**. The session account and external URL configured in
HA prefill the AI screens. Technical identifiers remain unchanged.

## AI proposals and DBC coverage (0.11.0)

The **Propositions IA** tab stores dashboard/DBC drafts with their explanation,
evidence, reference revision and before/after comparison. Acceptance creates a
**new backup** or a **separate DBC copy**, without replacing existing content;
rejection preserves the decision. AI submission is included in every account
connection, without an additional permission checkbox.

The DBC coverage report details observed/unobserved messages/signals, unknown
frames, incompatible DLCs and candidate leads, with pagination and capture hashes.
Not observed does not mean absent from the vehicle.
See [usage and permissions](DOCS.md#ai-proposals-and-dbc-coverage-0110).

## AI assistant via MCP (0.10.0)

An AI-provider-independent MCP server for **reading data and submitting drafts**:
complete DBCs, dumps, signal analyses and charts, comparisons around markers,
correlations and hypotheses about counters/frozen values/anomalies. Local backup
reading and stronger Android validation, with a representative SVG preview.
No model runs in Home Assistant.

MCP is disabled by default. In **Assistant IA** through Ingress: select the devices
to share, check the HTTPS URL taken from HA settings, then enable it.
OAuth code/PKCE connection with HA approval, or a revocable personal key.
The Android token gains no read permissions. Local JSON exports can be explicitly
imported into the current account.
See [activation, connection and limits](DOCS.md#ai-assistant-mcp-0100).

## Favorite addresses (0.8.1)

In the **Adresses favorites** tab, enter spoken names and addresses for the selected
C4 account. Add, edit, hide or delete without affecting trips, captures, DBCs or
backups. The initial list is empty.

The paired head unit can add, edit or delete its addresses over the existing
HTTPS/C4 token connection, then choose a Waze or Google Maps destination.
Android changes are saved in a persistent FIFO queue until HA confirms them;
an error preserves and blocks the queue, without silent loss. HA serializes
changes from both sides in arrival order. An offline edit of an address deleted
on HA is rejected, not recreated. The application keeps an account-bound private
cache. HA integration **0.8.1** must be loaded (restart HA after updating) for the new route.

Personal HAOS application: receives Android trips and annotated CAN captures,
with SQLite storage and last-trip sensors through local Mosquitto.
It replaces the OVH hosting described in the old specification.

Since **0.2.0**, the HA integration is bundled and installed when the app starts.
After its first load (restart HA if necessary), Android uses HA's regular HTTPS:
for example **`https://ha.example.org/api/c4_vts/trips`**.
No additional port or Nginx Proxy Manager setting is required.
Leave `install_integration` enabled; configuration appears automatically in
**Appareils et services** through Supervisor discovery.

See [installation and API](DOCS.md). The host port is disabled by default.
The backend refuses to start until a private token is configured.

Since **0.7.0** (add-on and integration), named dashboard backups can be kept in
SQLite and restored over existing HA HTTPS, using the accepted C4 token.
Restart Home Assistant after updating.

## Status

- Trip API compatible with the existing `SimulationService.syncTrips()`.
- Statistical capture API, consent-based samples and annotations.
- Visual DBC editor in Ingress: messages, Intel/Motorola signals, multiplexing,
  enumerations, history, import/export and CAN dump decoding preview.
- Android CSV/candump import and opening synchronized raw captures, comparison
  by channel and identifier, markers, charts and revision association.
- Persistent browser login, data reload and logout.
- MQTT Discovery publication of the last trip, reconnection and disk recovery.
- Data without a `source` field is explicitly treated as simulated.
- The editor does not automatically validate decoding hypotheses; source and
  confidence remain attached to definitions. No CAN transmission.

## Local tests (PowerShell)

From this folder, with Python 3.13 and uv:

```powershell
uv run --python 3.13 --with-requirements requirements-test.txt python -m pytest -q
```

The MQTT test uses Paho and a local TCP MQTT peer, without connecting to the home
Mosquitto instance. It checks actual transmission, retained messages and clearing
the published state after deleting the last trip.
A second test starts the server in a separate process and checks the Android
contract, duplicate-free replay and chunked upload limit over HTTP.

To produce the archive to copy to HAOS:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File ./package.ps1
```

The archive contains only required sources, dependencies and documentation.
It contains no token, local database or vehicle data.
