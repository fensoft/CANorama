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

## Commands

- `ping` → `pong` with `rid`, `clock_us`.
- `send`: `rid`, `bus`, `id`, `extended`, `dlc`, `data` → ack with `seq`.
- `keys`: `rid`, `value` integer 0..15 → ack with `value`. Bit n maps output n.
  Reset to zero on disconnect/start. Pins configurable on ESP; unconfigured fails.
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

Android compresses selected DBC with GZIPOutputStream before publishing. If
server has no DBC Android publishes its active DBC. Otherwise mismatched clients
download server DBC. Explicit publication from Android replaces server DBC.
Binary gzip is stored unchanged; SHA is over uncompressed bytes, not gzip headers.

## HTTP API (same engine)

GET `/api/status`: ring/clock/boot, `backend`, `simulation`, `period_ms`, `keys`,
`dbc`, `storage_error`. GET `/api/frames?after=0&limit=100` → same metadata plus
`frames` (max 200). POST `/api/send` with CAN fields above. POST `/api/keys` with
`value`. POST `/api/backend` with `mode` (`simulated` or `hardware`; hardware
returns 409 while disabled). POST `/api/simulation` with `enabled`, optional
`period_ms` (20..60000), optional `definitions` array of `{id,extended,dlc}`
(max 256) supplies DBC-derived known message layouts without parsing DBC on MCU.
GET/POST `/api/presets`: JSON array of max 128 `{name,bus,id,extended,dlc,data}`.
Web-created DBC models additionally persist `signal` (selected signal name) and
`dbc_hash` (64-character content SHA-256). Raw/legacy models omit both fields.
The WebUI only generates variation bits for that saved signal and requires the
matching DBC hash. It never infers a target for legacy models.
POST replaces whole library only after validation and successful atomic save.
POST `/api/replay`: `index`, `period_ms` (20..60000) starts one periodic preset;
`{"stop":true}` stops. Never auto-restart periodic sends after process restart.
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
replacing the active replay. It samples each signal independently on every tick,
preserving all other bits from the saved seed. Omitted/empty variations keep
legacy fixed replay. Status `periodic_random` indicates active randomized replay.
GET `/api/dbc` returns `application/gzip` binary, `X-DBC-Hash`, `X-DBC-Size`.
POST `/api/dbc` raw gzip with those two headers validates and stores unchanged.
Errors use HTTP 400 validation, 409 unavailable/state, 500 storage.

Web DBC codec runs in browser; raw CAN core/transport never depend on a DBC.
HTTP defaults :8888 on Windows, :80 on ESP AP. Only one Android TCP client.
