# Instructions for future sessions — CAN bridge

## Latest single-bus decision (2026-12-14)

- Owner confirms one physical CAN bus. Production CDCEmu inputs and outputs use
  bus 0; GPIO4/TX, GPIO5/RX, 125000 bit/s unchanged. Controller 1 remains disabled.
  Do not rewrite wire bus labels, historical frames or generic dual-bus fixtures.
- Explicit profiles now permit normal CAN only with reliable TX confirmation.
  Legacy v0.1 uses the project-owned pinned driver override in `compat/c5-v01`:
  only final buffer-0 TOK=4 is success. Modern SDK uses its native result.
  No generic TX_DONE success, retries, loopback, UI writability bypass or SDK edits.
  This supersedes older passive-only shipping restrictions below, not the generic
  unsupported-driver listen-only fallback. Verify ISR code is actually in IRAM.
- Install the profile stopped; never start physical plugin emissions as a test.
  Preserve the permanent loader, table, NVS, PHY and LittleFS on app-only updates.
- Deployed rev0.1 local 1.1.0 ELF is now
  `2115893933fe1d50fd6e70d2d5319b7e00c35e00539135a41b3be91571da05f7`.
  Bundle `dist/firmware-local-1.1.0-single-can-tx`; app-only verification and 30s
  health passed. Latest APK `android/app/build/single-can-run` installed on K706.
  CDCEmu installed/stopped, physical Run enabled; actual emissions untested.

## Latest plugin removal decision (2026-12-13)

- Android Stop now means `plugin_delete`: remove LittleFS definition and unload
  runtime, retaining Android's shipped catalogue. Durable per-ID removal intent
  prevents reconnect from reinstalling it. The explicit Installer button restores
  it without running, including on readonly CAN; UI Run is a separate action.
- `plugin_delete` unloads runtime before persistence, attempts both index/file
  cleanup, returns an error on partial failure, and retries orphan/dirty-index
  cleanup even if the runtime ID disappeared. Never ACK a failed unlink.
- Optional `plugin_info.can_write` is strictly boolean and advisory for UI;
  gateway `plugin_run` still enforces writability. Do not bypass listen-only,
  change backend to simulation, or enable TX to make CDCEmu appear to run.
- Physical read-only CDCEmu log showed `CAN non inscriptible : execution refusee`.
  English Run was incorrectly translated as Throw. Reference detail localization
  must format generated/cached labels at display time, not rewrite notes or DBCs.

These instructions apply to the ESP/Windows project in this directory. The core
is shared by both platforms; the Android client is in the neighboring directory.
Keep this file current when the architecture or commands change.

## Before editing

1. Read [README.md](README.md) for operation and setup.
2. Read [PROTOCOL.md](PROTOCOL.md) before any API or transport change.
3. Check the code and actual hardware/process state: do not treat an old build
   or a COM port number as current evidence.
4. The user decisions summarized here supersede historical proposals in design
   documents, especially old partition layouts.

Target searches at relevant sources. Build directories, `managed_components/`
and neighboring SDKs are large; avoid recursively scanning them for a simple
application-code search. Do not edit generated files to fix a source problem.

## Architecture to preserve

- Requested RX/TX direction: head unit's perspective. On the simulated backend,
  the generator and library (single send, playback, reset) inject real RX into
  the core and therefore plugin conditions; plugins emit TX. On hardware,
  manual/library/plugin transmissions remain confirmed TX.
  Do not simply reverse labels or allow a client field to force physical RX.
  `Bridge::send(frame,true)` denotes the simulated vehicle, while the plugin
  callback uses the default TX path. Raw CDC examples are in
  [examples/cdcemu-vehicle-inputs.json](examples/cdcemu-vehicle-inputs.json).
  The two presets were added at indices 12/13 of the existing Windows library
  and left playing at a fixed 500 ms; old presets/pauses were preserved.
  Actual monitor verified: 0x036/0x131 RX and six CDC TX responses. No ESP flash
  for this simulation fix; ESP core compilation validated.
  The Radio active `0x131` preset uses **DLC6, `800001000100`**, matching the active
  `AUDIO_SOURCE_COMMAND: 6` DBC; do not copy DLC8 from the historical CDCEmu subset.
  Web regression: decode the example preset with the independent reference DBC,
  without relaxing decoder validation. Actual library corrected in place and
  500 ms playback preserved; new 6-byte RX and decoding of all 11 signals
  verified, old historical frames not rewritten.
  Latest clarification: Contact active and Radio ON are **only independent
  simulator-library presets**, without a CDCEmu prefix or automatic startup
  with the plugin. They must stay stopped until the user starts playback.
  The ESP profile declares these IDs as RX condition inputs, never TX outputs.
  The old “two active 500 ms playbacks” demonstration is no longer the desired state.
  The library now contains four independent fixed presets: Contact ON/OFF
  (0x036, DLC8) and Radio ON/OFF (0x131, DLC6), indices 12 to 15 when added.
  None starts automatically. The two states differ only in the ignition or radio
  activation bit; the plugin and its JSON remain unchanged.

- Latest user decision: **Android remains the source of truth**.
  Packaged catalogue `android/app/assets/plugins/index.json`, multiple plugins
  supported, CDCEmu first. UI restricted to Run/Stop and View log: do not
  reintroduce manual add/edit/import/delete/sync. Old editable preferences are
  preserved but ignored; Android reconciles the ESP copy, deletes unlisted IDs
  and applies shrinking updates before growing ones.
  `plugin_log` provides a separate RAM journal per plugin (64 entries/pages of 4,
  boot+seq cursor, 2048-byte line checks), with no flash writes. Android viewer
  limited to 200 lines; stop polling when it closes and do not rewrite unchanged
  labels on each request. Block double taps while a command is pending.
  Simplification deployed on emulator-5554 and Windows/ESP engines: run/stop/log
  UI verified live, CDCEmu definition unchanged, journal read on ESP after reset.
  To replace a Windows server, use `$ErrorActionPreference='Stop'`, verify its
  path/PID, wait for `WaitForExit` after stopping, then copy/start; do not continue
  after a refused stop, or two old instances may run on the same reusable ports.

- ESP plugins: [core/plugin.cpp](core/plugin.cpp), generic JSON with numeric buses
  0/1 (do not change existing protocol labels). Bounded validation before recursive
  parsing, 768-byte transfers and hash, atomic LittleFS persistence with collection
  `esp-plugins.json` + `esp-plugin-<id>.json` (legacy `default` retains
  `esp-plugin.json`), RX-only cache, fresh conditions and resumption after a full
  period without catch-up. A TX error or backend change stops all plugins and
  persists their stopped state; no listen-only bypass. Do not automatically
  rearm a fault. Read the plugin section of the [protocol](PROTOCOL.md).
  Tests in [tests/plugin_tests.hpp](tests/plugin_tests.hpp), included in native
  tests, and TCP test in [tests/integration.py](tests/integration.py).
  The TCP test is self-contained within ESP: stable scenario in
  [tests/fixtures/cdc-plugin.json](tests/fixtures/cdc-plugin.json), no Android
  asset reads. This is not a production configuration; Android remains the
  authority for the real catalogue. The 15-test suite was verified in a disposable
  directory containing only required ESP inputs and the compiled Windows binary.

| Part | Reference sources |
|---|---|
| Raw frames, buffer, CAN sources, commands, HTTP API | [core/bridge.hpp](core/bridge.hpp), [core/bridge.cpp](core/bridge.cpp) |
| Shared JSON | [core/json.hpp](core/json.hpp) |
| Persistence, gzip archives and atomic activation | [core/storage.cpp](core/storage.cpp), [core/sha256.cpp](core/sha256.cpp) |
| ESP adapter: USB, Wi-Fi, HTTP, LittleFS, GPIO and memory | [main/main.cpp](main/main.cpp) |
| Windows server: Winsock and nonblocking loop | [native/main.cpp](native/main.cpp) |
| Web interface and browser DBC codec | [web/app.js](web/app.js), [web/dbc.js](web/dbc.js), [web/index.html](web/index.html), [web/style.css](web/style.css) |
| Android transport, resumption and DBC compression | [CanBridge.java](../android/app/src/com/fensoft/c4/CanBridge.java), [CanWire.java](../android/app/src/com/fensoft/c4/CanWire.java) |

- Two implementations of the same abstraction: simulated CAN and physical TWAI
  CAN (activation explicitly requested on 2026-12-10). ESP starts in **physical**
  mode, Windows in simulated; no automatic fallback on hardware failure.
  `main/physical_can.cpp` uses `esp_driver_twai` from the v0.1 snapshot; do not
  revert to the legacy TWAI driver, incompatible with the C5's CAN FD controllers.
  First channel Confort TX4/RX5 at 125000 bit/s by default; Chargeur CD channel
  disabled (-1/-1) until its wiring is specified. GPIOs/bitrates are configurable
  in Kconfig. Listen-only by default (no TX/ACK); disable CAN_LISTEN_ONLY at build
  time only with v1.x hardware/SDK supporting TX confirmation. v0.1 stays
  listen-only (ambiguous old TX API).
  Validate all CAN/KEY/memory/USB/UART/boot collisions before configuration.
  RX/TX queues and callbacks in internal RAM, ISR in IRAM via TWAI_ISR_CACHE_SAFE,
  allocated before the ring's SPIRAM measurement. TX uses stable buffers, bounded
  20 ms confirmation, fail_retry_cnt=0; a timeout is not success and must not
  trigger automatic retransmission. Replay failures pause it; backend changes
  remove old replays. A restored legacy replay must never migrate to physical
  mode at startup.
  Bus-off: explicit diagnostic, reselect physical mode to reset and destroy
  transactions; disable/enable alone would retain TX pointers in the IDF driver
  and could retransmit them. No implicit flashing/electrical testing.
  Status and losses via can_hardware/backend_error in /api/status.
- Two bus labels: `Confort` and `Chargeur CD`. Classic CAN, DLC 0–8,
  standard/extended identifiers; the extended flag remains distinct even for
  a numeric identifier below `0x800`. CAN FD is outside this scope.
- The bridge carries **raw** CAN, with no DBC required to read/write.
  DBC interpretation belongs to the browser and, independently, Android.
  ESP validates an archive but retains no uncompressed copy in storage.
- Keep shared rules in the C++ core and system access in adapters.
  Core mutations are serialized; a slow client must not indefinitely block
  capture or the Android interface.

## Transport, buffer and date contracts

- Windows: Android TCP server `29500`, web HTTP `8888`. ESP: Android over native
  USB Serial/JTAG, HTTP over Wi-Fi. One Android session at a time.
- Protocol v1: LF-delimited UTF-8 JSON, maximum 2048 bytes per line,
  768-byte DBC chunks. 64-bit counters/timestamps are decimal strings.
  See the full contract in [PROTOCOL.md](PROTOCOL.md).
- No application logs in the USB stream. Logs go to UART. Android tolerates
  ROM banners before handshake and retries hello without constantly reopening
  the port: opening it can restart the board.
- Keep recording frames without a client. On ESP, **after** initializing services,
  drivers, queues and permanent stacks, allocate **50% of still-free SPIRAM**,
  rounded to a whole number of `Frame`. Use `sizeof(Frame)`, not a hardcoded size.
  The current fallback is 256 frames in internal RAM, with an explicit diagnostic.
  The Windows version has configurable capacity.
- Volatile ring buffer: overwrite oldest frames when full, count/report losses
  and resume with `boot` + sequence. Merely sending to a socket does not
  acknowledge consumption. The buffer remains available until overwritten,
  including after acknowledgment, to support reconnection.
- ESP autonomous capture: `core/capture.cpp` compresses CAN JSONL to gzip on
  LittleFS per minute (maximum 1 MiB raw per segment). Block writes, 10 MiB quota,
  no eviction of completed captures. `usb_serial_jtag_is_connected` (SOF from a
  real host, not `hello`/`received`) immediately disables this journal and seals
  the partial segment; return to prior RAM/transport mode even without a reader.
  Power alone does not count as a host. A power cut may lose the current `.part`,
  cleaned at startup without touching `.gz` files.
  Failures exposed through `capture_error`, without breaking the ring or formatting
  LittleFS. `capture_next/get/delete` retrieve gzip files in chunks <=768 bytes,
  separately from the live stream. Android saves/validates them before remote
  deletion and offers ZIP export in the transport panel. No replay of actions
  from these files, no invented wall-clock dates for earlier boots. Tests:
  `android/app/tests/run-can-capture-tests.ps1` and the usual native tests.
- **Physical-only** archiving: `Bridge::captureEligible` requires the hardware
  source selected/started, the autonomous option and no USB host. Simulator frames
  (generator, send or simulated replays) stay in RAM, without `.part` or `.gz`.
  Seal the physical segment before any source change, to avoid mixing simulated
  frames into it. Do not delete existing physical archives on this occasion.
  `capture_autonomous` reflects this guard.
- Dates estimated on Android from an anchor sampled before transfer:
  `date_trame_ms = date_ancre_ms - (horloge_source_us - timestamp_trame_us) / 1000`.
  Subtract age, not time since boot directly. The source clock retains elapsed
  time even when the bus has been silent since its latest frame.
- Historical frames may be decoded/logged, but must not replay button actions,
  KEYs, learning or overlays.
- Never automatically retransmit an unacknowledged `send`/`keys` command.
  Android binds every operation and DBC transaction to a connection generation;
  an old command must not migrate to the next one.
  Do not hold the state lock during a blocking write: closing must be able to
  interrupt transport. The current write timeout is 5 s.
- Android's KEY test is floating: local 3 s delay, then a single 500 ms
  `keys_pulse`. Preserve capability `key_pulse:true`, the source-side monotonic
  deadline, cancellation by zero/disconnection and rejection of overlap/prior hold.
  No fallback to held KEYs on old firmware. Do not persist/replay a pulse;
  if GPIO release fails, retain confirmed state and retry zero on ticks.
- Do not reintroduce local Android CAN generation that would hide a link failure.
  The Windows/ESP CAN simulator runs independently of the logger.
- Web simulation: Start/Stop and dedicated `simulation_sent` counter (64-bit
  string), reset on Start. `simulation_drift:true` advertises the new engine.
  `drift_percent` is a maximum step of ±X% of the DBC range from the previous
  value, not a probability or variation around a fixed seed.
  At X > 0, at least one representable step and a new value each cycle;
  at 0%, fixed values. Enumerations switch to another valid state.
  The web codec compiles exact bounds, signedness, bits and multiplexed variants
  into `definitions`; the core does not parse DBCs and emits each definition
  once per cycle. Do not restore four randomly selected IDs, extra unknown IDs
  or silent truncation to 256. Stop depends on neither DBC nor valid settings
  fields. An old source is explicitly reported.

## DBC and persistent data

- **Android produces the gzip.** Windows/ESP store that archive unchanged.
  SHA-256 compares the **uncompressed** UTF-8 DBC bytes, not the gzip header.
  At each connection, an empty server or one with a different hash automatically
  receives the DBC selected on Android; matching hash = no transfer. Android is
  authoritative at connection: old automatic mismatch downloads and Android's
  manual publication button are removed. `dbc_get` remains available in the
  protocol. Load the remembered local selection before comparing/sending and
  freeze a snapshot for the entire transaction.
- Check sizes, gzip/CRC and hash before activation. Current limits:
  1 MiB compressed / 2 MiB uncompressed. Interruption or error: retain the previous
  DBC. CAN and control commands must remain usable.
- Archives are also addressed by their **compressed** content, then the versioned
  manifest is replaced atomically. Important: two gzip files of different sizes
  can have the same DBC hash. Never overwrite the old archive before the new
  manifest has been saved successfully.
- Library: named raw snapshots, bus/ID/type/DLC/bytes, replayable without a DBC.
  A save failure must not replace active state or report success. Files on PC,
  LittleFS on ESP. Do not write the journal to flash on every frame. At the user's
  request, playback and pauses are now restored at restart with their settings.
  `presets.json` version 1 includes optional `replay_state`: library and playback
  saved atomically on every command, never on every tick. A legacy file without
  this field starts without replay; an invalid playback state must start no group.
- Periodic replay: group by bus/ID/CAN type and emit only one frame per period.
  `signal_bits` merges the signal even at 0%, `context_bits` locks the multiplexer.
  Preserve other states/variations; the last selected interval applies to the
  whole group. Without a mask, replace only that group.
  Any incompatibility must leave active transmissions unchanged.
  Each preset has Play/Pause: `replays` exposes index/pause in status. Pause
  preserves its last value and discrete counter; the group stops emitting if
  all are paused. Other IDs continue. Reindex unchanged presets after saving;
  remove only modified presets.
- Browser codec: Intel/Motorola, signedness, factor/offset, enumerations,
  simple multiplexing; preserve unmodified bits of the same bus/ID/type.
  Keep 64-bit integers exact with BigInt and reject impossible values instead
  of silently rounding. Search must cover every `ID · Message > Signal` pair
  in the composition list.

## Board, partitions and KEY outputs

Deployment status on 2026-12-11: Android application installed on the K706
(`10.68.69.204:9876` at last check, repeat mDNS discovery), historical debug
signature preserved and Plugin/esp/CDCEmu screen checked. ESP COM6, MAC
`60:55:f9:ff:fe:fc:74:58`: **new firmware deployed and startup verified**,
`esp_plugins:true`, hello/ping successful. CDCEmu synchronized on LittleFS:
1251 bytes, 6 emissions, SHA-256
`3cf7f7352e7bd2ad2c1e11dc4f678d73ec6fce3368db58aa3d7c0cf10b28fbbb`;
identical readback and persistence after USB restart confirmed. Profile stopped,
hardware backend still listen-only. Previous backups in
`build-idf-v01/deploy-backup/`; only the application at `0x10000` was flashed,
without erasing LittleFS, NVS or bootloader.

Collection fix deployed afterward: `esp_plugins_version:2`, maximum 16 plugins,
stable identifiers, atomic index and separate files. Actual migration of CDCEmu
to the `default` entry without changing its hash; adding then deleting a second
temporary plugin and restarting were validated, only CDCEmu remains installed.
Android displays Ajouter un plugin and a list with CDCEmu as its first entry,
not a dedicated screen. Old preferences migrated; deleting all entries does not
reinstall CDCEmu. Tests: 986 native checks, 15 TCP, 22+8 JVM,
7 isolated Android checks on the K706; installed collection screen verified.

### Lessons learned: restarting after flashing C5 v0.1

A stub flash followed by reset was followed by `TG0_WDT_HPSYS` loops, PC
`0x400360fe`, also present after restoring the old binary; a full power cycle
restored the old startup (precise cause not established).
The new deployment succeeded with esptool 4.8.1 `--no-stub --after soft_reset
write_flash --no-compress ... 0x10000 RT3_CAN_bridge.bin`, then opening pySerial
with DTR/RTS initially false and `esptool.reset.HardReset(port, True)()`:
soft_reset alone was not enough to start the application. Do not repeat
flashes/erasures when facing these symptoms: check hello after reset and preserve
data; this procedure also enabled the second verification restart.

Board queried on 2026-12-03: **ESP32-C5NR4 v0.1, PSRAM 4 MB, flash 16 MB**,
USB Serial/JTAG `303A:1001`, then on **COM6**. Re-enumerate before use.
Confirmed again on COM6 on 2026-12-10. **ESP-IDF 5.5.2 does not support this
revision**: esptool rejects min-v1.0 images without any write. The old
`esp/.vscode/settings.json` profile targeted 5.4.0 and compiler 20241119 in the
user profile, but those directories had disappeared. Isolated compatible SDK:
`tools/esp-idf-c5-v01`, exact commit `d930a386dae78cfab75f313af3df67921e748fc4`,
last v0.1 snapshot indicated by Espressif (issue14021), with the new TWAI.
Tools/Python: `tools/espressif-c5-v01`, esptool4.8.1, local constraints
`esp/requirements-idf-v01.txt`. Restore with `esp/setup-sdk-v01.ps1`.
Never force v1.x firmware onto this board or simply change its header;
do not modify the SDK to remove revision checks.
The default build uses `build-idf-v01/` and `CONFIG_ESP32C5_REV_MIN_1=y`.
On this snapshot, TX callback = attempt completion, not confirmed success.
Keep v0.1 listen-only; adapt the old receive_from_isr RX signature.
Flashed on 2026-12-10 on COM6 after backing up the old firmware
(`build-native-physical/com6-firmware-before.bin`, addresses 0..0x110000).
The old table had only NVS/PHY/factory (1 MiB application), no LittleFS.
v0.1 bootloader/table/application written and hashes verified; blank LittleFS
area at 0x200000 initialized once with storage.bin (14 MiB), hash verified.
Do not run storage-flash again for subsequent updates.
Actual USB check successful: hello/ready/ping, capture_next returns capture_info
eof=true, PSRAM capacity 60120 frames. This validates startup/protocol/storage,
not electrical reception on the vehicle CAN (no frames observed).
Configuration in [sdkconfig.defaults](sdkconfig.defaults),
[partitions.csv](partitions.csv) and [Kconfig.projbuild](main/Kconfig.projbuild).

| Partition | Offset | Size |
|---|---:|---:|
| NVS | `0x9000` | `0x6000` |
| PHY | `0xF000` | `0x1000` |
| Factory application | `0x10000` | `0x1F0000` |
| LittleFS `storage` | `0x200000` | **`0xE00000` — exactly 14 MiB** |

Bootloader at `0x2000`, table at `0x8000`, flash ends at `0x1000000`, no OTA.
Check application size at build time; do not restore the old
“4 MiB application / 12 MiB LittleFS” proposals.

- No automatic LittleFS formatting. `storage-flash` explicitly initializes/overwrites
  data; it is not included in normal flashing. Do not run it on every update.
  See the [README](README.md) procedure.
- `keys` receives an integer **0–15**, one bit per output. Four configurable GPIOs,
  disabled by default (`-1`), zero at startup/disconnection. No implicit pulse
  duration; Windows remembers the simulated mask.
- Check collisions **before** any GPIO call. Reserve memory MSPI15–22,
  USB13/14, boot27/28, console UART11/12 and future CAN4/5. Do not rely solely
  on the SoC's “valid GPIO” mask: flash/PSRAM pins are also included in it.
- Current Wi-Fi: configurable access point, no station mode implemented.
  Demonstration settings are described in the [README](README.md).

## Building, testing and delivering

From the `RT3_to_android` root, in PowerShell:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File esp/build-windows.ps1 -Test
powershell -NoProfile -ExecutionPolicy Bypass -File esp/build-windows.ps1
py -3.10 esp/tests/integration.py
powershell -NoProfile -ExecutionPolicy Bypass -File esp/build-esp.ps1
```

- [build-windows.ps1](build-windows.ps1) uses portable Zig from `../tools/zig/`
  or g++. Outputs in `build-native/`. Stop only the relevant instance if Windows
  locks its executable during rebuilding.
  To retain the running instance, use `-BuildDirectory` with a separate output
  directory; network/browser tests accept `CAN_BRIDGE_EXE`.
  `-Test` runs tests in a fresh temporary directory outside Dropbox to avoid
  restoring replay state from an old test or encountering synchronization locks.
- [build-esp.ps1](build-esp.ps1) selects the isolated v0.1 snapshot by default,
  restored with [setup-sdk-v01.ps1](setup-sdk-v01.ps1). `-SdkPath` explicitly
  targets different hardware. It handles `subst R:` for long GCC paths
  (`-ShortDrive S:` if occupied) and expansion of `%PATH%` exported by IDF.
  Keep Python/SDK/tools on consistent paths within a build.
  Outputs in `build-idf-v01/`; old Zigbee `sdkconfig` files are not the new
  active configuration. Do not modify the SDK to work around this issue.
  In restricted environments, place `CCACHE_DIR` under `build-idf-v01/`: the
  default external cache can block compilation due to lack of write access.
- If Ninja fails to delete an `.obj.d` with `GetLastError() = 32` in the
  synchronized directory, retain dependency files with `-KeepDependencyFiles`
  (Ninja `-d keepdepfile`), in the same exported IDF environment and with the
  `subst` mapping active. This is a Windows lock on a generated file, not an
  error to work around by modifying the SDK or sources.
- Snapshot d930a386 omits esp_memory_utils.h in the TWAI driver when cache-safe
  is enabled: application CMake supplies `-include` to that component only for
  v0.x, without modifying the SDK. Pip must use a local cache or `--no-cache-dir`,
  including its LittleFS build subprocesses: a forbidden user cache can
  silently loop in NamedTemporaryFile.
- Web: `node esp/tests/web_codec.test.cjs` and `node esp/tests/web_app.test.cjs`.
  The compact layout collapses controls and import/export tools: open them
  through the navigation link or summary before a test action.
  Decoding opens automatically when a frame is selected. Preserve accessible
  action names, including mobile icon buttons.
  All panels and presets are now collapsible. Compact actions and the latest
  value stay visible with presets collapsed by default.
  Polling updates values without rebuilding or closing cards.
  The ↺ button really resets the CAN signal to zero, emits it and pauses only
  that replay, rather than merely clearing its display. Check `replay_reset`
  in status and test shared frames: other signals must remain intact.
  Actions stay at the top right outside collapsed content. A status without
  `replays` indicates an incompatible old source: do not invent local Play/Pause state.
  Check the version of the running Windows process: web files can be current
  while its executable is old. To replace it, record its parameters and retain
  the same ports, data directory and web root.
  Theme: initialization before the stylesheet in index.html; local preference
  `atelier-can-theme` (light/dark), otherwise follows the system. The button
  remains usable if localStorage is blocked. Cover surfaces through color
  variables, without changing CAN logic for a visual change.
  Localization: explicit EN/FR/DE/ES/IT catalogs in [i18n.js](web/i18n.js),
  loaded before the DBC codec. Browser language (including regional variants)
  is automatic; `atelier-can-language` stores an explicit selection. English
  fallback and blocked storage must work. Language changes are presentation-only:
  preserve unsaved input, selections and expanded cards; never call control APIs.
  Do not translate DBC names/units/enum labels, user preset names or wire bus
  identifiers. Known backend errors are mapped for display, never changed on wire.
  Add every new key in all five catalogs, with identical placeholders. Keep
  the bundle in ESP embedding/routes, native allowlist and Windows packaging.
  Checks: [web_i18n.test.cjs](tests/web_i18n.test.cjs),
  [test_windows_package.py](tests/test_windows_package.py) and the locale cases in
  the browser suite (including dirty fields and no control commands).
  Additional browser tests: [web_browser.test.cjs](tests/web_browser.test.cjs)
  and [web_native.test.cjs](tests/web_native.test.cjs), with Playwright/Edge per
  the [README](README.md). Without Node, `Code.exe` can serve as runtime with
  `ELECTRON_RUN_AS_NODE=1`; in PowerShell, use a `| Out-Host` pipeline to actually
  wait for the GUI process to finish and check its exit code.
- [package-windows.py](package-windows.py) produces the standalone archive in `dist/`.
  Include web files and licenses, not just the executable.
- Run checks related to the changes and read their results.
  Old test evidence does not replace validation of current code.
  Distinguish compilation, simulation and hardware validation. COM6 flashing,
  PC USB handshake and LittleFS access were verified (see status above),
  not the physical Android link or electrical reception on the vehicle CAN.

## Android integration and lessons learned

See also the [Android guide](../android/app/README.md).

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-can-bridge-tests.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-dbc-signals-tests.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly
```

- **Always use `-BuildOnly` just to compile Android.** Without this parameter,
  the existing script installs on the real head unit. For a requested emulator
  deployment, explicitly target `adb -s emulator-5554` and check that it is
  still the correct device. Do not erase the AVD or user data.
- The emulator uses AVD `C4_Autoradio` in `../tools/android-avd/` and reaches
  Windows through `10.0.2.2:29500`. Windows web port 8888 is separate from
  Android web port 8888. Detailed startup commands remain in the guides.
- Android settings use [SettingsPanel.java](../android/app/src/com/fensoft/c4/SettingsPanel.java)
  and [SettingsUi.java](../android/app/src/com/fensoft/c4/SettingsUi.java). Preserve
  the panel and its ScrollView, per-category offsets and the active category.
  Do not reintroduce `setContentView` for a local action or DBC callback.
  The bottom shortcut bar updates separately if its list changes.
- Test [run-settings-ui-tests.ps1](../android/app/tests/run-settings-ui-tests.ps1)
  exercises this behavior on the emulator connected to Windows CAN, with a KEY0
  command, category changes, shortcuts and activity recreation.
  It installs a test APK in the emulator and may restart the application.

## Explicit C5 build profiles (2026-12-11)

Use `build-esp.ps1 -Profile c5-v0.1` (default, `build-idf-v01`) or
`-Profile c5-v1.x` (`build-idf-v1`). Shared defaults contain no silicon revision
selection; profile defaults do. SDKs remain isolated and must not be modified.
`setup-sdk.ps1 -Profile ... -Python <Python3.10exe>` restores either pinned SDK
on a clean Windows runner. Shipping artifacts stay listen-only/CD-disabled.
`package-firmware.py` validates both app images and emits an app-only bundle;
unknown C5 revisions, other board pinouts/flash sizes and hardware deployment
are not implicitly authorized. See README for matrix/combination commands.
ESP-only hello/status firmware identity is documented in PROTOCOL; portable
Windows must not claim ESP update support. No protocol write/OTA command exists.

## Firmware release/dev source contract (2026-12-13)

- Both silicon profiles must finish before the Android release APK is built.
  The workflow passes `build-esp.ps1 -Version <Android manifest version>` so the
  app descriptor is not derived from a potentially different Git description.
- Release Android builds require the complete verified bundle at exactly the
  Android version and embed both app-only images. Development builds reject
  `-FirmwareBundleDirectory`, embed no firmware, and fetch a verified bundle from
  the exact GitHub version tag by default (not latest).
- Publish `firmware-index.json`, `c5-v0.1.bin`, and `c5-v1.x.bin` in the same
  immutable release as the APK. No published-release overwrites or partial-profile
  fallback. Download/cache preparation must finish before interrupting CAN or
  entering the ROM loader; existing hardware/identity/layout/security checks stay.

## Firmware alignment policy (latest user decision, 2026-12-13)

- Android has no automatic-update checkbox. Choose from compatible published
  GitHub firmware versions, defaulting to the Android version. Different stable
  versions are automatically aligned, including a selected older stable version.
- Never overwrite development firmware on the microcontroller: recognize
  git-describe, -dirty/-dev and commit-hash identities. Unknown versions fail closed.
  The ROM flasher repeats this protection before erase, not only the UI/policy.
- Equal stable version numbers do not trigger automatic hash-based reflashing.
  Preserve chip, revision, security, partition, pinned identity and cancellation
  checks. Retry must not bypass development protection. ROM zero-write and stable
  alignment tests run in hosted validation before signing.

## Android-routed local maintenance (2026-12-13)

- Use the operator tool documented in `../android/app/maintenance/README.md` only
  for an explicitly authorized physical deployment. It retains the foreground
  service and pauses/joins only its CAN USB reader; stopping the whole service in
  instrumentation caused Android's foreground-start watchdog, without a flash.
- Native C5 ROM status has four bytes but only the first determines success, as
  in the pinned esptool loader. Real successful replies have reserved padding
  `00 00 37 31`; rejecting all nonzero reserved bytes broke post-MD5 commands.
- Configure detected 16 MiB geometry in the ROM RAM descriptor before MD5. Match
  pinned esptool native USB RTC/SWD watchdog preparation; addresses depend on the
  C5 silicon's ROM UART variable (legacy v0.1 versus modern v1.x).
- A 100-percent upload can already be installed despite a later verification
  deadline. Never blindly reflash: inspect boot version/ELF, use read-only Verify
  for application MD5 and data checks, then activate the verified Android cache.
  Keep no-stub/app-only, all identity/security/layout pins and preserved data.
- Local operator provisioning is not GitHub publication and does not embed FW in
  development APKs. The automatic updater still cannot overwrite dev firmware.

## Permanent USB recovery (latest owner decision, 2026-12-13)

- Owner explicitly authorized repartitioning and loss of LittleFS, then connected
  the same C5 to PC. Preserve NVS/PHY via verified migration backups. New layout
  and C5BL1 protocol/evidence are in [recovery/README.md](recovery/README.md).
- New table is at 0x10000, NVS 0x11000, PHY 0x17000, application 0x20000 of size
  0x1e0000; LittleFS remains 0x200000/0xe00000. Do not loosen legacy ROM constants
  or silently migrate another device. Normal updates use C5BL1, app-only.
- Initial long-read failure was fixed and physically validated: packetize <=64
  bytes, wait before writes/flushes, terminal ZLP only after ready. Full 120 KiB
  prefix read and actual C5BL1 app flash/readback passed; loader/table/NVS/PHY
  unchanged. App->loader (no ROM reset), HOLD/BOOT and 30 s app heartbeat passed.
  Frozen loader hashes and remaining Android hardware gate are in recovery README.

## K706 USB and miniz findings (2026-12-13)

- The head unit is Unisoc UIS7862S/UMS512, Android 10, kernel 4.14.133, MUSB HDRC
  (`musb-sprd` parent). Enumeration/OUT can work while Bulk-IN is stuck. Whole
  head-unit restart restored RX; application/port/cable changes alone did not.
- **Do not read `/sys/kernel/debug/musb-hdrc.0.auto/regdump` on this unit.** A
  read triggered a kernel Oops in `musb_regdump_show` / `musb_default_readl` and
  reboot, confirmed in pstore. Hot-unbinding the controller is not a safe reset
  workaround either: the child lost host role and the parent rebind rebooted the
  unit. No driver/boot image was installed. DMA remained at its original `Y`.
- ESP panic during DBC inflate was traced to an ABI collision: unprefixed
  `tinfl_decompress`, `tdefl_init`, `tdefl_compress`, `mz_adler32` resolved as
  absolute ROM symbols despite the bundled miniz objects. The project miniz
  export shim now prefixes its public functions `rt3_`; never edit SDK ROM linker
  files to work around this. `check_miniz_symbols.py` checks actual ELF bindings
  in both profile builds. Native core suite passed 1064 checks with namespacing.
- USB application presence beacons run every 2000 ms before session hello,
  independently of host detection, bounded/nonblocking; no CAN TX. They report
  startup phase, host detection and reset reason. Android never treats them as
  CAN ready or update eligibility. Two-second passive receipt with zero outgoing
  application commands was physically verified on the head unit.

- DBC archive basenames must fit `CONFIG_LITTLEFS_OBJ_NAME_LEN=64` including NUL.
  The old two-hex-hash name was 136 characters and failed physical activation.
  New names use the entire compressed SHA256 in base64url (50 chars total),
  retaining full raw/compressed hashes in JSON and fallback reading of legacy
  names. Track the actual active path when replacing/deleting legacy files.
  Native storage tests cover commit, reload, legacy read and alternate gzip
  encoding; the core suite passes 1071 checks.

- Final physical rev0.1 image is version 1.0.0, ELF
  `3da7773f9d69bced5da6743b79001c07cecbf91fdd8e07690ab0ed3fc1f28989`,
  bundle `dist/firmware-local-1.0.0-archive-fix`. K706 app-only C5BL1 END/hash,
  unchanged protected prefix, actual Booting, DBC upload and 30-second stable
  session passed. Separate read-only recovery/BOOT proved persisted DBC reload
  and another 30-second stable session. Final passive USB beacon test received
  three beacons at 2004 ms intervals with zero application TX bytes. Frozen v1
  loaders were not rewritten; no permanent vendor-kernel repair is claimed.
