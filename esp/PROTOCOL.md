# CAN bridge protocol v1

TCP Windows default :29500; ESP USB Serial/JTAG. UTF-8 JSON objects terminated
by LF; maximum 2048 bytes excluding LF. CRLF accepted. No console logs on USB.
All requests use `type`; commands use a string `rid` echoed by `ack` or `error`
(`code`, `message`). Integers up to 64 bits use decimal strings. Times are µs.
Bus is exactly `Confort` or `Chargeur CD`. Classic CAN only, DLC 0–8. Data is
uppercase contiguous hexadecimal with exactly 2*DLC characters. IDs are numbers,
0–2047 standard, 0–536870911 extended; `extended` is mandatory boolean.

## Connection and replay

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

The transport settings offer **Exporter les archives autonomes gzip (ZIP)**.
The ZIP preserves each original gzip, including boots/sequences/timestamps;
archives are not fed to live actions or the RAM cursor. They remain independent
of the regular CAN-session CSV export. Previous-boot wall dates are unknown:
do not infer them from the download date or replay actions from the archives.
Windows implements retrieval commands for compatibility/testing but never
enables autonomous recording by default.

## Commands

- `ping` → `pong` with `rid`, `clock_us`.
- `send`: `rid`, `bus`, `id`, `extended`, `dlc`, `data` → ack with `seq`.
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
