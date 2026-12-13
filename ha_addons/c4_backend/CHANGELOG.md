# 1.2.0

- Align the add-on, bundled integration and HTTP/MCP identities with CANorama 1.2.0.
- Companion Android release reorganizes settings and plugin install/remove/run.
- Companion firmware supports confirmed TX on the single configured CAN bus.
- Preserve existing accounts, data, routes and MQTT topics; no migration.

# 1.1.0

- Align the add-on, bundled integration, HTTP API and MCP server identity with
  the global CANorama 1.1.0 release; refresh browser asset version identifiers.
- Companion Android release adds verified APK updates, versioned GitHub ESP
  firmware selection, redesigned CAN settings and permanent C5 USB recovery.
- Home Assistant accounts, stored data, proposal validation, routes and MQTT
  identifiers remain unchanged. No new data migration is required.

# 1.0.0

- English, French, German, Spanish and Italian across Ingress, native integration
  settings and add-on settings, with automatic detection and remembered choices.
- Translated OAuth consent, AI instructions and known diagnostic presentation,
  preserving authentication, account isolation, drafts and pending operations.
- English documentation and refreshed Android dashboard catalogue fingerprints.
- Existing storage, device identities, routes and MQTT topics remain compatible.

# 0.11.8

- One MCP connection can access multiple explicitly authorized devices.
- Added list_accounts and account_id selection on private tools, without merging
  data or automatically broadening existing connections.
- Edit the devices of an existing connection, including its OAuth refresh family;
  revoked access remains revoked.
- A draft keeps a single recipient and can cite evidence from other authorized
  devices with explicit provenance.
- Prompt refocused on dashboard changes justified by received data, without
  rebuilding or correcting DBCs.

# 0.11.7

- Added a complete prompt to Propositions IA with automatic copy and manual fallback.
- Draft submission included for all authenticated connections, existing or new;
  removed the separate submission checkbox and permission.
- Compatibility with old OAuth scopes preserved. Authentication, account isolation
  and human validation of proposals unchanged.

# 0.11.6

- Propositions IA uses only the current account, without a selector.
- Removed the historical unassigned-account mode and its MCP access.
- Targeted cleanup of old ownerless data and its SQLite migration copies,
  preserving all assigned data and DBCs.
- Removed old global reassignment routes. Paired sessions remain necessary to
  view or upload private data.

# 0.11.5

- OAuth connection highlighted in a tab open by default.
- Network, manual keys and technical tools grouped in Avancé.
- Returning to OAuth clears any newly displayed key from the interface.

# 0.11.4

- The editor automatically retrieves the last opened DBC, per account and browser,
  and reloads its current server revision without replacing a draft. Stale responses,
  changed accounts and manual selections remain subject to priority handling.
- Simplified first MCP step; HA address hidden in advanced network settings closed
  by default, while automatic retrieval of HA settings is preserved.
- OAuth flow highlighted; explicit Windows steps after creating a personal key,
  commands without embedded secrets and environment-variable configuration.

# 0.11.3

- Periodic refreshes of the Assistant IA tab no longer briefly disable controls.
  Explicit actions and their final refresh keep their double-click protection lock.
- Automatic refreshes coalesced and stale responses ignored when a user action has
  started, without clearing form edits.

# 0.11.2

- Application and panel renamed CANorama, preserving technical identifiers/routes/
  data so no new installation is created.
- AI sharing and proposals default to the authenticated session's account, without
  inferring the account from the list or persisting an old choice.
- External address prefilled from HA's current `external_url` setting, without
  trusting Host or the browsing origin.
- No AI access enabled or existing authorization reassigned automatically.

# 0.11.1

- Fixed actual loading in Home Assistant: let HA automatically register OPTIONS/CORS
  for OAuth views, without duplicating their route.
- View startup test with the real aiohttp router and automatic preflight registration
  to reproduce and prevent this conflict.
- Same storage and permissions as 0.11.0; restart HA after updating.

# 0.11.0

- Persistent account-private AI proposals, verified evidence, pinned DBC reference,
  validation/preview and bounded before/after comparison.
- Idempotent MCP submission with UUID; status and decision receipt lookup.
- Explicit acceptance/rejection from HA only: new dashboard backup or DBC copy,
  without changing the original database or Android dashboard. Copy creation and
  decision receipt in the same transaction.
- Optional `canorama.proposals` permission, separate from read-only access. Old
  keys/consents remain read-only; no elevation through OAuth refresh.
- Complete DBC coverage report on selected captures: messages/signals, unknowns,
  incompatible DLCs, candidates, inactive multiplexing and errors kept distinct.
  Paginated lists, bounded evidence and snapshot hashes to detect changes while browsing.
- MCP relay 0.11.0: preserves the OAuth scope challenge on HTTP 403; restart HA
  after updating to load this relay.

# 0.10.0

- Statistics and time series by decoded signal or raw byte/bit, before/after-marker
  comparisons, temporal correlations without crossing sessions and supported
  hypotheses about counters, frozen values and outliers.
- Complete per-account reading of the add-on's local backups, exact pagination and
  checksum; explicit import of Android JSON exports from Ingress.
- Stronger validation based on Android contracts (recipes, dependencies, panels,
  types/renderers, bounds, conditions) and bounded representative SVG preview.
- Assistant IA tab: settings, account selection, keys shown once, revocation,
  OAuth client approval and actual public HTTPS test.
- OAuth code + PKCE S256, discovery, DCR, explicit HA consent, read-only scope and
  audience, expiration and rotating refresh with replay detection.
- Persistent keys and authorizations, secret hashes only. No MCP write access or
  CAN transmission; manual V1 token preserved.
- Restart HA after updating for integration 0.10.0's OAuth relays.

# 0.9.0

- Stateless Streamable HTTP MCP with JSON responses for native clients accepting
  a dedicated Bearer (including Codex). No required subscription or AI provider.
- Complete, paginated reading of DBCs, revisions and exact hashes; isolated access
  to consented dumps from the chosen account, markers and annotations.
- Decoding with explicit DBC/revision, time and CAN filters, period/DLC/variable-bit
  statistics and signature comparison between captures.
- Catalogue exported from Android sources and non-persistent dashboard proposal
  validation; hypotheses still require vehicle verification.
- Separate token, disabled by default, without writes or CAN transmission. Bounded
  HTTPS `/api/c4_vts/mcp` relay. Restart HA to load integration 0.9.0.

# 0.8.1

- Favorite addresses editable from Android and HA: add, edit, enable and delete,
  with synchronization in both directions.
- Persistent per-account Android FIFO queue; idempotent acknowledgments prevent
  duplicates after a network interruption. A rejected operation blocks later ones.
- Common order defined by transactions received by HA, not offline device clocks.
  An edit does not recreate a deleted address.
- Automatic HA list refresh without clearing the current form.
- Dedicated HTTPS relay for mutations of the paired device's list only.
  Restart HA after updating integration 0.8.1.

# 0.8.0

- Adresses favorites tab: entry, editing, enabling and deletion per paired account,
  without prefilled personal data.
- Durable, isolated SQLite storage; normalized names for voice commands.
- Bounded HTTPS GET relay to read only the paired Android device's list, without
  opening other reads or writes to device tokens.
- Private Android cache bound to server/device/token and GPS destination selection.
- HA integration 0.8.0: restart HA after updating for the new route.

- Web login through account selection only: no token field or fallback form,
  even outside Ingress or after session expiration.

# 0.7.0

- Dedicated Appairage section and banner displayed only for pending requests.
- Trips, captures and dumps private to the selected account, including exports,
  downloads, annotations, decoding and deletion; common DBCs preserved.
- Transactional migration of existing data to the chosen account, with SQLite
  backup and idempotent Android retries, including multi-chunk captures.
- Device names removed from data dialogs and download filenames.
- Immutable, named cloud dashboard backups stored in SQLite.
- Idempotent creation, listing of the latest 100 backups, exact download and
  verified SHA-256, without deleting/replacing previous versions.
- Existing accepted C4 token and HA HTTPS; reads limited to the device itself.
- HA integration 0.7.0: dedicated bounded backup relay. Restart Home Assistant
  after updating; other routes and limits preserved.
# 0.6.0

- Selection of accepted accounts/devices from Ingress, without copying a token.
- Android generates a random token and requests pairing with name, manufacturer,
  model, identifier, Android version and application version.
- HA inbox: accept/reject, automatic refresh, last ten requests in RAM only,
  expiration after ten minutes.
- Accepted accounts persistent in SQLite; token hash only.
- HA integration 0.5.0: HTTPS relay limited to requests and their status.
  Restart Home Assistant after updating to load these two routes.

# 0.5.3

- Display long message and signal names on multiple lines in DBC navigation,
  without truncating them.

# 0.5.2

- Compact DBC message navigation: independently scrolling panel, search by message
  name, CAN ID or signal name, counters and direct access to the matching signal.
  Layout adapted to narrow widths.

# 0.5.1

- Immediately acknowledge strictly identical resubmissions of an already stored
  DBC, without repeating the full analysis. This recovers a lost acknowledgment
  when the initial import exceeded the HTTPS relay timeout.

# 0.5.0

- Automatic receipt of DBCs generated on Android through `/api/v1/dbcs`, with
  SHA-256 hash, verifiable acknowledgment, duplicate-free import and preservation
  of changes made in the web editor.
- Received references available in the dump viewer's DBC selectors.
  Confort, Chargeur CD and LS.CONF channels share the same logical bus.
- HA integration 0.4.0: new HTTPS `/api/c4_vts/dbcs` relay; restart Home Assistant
  after updating integration files.

# 0.4.2

- Present received dumps in a table with reception status and an Ouvrir button.

# 0.4.1

- CAN dumps: list and manual import on opening, separate detail view with return to list.
- Remove CAN captures and their unnecessary loading from the Trajets tab.

# 0.4.0

- Android Saves appear directly in Dumps CAN, with received-chunk progress,
  recovery after interruption and duplicate-free replay.
- Automatic decoding with the active saved DBC per bus and its latest revision,
  independent of the editor draft. Errors/unknown IDs remain visible.
- Delete a dump and its source captures; retries do not recreate it.
- HA relay unchanged; app restart only.

# 0.3.0

- Embedded Vue 3 DBC editor: signals, bit grid, multiplexing, enumerations,
  source/confidence, versions and DBC/JSON export.
- Android CSV/candump imports, per-channel/ID statistics, markers, draft decoding
  preview and charts. Synchronized captures can be reused.
- Token requested initially and remembered until logout; data reload.
- Durable storage, revisions with concurrency control and recoverable deletion.
- Android capture HTTPS relay `/api/c4_vts/captures`, integrated with Android
  synchronization; HA restart required to load this route.

# 0.2.1

- Advertise the internal IP assigned by Supervisor for the connection from
  Home Assistant Core; no longer depend on its container-name resolution.
- Restrict the discovered address to Supervisor's internal network.

# 0.2.0

- Bundled HA integration with installation managed at app startup.
- Native HA HTTPS POST `/api/c4_vts/trips` route, without a new port or NPM.
- Supervisor discovery and automatic configuration, with manual fallback flow.
- Bounded relay, without redirects; no success acknowledgment before storage.
- Integration file backups and refusal to overwrite local changes.

# 0.1.1

- Explicitly allow the `test` token at the owner's request for testing.
- Keep authentication mandatory and the minimum length of 32 characters for all
  other tokens. No default-token change.

# 0.1.0

- First HAOS application for the personal C4 VTS backend.
- Idempotent trips, statistical captures and annotations; export and deletion.
- Ingress interface and last-trip MQTT Discovery sensors.
- Simulated-data identification, consent checking for CAN payloads.
