# CAN bridge protocol v1

Permanent C5BL1 USB recovery is a separate pre-application protocol; see
[recovery protocol and layout](recovery/README.md). USB application command
`{"type":"recovery_enter","version":1,"rid":"recovery"}` requests a reboot
into that loader when a CAN session exists. It does not write flash and is not
implemented by TCP or portable simulation.

TCP Windows default :29500; ESP USB Serial/JTAG. UTF-8 JSON objects terminated
by LF; maximum 2048 bytes excluding LF. CRLF accepted. No console logs on USB.
All requests use `type`; commands use a string `rid` echoed by `ack` or `error`
(`code`, `message`). Integers up to 64 bits use decimal strings. Times are µs.
Bus is exactly `Confort` or `Chargeur CD`. Classic CAN only, DLC 0–8. Data is
uppercase contiguous hexadecimal with exactly 2*DLC characters. IDs are numbers,
0–2047 standard, 0–536870911 extended; `extended` is mandatory boolean.

Direction is relative to the radio/application. In the **simulated backend**,
vehicle generation, manual library sends, periodic library playback and resets
are incoming **RX** and feed plugin conditions. Plugin responses are outgoing
**TX**. Capability `vehicle_simulation_rx:true` identifies this behavior.
On the **hardware backend**, real receives remain RX and confirmed manual,
library or plugin emissions remain TX. A client cannot spoof physical RX using
a `direction` field. Existing historical records are not relabeled.

## Connection and replay

Before a CAN session exists, the ESP application emits a USB-only presence
line on its first eligible task iteration and every 2000 ms, independently of
host detection: `{"type":"usb_beacon","version":1,"uptime_ms":"2000","phase":"starting","host_detected":false,"reset_reason":1}`.
`uptime_ms` is an unsigned decimal string in milliseconds; `phase` is `starting`
until application initialization completes, then `ready`. Boolean `host_detected`
reports the SDK's USB host detection result for diagnostics only; `false` never
suppresses an emission attempt. `reset_reason` is a small integer from the
ESP-IDF reset-reason enum for diagnostics, not a firmware identity or proof that
a panic belongs to the current session. This is a bounded,
best-effort diagnostic, not a hello, CAN-ready event, heartbeat, or firmware
identity. It causes no CAN transmission or filesystem write. Slow/unread hosts
do not accumulate an unbounded queue or catch-up burst. Beacons stop after a
successful session hello and resume after disconnect. A partially transmitted
beacon is completed before the hello reply; USB clients tolerate valid late
beacons too. TCP does not accept or emit this message. Android shows detected
presence before hello, but retains the original 15-second handshake deadline
and enables neither session commands nor firmware updates on presence alone.

Client first sends `{"type":"hello","version":1,"boot":"","after":"0"}`.
For reconnect, supply last boot and last contiguous sequence consumed.
Server answers `hello`: `version`, `boot`, `clock_us`, `oldest`, `latest`, `lost`,
`capacity`, `dbc`. All counters except capacity are decimal strings.
`dbc` is `{hash,size,compressed}` (empty hash when absent); hash is SHA-256 of
uncompressed UTF-8 DBC bytes. Source clock is sampled before replay starts.

Server sends `can`: `boot`, `seq`, `timestamp_us`, `bus`, `id`, `extended`, `dlc`,
`data`, `direction` (`rx`/`tx`), `historical` (boolean). Replay reaches the hello
latest sequence then server sends `ready` with `boot`, `clock_us`, `latest`.
If overwritten during replay, `gap` reports `oldest`, `lost`; resume at oldest.
Client sends `{"type":"received","seq":"42"}` after processing contiguous
frames. Deduplicate with boot/seq. Never retransmit pending send/keys on reconnect.
Frames remain in the bounded ring until overwritten, even after acknowledgment.
An acknowledgment is session-local; Android remembers its own cursor. Reconnect
without an Android cursor replays the available ring. Historical frames are
decoded/logged, never used to fire live actions.

Estimate Android wall time = hello-receive wall time -
(hello.clock_us - can.timestamp_us)/1000. Boot changes reset the time anchor/cursor.
New frames after replay use the same clock mapping. Wall dates are estimates.

## Autonomous gzip captures (ESP)

`capture_gzip:true` in hello/status advertises these commands. On ESP only,
absence of a real USB host enables an independent gzip journal on LittleFS
**only while the physical backend is selected and started**. Simulated frames,
including simulator generation, manual simulated sends and simulated replays,
remain in RAM/the live stream and never create capture `.part`/`.gz` files.
Switching sources seals the previous physical partial segment before the switch;
existing physical archives remain available regardless of selected backend.
Host detection uses USB SOF, not protocol hello/received or power presence: an
attached PC/Android host returns to the original RAM-ring/stream mode even when
no application reads. Detaching the host resumes autonomous recording.

The journal contains original `can` JSON lines (UTF-8/LF), with original boot,
sequence, monotonic timestamp and `historical:true`. One gzip file is completed
each source-clock minute, including during silent ticks; empty minutes produce
no file. Attaching a host seals the partial file. A 1 MiB uncompressed segment
limit may split a busy minute further. Each member is at most 2 MiB compressed.
Compression is streaming, with buffered block writes, no raw flash spool.

Only completed `.jsonl.gz` files are listed. A power cut may lose the current
`.part` file, reclaimed on the next ESP startup. Completed files survive boots.
The capture quota is 10 MiB of the 14 MiB filesystem. Full quota/write failures
stop the recorder and set status `capture_error`, without deleting completed
captures, changing the RAM ring or formatting storage. `capture_autonomous`
reports this physical/no-host recording eligibility; nonempty `capture_error`
means recording is blocked by storage failure.
Successful explicit deletion clears the capture error and permits retry.

After hello, commands use the usual string `rid`:

- `capture_next`: optional `after` filename (exclusive lexical cursor, not time
  order) → `capture_info` with `eof:true` if none; otherwise `eof:false`, `name`,
  `compressed` (numeric bytes), `sha256` (lowercase hex of the **gzip bytes**).
  Omit `after` to obtain the first remaining file. One metadata object per reply.
- `capture_get`: `name`, numeric `offset` and `length` (1..768) → `capture_chunk`
  with `name`, `offset`, base64 `data`, boolean `eof`. Immutable completed files;
  reading/listing never consumes them. Paths other than generated filenames are
  rejected. Disconnect does not delete captures.
- `capture_delete`: `name`, `sha256` → ack with `name` only after successful
  deletion of the file whose compressed hash matches. Missing file is an error.
  Clients must durably save/validate the complete gzip **before** requesting this.

Android automatically retrieves these files in the background after ready,
independently of live frame processing and DBC synchronization. It validates
size, SHA-256 and gzip CRC/length, fsyncs and renames a local copy, then requests
remote deletion. Failed/interrupted transfers remain on the ESP; a completed
local copy is reused if a deletion reply was lost. Transfers belong to the
connection generation and never migrate to another device.

The transport settings offer **Exporter les archives autonomes gzip (ZIP)** (export autonomous gzip archives as ZIP).
The ZIP preserves each original gzip, including boots/sequences/timestamps;
archives are not fed to live actions or the RAM cursor. They remain independent
of the regular CAN-session CSV export. Previous-boot wall dates are unknown:
do not infer them from the download date or replay actions from the archives.
Windows implements retrieval commands for compatibility/testing but never
enables autonomous recording by default.

## Commands

### Generic ESP plugin (version 1)

`esp_plugins:true` in hello/status/ready advertises support; `plugin` contains
metadata `{type:"plugin_info",hash,size,enabled,suspended,backend,error,sent,emissions}`.
`hash` is SHA-256 of the exact strict JSON UTF-8 bytes; `sent` is a decimal string.
An absent plugin has empty hash and size 0. Collection firmware advertises
`esp_plugins_version:2`, `plugin_count` and `plugin_collection_error`.

Every per-plugin command accepts `plugin_id` (`[a-z0-9_-]{1,48}`), echoed in
its reply. Omission selects legacy identity `default`, not the first remaining
entry. Names are editable document metadata, never file paths or identities.
At most 16 plugins and 128 KiB total JSON (32 KiB per document) are accepted.

- `plugin_list`: optional numeric `offset` (0..16), `limit` (1..2, default 2)
  → `plugin_list` with `plugins`, `offset`, `total`, `eof`, `error`. Each item
  adds `plugin_id`, `plugin_type:"esp"` and document `name` to metadata.
- `plugin_delete`: `plugin_id` → ack only after index and file cleanup succeed.
  The selected plugin's runtime is unloaded immediately, before storage I/O;
  unrelated plugins retain their state. Both index persistence and file deletion
  are attempted even if one fails. A partial failure returns an error, never a
  successful removal ACK. Retry persists a dirty index and cleans orphan files
  even when the runtime ID is already absent. Missing files/IDs are idempotent
  success. Deleting a staged upload aborts it. If storage remains unavailable,
  an error means persistent removal is not confirmed, including across reboot.

Commands use the usual `type` and connection-local `rid`, after hello:

- `plugin_info` → `plugin_info` metadata, with optional boolean `can_write`
  reporting the current backend's ability to transmit. False forbids starting;
  it does not forbid deletion. Older firmware may omit it. Start is still
  checked by the gateway at execution time; clients never override CAN mode.
- `plugin_begin`: `hash`, `size` (1..32768) → ack `offset:0`.
- `plugin_chunk`: `offset`, base64 `data` (1..768 decoded bytes) → ack next `offset`.
  Strict sequential transfer; one active upload across all IDs. A new begin or
  disconnect discards unfinished data; an ID mismatch is rejected.
- `plugin_commit` → ack `plugin` metadata only after complete SHA validation,
  schema compilation and successful atomic persistence. Changed profiles start
  stopped; failure preserves the previous document and execution state.
- `plugin_get`: `hash`, `offset`, `length` (1..768) → `plugin_chunk` with `hash`,
  `offset`, base64 `data`, boolean `eof`. Rejects a changed/absent hash.
- `plugin_run`: boolean `enabled` → ack `plugin` metadata after persisting the
  state. Start requires a writable backend; stop does not. No automatic CAN-mode
  changes, pin setup or listen-only override.
- `plugin_log`: `plugin_id`, `boot`, decimal-string `after`, optional `limit`
  (1..4, default 4) → `plugin_log` with `plugin_id`, `boot`, decimal-string
  `oldest`, `latest`, `next`, boolean `gap`, and `events` entries containing
  decimal-string `seq`, `timestamp_us`, string `event` and `message`.
  Advertised by `plugin_logs:true`. A different boot resets the cursor to 0.
  Each plugin owns its RAM-only 64-entry journal; overwrites report `gap:true`.
  Messages are capped at 160 UTF-8 bytes with controls sanitized, so replies fit
  the 2048-byte transport line bound. No journal events are written to LittleFS.
  Events: loaded/synced/started/stopped/condition_on/condition_off/tx/error.
  TX events follow confirmed sends only; other plugins' activity is excluded.

Packaged Android definitions may contain comments, removed before transfer. Plugin
schema uses **numeric bus 0=Confort, 1=Chargeur CD only inside this document**;
existing wire CAN/HTTP fields remain string labels.

Android's Stop action uses `plugin_delete`, not legacy `plugin_run:false`, and
durably excludes the ID from future catalogue reconciliation. The explicit
Install button reinstalls it without `plugin_run`, even on a nonwritable CAN
backend; Run remains a separate writable-only action. Definitions remain in the
Android package; gateway runtime, file
and volatile journal are removed. A failed cleanup is not reported as stopped
and removed; clients retry it without automatically starting CAN transmissions.

Document: `{version:1,op:"replace",name,policy?,inputs?,conditions?,when?,transmit}`.
A self-contained protocol example used only by ESP tests is
[`tests/fixtures/cdc-plugin.json`](tests/fixtures/cdc-plugin.json); production
definitions remain owned by Android.

- Input: named `{bus,id,extended,max_age_ms}`; freshness is 1..60000 ms.
- Condition: `{input,byte,mask,eq}`, `{all:[conditions]}`, `{any:[conditions]}` or
  `{ref:"named-condition"}`. Byte indices 0..7, mask/eq 0..255, `(byte & mask)==eq`.
  Named references are local, acyclic, and validated even when unused.
- Global `when` AND emission `when`; absent condition means true. Missing,
  expired (`age >= max_age_ms`) or short RX is false. TX never updates the cache.
- Emission: `{key,bus,id,extended,data,period_ms,when?}`. DLC inferred from even
  hex string length (0..8 bytes), classic CAN limits, period 20..60000 ms.
  Unique keys and bus/ID/type identities within the document.
- Policy supports only `missing_rx/expired_rx/short_rx:"false"`,
  `resume:"next_period"`, `catch_up:false`; omitted fields use these defaults.
- Limits: 64 inputs, 64 named conditions, 64 emissions, JSON nesting 32,
  condition nesting 12 and 4096 expanded validation nodes. Unknown/duplicate
  schema fields, invalid types and unsupported policies are rejected.

Execution waits one full period after activation/condition recovery and does
not catch up missed periods. RX history is never restored or replayed as live.
Only configured RX identities are cached, with original source timestamps.
An enabled document resumes after reboot on its saved backend, with fresh RX
required again for its conditions. Disconnect does not stop committed execution.
Backend changes or TX errors stop execution and persist a stopped/error state;
an uncertain TX stops every enabled plugin, including those visited earlier in
the tick, so another plugin cannot retry on the same faulty physical backend.
explicit start is required again. If persisting that emergency stop fails,
the error explicitly reports `arret non persiste` (stop not persisted; reboot cannot guarantee the
stop then). No periodic flash writes: save on commit/run/fault transition only.

Storage uses atomic index `esp-plugins.json` and one versioned envelope per ID,
`esp-plugin-<id>.json`, containing exact JSON string, hash, execution state,
backend and error. Legacy `default` retains `esp-plugin.json` unchanged. With no
index, an existing legacy file migrates as the first entry; an explicit empty
index never reseeds it. New files are published only after index save; failed
publication leaves the prior collection unchanged. No filesystem formatting.
Plugins and the legacy replay library are independent schedulers; avoid enabling
overlapping transmissions in both.

Android's packaged catalogue (`assets/plugins/index.json`) is authoritative and
syncs after ready and before launch. The UI offers only run/stop and log, not JSON
editing, creation, deletion, manual sync or remote import. CDCEmu is the first
packaged entry, not a special engine case. Old editable preferences are archived
in place but ignored. Remote IDs absent from Android are deleted automatically;
changed definitions are replaced, applying shrinking updates before growing ones
to respect the aggregate quota even when its final total is unchanged.
Identical hash/size means no rewrite or state change for that entry.
Transfers and control commands are bound to one connection; old operations never
migrate to a reconnect. Android never adopts the ESP copy as configuration.
Sync itself never enables a changed plugin. The log viewer polls scoped pages
while open, keeps at most 200 lines, deduplicates boot/cursor and reports gaps.

- `ping` → `pong` with `rid`, `clock_us`.
- `send`: `rid`, `bus`, `id`, `extended`, `dlc`, `data` → ack with `seq`.
  In simulated mode injects a vehicle RX; on hardware performs a confirmed TX.
- `keys`: `rid`, `value` integer 0..15 → ack with `value`. Bit n maps output n.
  Reset to zero on disconnect/start. Pins configurable on ESP; unconfigured fails.
- `keys_pulse`: `rid`, `value` integer 1..15, `duration_ms` integer 1..5000 → ack
  with accepted `value` and `duration_ms`. Requires `hello`; advertised by
  `key_pulse:true` in hello/status. Applies immediately and releases all KEYs to
  zero on the first source tick at/after its monotonic deadline, independently
  of ACK delivery. Rejects another pulse/manual hold already active. Invalid
  requests do not change an existing deadline. A successful manual `keys`
  override cancels the lease; `keys:0` releases/cancels it. Disconnect releases
  and cancels; no pulse is persisted or replayed. A GPIO failure retains the
  last confirmed mask and retries zero on ticks, exposed as
  `keys_release_pending:true` and `keys_error`; `keys_pulse_active` reports a
  currently scheduled lease. Clients must not fall back to held `keys` when
  pulse capability is absent. Android waits 3 seconds locally and sends one
  500ms pulse, bound to the session captured by the tap.
- `dbc_info`: `rid` → `dbc_info` with `rid`, `dbc`.
- `dbc_begin`: `rid`, `hash` (64 lowercase hex), `size` (uncompressed),
  `compressed` → ack `offset:0`. At most 2 MiB uncompressed, 1 MiB compressed.
- `dbc_chunk`: `rid`, `offset`, `data` (base64, <=768 decoded bytes) → ack `offset`
  (next byte). Strict sequential upload; one active transfer. New begin aborts old.
- `dbc_commit`: `rid` → ack `dbc` after gzip CRC/length/SHA validation and atomic
  activation. Existing DBC survives failure. Disconnect aborts unfinished upload.
- `dbc_get`: `rid`, `offset`, `length` (1..768) → `dbc_chunk` with `rid`, `offset`,
  base64 `data`, boolean `eof`, `dbc`. Recheck hash on every response; restart if
  changed. Client validates gzip/hash and atomically installs only when complete.

At every connection Android compares its selected DBC SHA with `hello.dbc.hash`.
An identical hash requires no transfer. An absent or different server hash causes
Android to publish its selected DBC automatically using GZIPOutputStream and
begin/chunk/commit. Android is authoritative at connection; the manual Android
publication button and automatic download-on-mismatch policy are retired.
`dbc_get` remains available for clients that explicitly need it. Android waits
for its persisted local selection to load, then uses one immutable snapshot for
both comparison and upload. Reconnect repeats the hash comparison, not old queued
commands; a lost commit reply therefore does not cause a redundant publication
if the server already holds that content. Binary gzip is stored unchanged; SHA
is over uncompressed bytes, not gzip headers.

## HTTP API (same engine)

ESP physical status adds `backend_ready` (driver started), `backend_writable`
and `backend_error`. `can_hardware` contains `listen_only`, `running`,
`rx_queue_capacity` (512), decimal-string `rx_dropped`, `rx_rejected`,
`rx_errors`, `tx_errors` and `buses` entries with logical bus, configured/enabled,
TX/RX GPIO, bitrate, state (`active`/`warning`/`passive`/`bus_off`/`stopped`),
`tx_pending`, RX/TX error counters and decimal-string bus error count.
`tx_confirmation_supported` reports whether the SDK exposes confirmed TX
success: false for the supported ESP32-C5 v0.1 snapshot. That silicon/profile
stays listen-only regardless of a requested transmit configuration.
Driver readiness does not establish transceiver wiring, valid bitrate or
presence of traffic. GPIO/bitrates/listen-only are firmware build parameters.

Physical mode defaults to listen-only: receive without transmitting or ACKing.
`send`/replay start/reset/resume fail explicitly while not writable. Stop/pause
remain available. Normal-mode TX ACK is emitted only after hardware confirmation,
not enqueue, with a bounded 20 ms wait and no hardware retransmission. An error
after a timeout means delivery is unknown; clients must not automatically retry.
A late successful TX is logged once when confirmed. Runtime replay TX failures
pause all current replay groups without crashing capture/control ticks.
Polled physical RX/late-TX frames preserve ISR source-clock timestamps even
after queueing; new synchronous TX frames never inherit a historical model time.
FD/RTR frames are excluded. Queue overflow is reported separately from RAM-ring
overwrites; the source never invents missing frames.

GET `/api/status`: ring/clock/boot, `backend`, `simulation`, `period_ms`, `keys`,
`dbc`, `storage_error`. GET `/api/frames?after=0&limit=100` → same metadata plus
`frames` (max 200). POST `/api/send` with CAN fields above. POST `/api/keys` with
`value`. POST `/api/backend` with `mode` (`simulated` or `hardware`). ESP boots
in hardware mode; Windows defaults to simulated and returns 409 for hardware.
ESP hardware initialization failure remains selected/visible, never silently
falls back. Selecting another source clears running/paused replays and stops
simulation. Reselect hardware to restart the driver, discarding pending TX.
POST `/api/simulation` with `enabled:true` requires explicit simulated backend
selection (409 otherwise); stopping simulation remains permitted in any mode.
POST `/api/simulation` accepts `enabled`, optional
`period_ms` (20..60000), `drift_percent` (0..100, default 5), optional
`definitions` (1..4096, also subject to the 1 MiB HTTP body limit). Each definition
is a raw frame `{bus,id,extended,dlc,data,variations}`; `variations` uses the replay
bit/bias/range representation below, but includes full DBC bounds. Every definition
is emitted once per cycle, without extra unknown IDs. Every numeric signal walks
randomly from its previous value by at most ±`drift_percent` % of its full raw
range, clamped to its bounds, excluding its previous value. A positive drift uses
at least one representable step. Named enums pick another allowed state every
cycle (replay hold settings do not apply). Constants and 0 % drift stay fixed.
Mux branches are separate definitions with fixed selector bits. No DBC is parsed
on MCU. Legacy `{id,extended,dlc}` definitions still simulate raw bytes.

Status adds `simulation_drift:true` (capability), `drift_percent`,
`simulation_definitions`, `simulation_signals` (field occurrences across variants)
and `simulation_sent` (decimal-string count, excluding manual sends and replay).
Transitioning from stopped to running resets this counter and emits immediately
on the next tick. Updating a running simulation preserves its counter; omit
definitions to preserve its values too. Stop with only `{"enabled":false}`;
its counter remains readable. Configuration is validated atomically and remains
volatile. A new source starts stopped with an explicit raw demonstration catalogue.
GET/POST `/api/presets`: JSON array of max 128 `{name,bus,id,extended,dlc,data}`.
In simulated mode their sends/replays/reset values are vehicle RX, not plugin TX.
The four fixed CDC input examples (Contact ON/OFF and Radio ON/OFF) are in
[`examples/cdcemu-vehicle-inputs.json`](examples/cdcemu-vehicle-inputs.json).
Play the ON states at 500 ms with no variations to keep the 2-second conditions
fresh; ON and OFF for the same identifier replace one another during playback.
Web-created DBC models additionally persist `signal` (selected signal name) and
`dbc_hash` (64-character content SHA-256). Raw/legacy models omit both fields.
The WebUI only generates variation bits for that saved signal and requires the
matching DBC hash. It never infers a target for legacy models.
POST replaces whole library only after validation and successful atomic save.
POST `/api/replay`: `index`, `period_ms` (20..60000) starts/updates a periodic
group keyed by bus + ID + extended flag (max 128 groups). Different identities
run independently. `{"stop":true}` stops all groups. Library play/pause state, periods and variations persist across source restarts.
Replay commands and library replacements save atomically together in version-1
`presets.json` (`replay_state`, optional for legacy files); persistence failure
returns HTTP 500 and leaves live replay configurations unchanged. Periodic ticks
do not write storage. Restored groups become due on the first tick, without catch-up.
Global stop persists an empty state; import still stops all groups explicitly.
Optional `signal_bits` is a nonempty array of unique physical bit positions within
the DLC. It merges only these seed bits into the group's first seed, preserving
other selected signals and their variation/hold state. Repeating the same mask
(regardless of order) replaces that signal without duplicating emission. Partial
overlaps, incompatible DLC or saved `dbc_hash` are rejected atomically.
The latest `period_ms` applies to the whole group; activation makes it due now.
Optional `context_bits` lists fixed multiplex selector bits (empty allowed),
requires `signal_bits` when nonempty, and must agree with the group's seed. No variation may
modify these bits, including variations already running in the group.
Without `signal_bits`, legacy/raw replay replaces the complete group only, not
other identities. A raw variable replay must be stopped before merging signals.
Status `periodic_groups` is the active group count; `periodic` means any active
group and `periodic_random` means any active variation across all groups.
Status `replays` lists configured models as `{index,paused}` (including paused
models); absence means not configured. Each mask belongs to the most recently
started preset index. Starting that index with a different mask requires stopping
the existing replay first. POST `/api/replay` with `{index,paused:true}` pauses
only that model; `{index,paused:false}` resumes it with its existing settings.
These commands require a boolean and a valid configured index (409 if absent),
but no DBC, period or variations. Pause is idempotent and preserves the variation
hold counter. A paused signal retains its last emitted bits in a shared frame;
when all models in a group are paused the group emits nothing. Resume makes the
group due immediately without catch-up. Active counts exclude fully paused groups.
Saving the library reindexes unchanged models by JSON value (property order is
irrelevant), reserving unchanged indices first and matching other moves one-to-one
so identical models do not transfer playback on an unchanged save. It removes
edited/deleted models from their groups only after the
atomic save succeeds. Global stop clears running and paused configurations.
  POST `/api/replay` with `{index,reset:true,data,signal_bits,context_bits}` resets
  a signal to the supplied zero-encoded bytes and pauses its matching replay.
  The matching DBC is used by the browser to encode physical zero. Only masked
  bits are changed; other fields use the group's current frame (or the latest
  matching bus frame if no group exists). A zero frame is emitted immediately,
  including for fully paused groups, before committing the new replay state.
  Without `signal_bits`, raw reset affects the entire frame and pauses that group.
  Incompatible masks, DLC, DBC or multiplex context are rejected without changes.
  No preset is saved and other groups remain untouched. Status `replay_reset:true`
  advertises this command; clients must not report success for legacy sources.
Optional `variations` is an array of up to 64 disjoint signal descriptors:
`{"bits":[0,1,2,3,4,5,6,7],"signed":false,"min":"90","max":"110"}`.
`bits` lists physical frame bit positions in least-significant-value-bit order.
Bounds are inclusive decimal uint64 strings; signed values are biased by
2^(width-1) to obtain unsigned monotonic coordinates. The browser computes them
from exact DBC ranges, resolution and the saved seed (default ±5% of the DBC
range) for the model's selected signal only. Discrete fields (1–4 bits or named
enums) instead include `"discrete":true,"hold_min":2,"hold_max":10` in the same
descriptor. Hold durations are emission counts, inclusive, 1..10000. The seed
is emitted for the first hold interval, then a different state is chosen and held
for the next interval. Optional `values` contains 1..512 strictly increasing
allowed states, as biased uint64 decimal strings; the seed must be in the list.
The WebUI uses 2..10 emissions for 1-bit states, N+1 emissions for N-bit states,
and only named valid values for enums. Multiplexers and inactive branches stay fixed.
The low-level API can accept several descriptors;
the WebUI sends at most one, preserving every other signal's saved bits.
The source checks bounds, overlap, DLC and seed inclusion before atomically
updating the group. With `signal_bits`, all variation bits must belong to that
signal. The WebUI supplies its mask even at 0% when the matching DBC is loaded.
It samples each signal independently on every group tick and sends exactly one
combined frame. Omitted/empty variations keep that signal fixed (or the entire
group in legacy raw mode).
GET `/api/dbc` returns `application/gzip` binary, `X-DBC-Hash`, `X-DBC-Size`.
POST `/api/dbc` raw gzip with those two headers validates and stores unchanged.
Errors use HTTP 400 validation, 409 unavailable/state, 500 storage.

Web DBC codec runs in browser; raw CAN core/transport never depend on a DBC.
HTTP defaults :8888 on Windows, :80 on ESP AP. Only one Android TCP client.

## ESP firmware identity (additive)

ESP hello/status add `firmware_update:true` and a `firmware` object. Windows
omits both: TCP simulation is not an ESP firmware-update transport. Identity is
injected by the ESP adapter, not synthesized by the portable core:

- `chip_family`: `esp32c5`; `revision`: major*100+minor (1, 100, 102 are the known
  automatic-update allowlist, not a range).
- `flash_bytes`: detected physical flash capacity; `app_offset` and
  `app_partition_size`: the actual running application partition.
- `version`: ESP app descriptor project version; `app_elf_sha256`: 64 lowercase
  hex characters from its complete descriptor ELF digest.
- `partition_table_sha256`: SHA-256 of the entire 0x1000-byte sector at 0x8000,
  including its 0xff padding, matching the packaged build-table digest.
- `secure_boot`, `flash_encryption`: actual device security booleans.
- `device_id`: stable six-byte base MAC rendered as lowercase colon-separated hex.

This is read-only metadata; there is no remote write, OTA, erase, repartition or
firmware upload command on this JSON protocol. Android's separately implemented
USB ROM update path must validate a signed-APK manifest and device/layout/security
identity before any app-only write. The existing NVS and 14 MiB LittleFS remain
outside the application update range.
