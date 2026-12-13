# ESP32-C5 / Windows CAN bridge

The same C++ core drives two sources: simulated CAN and the ESP32-C5's physical
TWAI CAN. **The ESP starts in physical mode**, with no simulated fallback on error.
Windows keeps the simulator as its default, with no local hardware interface.
Android receives raw frames over TCP on Windows, or USB Serial/JTAG on the
ESP32-C5. The browser composes frames from the DBC.

RX/TX direction is from the head unit's perspective: in simulation, library
presets and the generator produce **RX** (simulated car), while plugins respond
in **TX**. Real transmissions on hardware CAN remain TX.
The four [Contact ON/OFF and Radio ON/OFF](examples/cdcemu-vehicle-inputs.json)
presets allow CDCEmu testing: fixed playback, 0% variation, 500 ms period for
the ON states, with no automatic startup.
The preset's `0x131` command uses 6 bytes (`80 00 01 00 01 00`), matching the
active `AUDIO_SOURCE_COMMAND` DBC, without adding two padding bytes.

## Starting on Windows

From the project root:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File esp/build-windows.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File esp/run-windows.ps1
```

The script uses the portable compiler in `../tools/zig/` or a `g++` available
in PATH (`-Compiler chemin` selects one). The executable is
`build-native/can-bridge.exe`, with no external runtime to install. Keep the
`web/` directory next to `build-native/`, or pass `--web-root chemin`.

- Interface: http://localhost:8888/ ; from another device, use the PC's IP address.
- Android: Réglages → Liaison CAN ESP / Windows → TCP, PC IP and port **29500**.
- Data: `can-data/` (library and DBC archive).
- To start without Android, the raw-frame tab works immediately.
  Under “Contrôles → Simulation”, **Start / Stop** generates traffic even without
  an Android client. The counter shows simulation frames since the last Start
  (excluding library and manual sends), and stays frozen after Stop.
  The period sets a complete cycle of all simulatable DBC signals, without
  truncating to 256 messages. **Drift X%** moves each signal from its previous
  value by at most ±X% of its DBC range, without exceeding the bounds: at least
  one representable step if X > 0, no variation at 0%.
  Enumerations switch to another valid DBC state each cycle.
  “Appliquer les réglages” adjusts the period/drift while running without
  resetting values or the counter. All multiplexed branches are emitted;
  incompatible definitions are listed. Without a DBC, a raw demonstration is used.

Options: `--web 8888 --tcp 29500 --bind 0.0.0.0 --data dossier --capacity 65536`.
The number of frames in memory is configurable; it does not depend on PC RAM.
Only one Android TCP client is accepted at a time. The two ports are distinct.
The server listens on local interfaces; allow the application through Windows
Firewall if Android needs to access it from the local network.

## Web interface and DBC

The web interface supports **English, French, German, Spanish and Italian**.
By default it follows the browser's preferred supported language (including
regional variants), with English as the fallback. The header language selector
remembers an explicit choice in this browser; **Automatic (browser)** restores
automatic selection. If browser storage is blocked, selection still works for
the current page. Changing language preserves edits, selected frames, filters
and expanded panels and does not send CAN or control commands.
DBC names, units, enum labels, saved preset names and wire bus identifiers remain
unchanged. Known backend errors are translated for display only; unknown technical
details remain available verbatim. Exact decimal display uses the selected locale
without losing 64-bit precision; the physical-value input also accepts its decimal
comma. Raw CAN IDs, bytes and exported JSON retain their protocol format.

Localization checks: `node esp/tests/web_i18n.test.cjs`,
`python esp/tests/test_windows_package.py`, plus the browser and native integration
suites below. The portable Windows archive includes both `Start.cmd` and the
compatible `Demarrer.cmd` launcher.

The interface offers DBC signals and enumerated/physical values, byte preview,
raw editing, a filterable RX/TX monitor, a named library, duplication,
JSON import/export, single/periodic replay with global stop, and KEY mask 0–15.
Library playback and pauses are restored when the source restarts, including
their intervals and variations. Simulated generation stays stopped.
Playback settings are collapsed by default; “Tout arrêter” remains visible.

The **Log / Dernières valeurs** button switches between the last 300 frames and
the latest frame for each bus/ID/CAN-type combination observed since the page
opened, the source boot changed, or the last clear.
The deduplicated mode also retains infrequent IDs that have left the log.
The monitor offers instant search within the selected mode:
hexadecimal/decimal ID, bytes with or without spaces, bus, direction, CAN type
and DBC message/signal names. Terms are combined, ignoring case and accents,
and search combines with bus/ID/direction filters.
Without a DBC, raw search criteria remain available.

The compact layout groups settings on one line. Preset actions are small icons
at the top right, with accessible labels and tooltips: ▶ becomes ⏸ during playback.
The presets' “Trame brute” detail is removed; byte editing remains available
through Modifier.
All sections and presets are collapsible; their buttons remain accessible in
headers. On mobile, the library comes before composition. Navigation links open
their panel; Modifier opens composition and selecting a frame automatically
opens its decoding.
Library presets are collapsed by default. Their latest RX/TX value remains
visible: decoded signal with unit/label if the DBC matches, otherwise raw bytes.
“—” means no matching frame is known.
Updates do not close a detail that was opened manually.
The ↺ button really resets the CAN signal to **0**, emits it immediately and
pauses its replay. Other signals in the frame are preserved and continue their
replay. Zero remains in shared frames even if the signal was already paused.
The matching DBC is required to encode physical zero; a raw preset resets the
entire frame to zero. Saved presets remain unchanged.
This command requires an updated source (`replay_reset` in status).
An old server/firmware without Play/Pause status is explicitly reported:
update and restart it before using these buttons. Serving new web files with
an old Windows executable does not update the CAN core.

The header's ☾ / ☀ button switches between light and dark themes. Without a
saved choice, the theme follows the system, including live changes.
An explicit choice is remembered in this browser and applied before styles load.
If local storage is blocked, the button remains usable for the session without
preventing CAN functions.

Each preset has a **▶ Lecture / ⏸ Pause** button. Start several presets to send
several IDs in parallel; those with the same ID are merged.
The button reflects the source's actual state, including after reloading the page.
Pause freezes only that signal at its last value while the others continue.
If all presets for an ID are paused, that ID stops transmitting.
Play resumes the saved settings and timing without catching up missed periods.
Global stop also clears paused configurations; the next start uses the interval
and variation selected in the form.
Editing or deleting a preset removes only its replay; unchanged presets retain
their state, even if their indices change.
The library and playback are saved together in `presets.json`
(version 1, optional `replay_state` field), on each command, not each frame.
Frozen bytes are those of the last saved command; variations resume without
catching up elapsed periods. Legacy files remain readable.
A save failure is reported and preserves active configurations.

**▶ Lecture** defaults to a random variation of **±5% of the DBC range**, centered
on the saved value of **only the selected signal** and bounded by its range.
All other frame bits are preserved unchanged.
The percentage is adjustable (0% preserves the bytes unchanged).
The source samples each period, without center drift, and continues after the
browser closes. State signals of 1 to 4 bits use their possible DBC values:
1 bit holds its state for 2 to 10 transmissions (a new draw at each transition),
2 bits for 3 transmissions, 3 bits for 4 and 4 bits for 5. The value actually
changes at every transition. Enumerated signals use only their named DBC states,
with the same duration rule based on bit width. The multiplexer and its inactive
branches stay fixed. Wider measurements retain the percentage window and their
DBC resolution. The matching DBC must be loaded for nonzero variation.
A single send always preserves the saved bytes.
Periodic presets with the same **bus + ID + standard/extended type** are merged:
**one frame per period**, with all their independent variations.
The last selected interval applies to the group; reactivating the same signal
replaces its setting without duplication. Unselected bits remain those of the
first preset, even if later presets have different background bytes.
At 0%, the signal stays fixed and still participates in merging if its DBC is loaded.
Different IDs, buses or types run in parallel (maximum 128 groups).
Global stop stops all groups. Incompatible DLCs, DBC hashes, overlapping signals
or multiplex selectors are rejected without changing active transmissions.
Without a matching DBC, raw replay at 0% replaces its group's entire frame,
without stopping other groups. A variable raw replay must be stopped before
adding targeted signals to it.
The preset remembers the signal name and DBC hash when added from
**Message > Signal**; duplication, import/export and raw editing of the same
message preserve that choice. A legacy raw preset without a saved signal must
be saved again after explicitly selecting the signal, or replayed at 0%.

DBC composition uses a single **ID · Message > Signal** list.
Search filters each pair by message, signal or decimal/hexadecimal CAN ID;
multiple terms combine, for example `FAST_BSI_DATA > RPM` or `0xB6 RPM`.
The selection and entered value are preserved while the signal remains in the results.
Clicking the signal fills the preset name with **Message > Signal**, within the
existing 96-byte limit. A custom name remains editable.

Clicking a monitor row (or pressing Enter/Space) opens the
**Décodage de la trame sélectionnée** section. It displays a snapshot of that
frame: active signals, exact physical values, units, DBC labels and raw values.
Subsequent traffic does not replace this snapshot. Missing DBCs, unknown IDs
and incompatible DLCs are explicitly reported.

The DBC is parsed, encoded and decoded in the browser: Intel/Motorola, signedness,
factor/offset, enumerations, simple multiplexing and exact 64-bit integers.
Unrepresentable values and unsupported constructs are reported. Editing a signal
preserves other bits of the latest message with the same bus, ID and
standard/extended type. Presets save **bytes** and remain replayable if the DBC changes.

Android gzips its DBC before publication. At each connection, the SHA-256 of the
**uncompressed content** is compared: if the source reference is absent or
different, Android automatically sends its selected DBC. If the hashes match,
no transfer takes place. Android no longer automatically downloads a different
reference on connection, and the Android manual publication button is removed.
Web import remains possible, but a future Android connection will replace it
if it differs from its local selection.
The ESP performs no compression.

Limits: gzip archive 1 MiB, content 2 MiB, 128 presets, 96-byte UTF-8 names,
768-byte protocol chunks and 2048-byte JSON lines. The firmware checks gzip/CRC,
size and hash before activation. Archives are addressed by their compressed
content; a reference change uses an atomic versioned manifest. An interruption
or write failure preserves the previous DBC.
The browser must support `DecompressionStream` (recent Edge/Chromium).

## Building for ESP32-C5

### Physical CAN (ESP default mode)

The `esp_driver_twai` driver uses both C5 controllers.
An external transceiver suitable for the bus is required; the firmware configures
logical TX/RX GPIOs, not CAN-H/CAN-L directly.

| Logical channel | TX | RX | Default bitrate | At startup |
|---|---:|---:|---:|---|
| Confort | GPIO4 | GPIO5 | 125000 bit/s | Enabled |
| Chargeur CD | -1 | -1 | 125000 bit/s | Disabled, wiring undefined |

Settings: `menuconfig` → **CAN bridge** → each channel's GPIO/bitrate and
**Physical CAN listen-only**. A `-1/-1` pair disables a channel. Memory, USB,
UART and boot pins, duplicates and CAN/KEY collisions are rejected before any
GPIO configuration. Defaults follow the first channel planned in the project's
wiring sheet; they must match the actual assembly. The two bus labels do not
prove there are two separate vehicle networks: do not connect two channels to
the same bus by default.

The explicit v0.1 and v1.x profiles enable normal CAN operation. The v0.1
profile selects the project-owned [pinned driver backport](compat/c5-v01/esp_driver_twai/README.rt3.md):
only hardware buffer status TOK confirms a successful transmission; a generic
TX completion, error, abort or timeout never does. The v1.x profile uses its
SDK's native success result. Unsupported drivers retain the listen-only fallback.
The owner confirmed one physical bus: the production CDCEmu catalogue uses bus 0
for both its inputs and outputs, with controller 1 disabled. No second wiring or
automatic plugin start is implied. The driver accepts classic CAN,
standard/extended, DLC 0–8; FD and RTR frames are not published.

Reception passes through a 512-frame ISR queue, drained without blocking into
the shared ring and autonomous gzip journal. Timestamps are taken in the
interrupt, before queueing. Callbacks and their data remain in internal
IRAM/DRAM during flash writes. Permanent driver resources are allocated before
calculating the 50% of available SPIRAM for the ring.

In normal mode, transmission is confirmed only after hardware completion,
with a bounded 20 ms wait and no automatic hardware retry. A timeout is explicitly
indeterminate: do not resend the command automatically.
The buffer is retained until hardware completion; a late confirmation is logged
without producing a false initial acknowledgment. A replay error pauses it;
a source change stops replays and simulation, and restored legacy replays are
never started automatically on physical CAN.

`/api/status` exposes `backend`, `backend_ready`, `backend_writable`,
`backend_error` and `can_hardware`: configuration/state of each channel,
`rx_dropped`, `rx_rejected`, RX/TX errors and bus-off state. A bus-off remains
visible, with no fallback simulator. Reselecting **CAN matériel** resets the
driver and discards old transactions, without retransmitting them.

Compilation is not an electrical test. Flashing on COM6 and the USB handshake
were performed on 2026-12-10; reception through the transceivers and the actual
assembly's bus still needs validation.

Queried hardware: **ESP32-C5NR4 v0.1, PSRAM 4 MB, flash 16 MB, USB COM6**.
The old editor configuration (`.vscode/settings.json`) pointed to ESP-IDF 5.4.0
and compiler `esp-14.2.0_20241119` in the user profile. Those old directories
may no longer exist on a new machine.

**Do not use ESP-IDF 5.5.2 for this v0.1 board**: that version accepts only v1.x
chips. Snapshot
[`d930a386dae78cfab75f313af3df67921e748fc4`](https://github.com/espressif/esp-idf/commit/d930a386dae78cfab75f313af3df67921e748fc4)
(5.5-dev, 2025-04-16) is the last SDK recommended for v0.1 in the
[official Espressif tracker](https://github.com/espressif/esp-idf/issues/14021).
It also includes the new TWAI driver, absent from the original 5.4 tag.

Restore this isolated environment with:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File esp/setup-sdk-v01.ps1
```

The SDK goes in `../tools/esp-idf-c5-v01/`, tools and Python in
`../tools/espressif-c5-v01/`. The build script selects this SDK by default,
with C5 v0.1 settings and a **separate `build-idf-v01/` directory**.
Existing v5.5.2 tools remain untouched. Local Python constraints retain
`esptool==4.8.1`, compatible with this revision. Do not use `--force` to bypass
a revision refusal. `-SdkPath` remains available for other hardware.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File esp/build-esp.ps1
```

If Windows locks `.obj.d` files, add `-KeepDependencyFiles` to use Ninja with
`-d keepdepfile`.

To build only the application firmware without preparing a new LittleFS image,
use `-AppOnly`. This is sufficient for an application update that preserves
existing storage. If `ccache` hangs before GCC starts, rerunning with
`$env:CCACHE_DISABLE='1'` builds without that cache.
This choice neither flashes anything nor erases data.

On Windows, the script reuses/creates drive `R:` via `subst` when the SDK is
in the project's long path. This avoids GCC compiler header/library errors.
Choose `-ShortDrive S:` if R: is occupied; the mapping remains available for
IDF/debug commands and can be removed with `subst R: /D`.
The script does not flash anything. Old Zigbee `sdkconfig` files are left as
reference; the new build uses `sdkconfig.defaults` and its own
`build-idf-v01/sdkconfig`.

Outputs: `build-idf-v01/RT3_CAN_bridge.bin`, `bootloader/bootloader.bin`,
`partition_table/partition-table.bin` and `storage.bin`.

| Partition | Offset | Size |
|---|---:|---:|
| NVS | `0x9000` | `0x6000` (24 KiB) |
| PHY | `0xF000` | `0x1000` (4 KiB) |
| Factory application | `0x10000` | `0x1F0000` (1.9375 MiB) |
| LittleFS `storage` | `0x200000` | **`0xE00000` (exactly 14 MiB)** |

Bootloader at `0x2000`, table at `0x8000`, flash ends at `0x1000000`. No OTA.
The build checks that the firmware fits in the application partition.

### First flash and data preservation

In a configured ESP-IDF terminal, from `esp/`:

```powershell
idf.py -B build-idf-v01 -p COM6 flash
# First initialization only: this command overwrites LittleFS data.
idf.py -B build-idf-v01 -p COM6 storage-flash
```

The LittleFS image is generated separately and **is not included** in `idf.py flash`.
The firmware never automatically formats missing or corrupt storage.
After the very first initialization, do not run `storage-flash` again for a
simple firmware update. As the old project's offsets differed, the new layout
requires this explicit initialization.

ESP Wi-Fi starts as access point **RT3-CAN**, password **rt3-can-setup**,
web http://192.168.4.1/ . Station mode is not implemented in this version.
Settings use `idf.py -B build-idf-v01 menuconfig` → CAN bridge.
Android can use USB without connecting to Wi-Fi.

### USB, memory and KEY1/KEY2

Android uses host/OTG mode and must authorize the USB device. The driver targets
native Espressif CDC-ACM **303A:1001**, not CH340/CP210x. The USB stream is
reserved for the protocol; application logs go to UART, without mixing JSON/logs.

After NVS, LittleFS, Wi-Fi, HTTP server, USB driver, queues and task stacks,
the firmware measures free SPIRAM. It reserves **50% of what remains**, rounded
to a whole number of raw frames (32 bytes per record on this target).
If unavailable/fragmented, an explicit fallback to 256 internal-RAM frames is
reported. `/api/status` exposes the measurement, capacity and bytes.

The ring buffer continues without a client. Saturation overwrites the oldest
frames and counts losses; the reader catches up with sequences still present.
Frames are retained until overwritten, even after acknowledgment, allowing
resumption with Android's last cursor. Power loss clears the RAM buffer.
Historical frames are decoded/logged without replaying actions.

### Autonomous capture on power only

Without a real USB host and with the **physical source** active, the ESP records
frames in **gzip files on LittleFS**, sealed every minute. Compression is
streaming and writes are batched in blocks. A very busy minute can produce
several files, each limited to 1 MiB of uncompressed JSON.

**As soon as a PC or head unit is detected as a USB host**, even without an
application reading the queue, the partial segment is sealed and the firmware
returns to normal RAM/transfer operation. USB power alone does not trigger
this return. Unplugging the host re-enables autonomous capture.

Completed archives survive power loss; only the current segment may be lost.
At restart, only unfinished temporary capture files are cleaned up.
No automatic formatting. Quota: **10 MiB**, without deleting old unretrieved
captures. If storage is full or unavailable, flash capture explicitly stops
(`capture_error` in `/api/status`) and the RAM queue continues.
The DBC and presets are not deleted.

The updated Android app automatically retrieves gzip files after connection,
checks size/SHA-256/gzip integrity and saves them locally before deleting them
from the ESP. An interruption leaves files retrievable on the ESP.
In CAN transport settings, **Exporter les archives autonomes gzip (ZIP)** exports
the original gzip files for analysis. These are raw histories, without executing
actions or inventing wall-clock dates for earlier boots.
The regular CAN session CSV remains independent.

**Simulated frames are never archived on LittleFS**: automatic simulation,
manual sends and replay on the simulated backend remain only in the RAM buffer
and live stream. Switching from physical to simulator seals the current physical
segment before the change; no simulated capture file, even temporary, is created.
Existing physical archives remain retrievable and are not deleted on a source change.

Android estimates dates using an anchor before transfer:
`date_trame = date_réception_ancre − (horloge_source − timestamp_trame)`.
Timestamps are monotonic microseconds; no ESP wall clock is needed.
A new boot resets the cursor. Dates remain estimates affected by USB/TCP latency.

The `keys` command receives an integer 0–15. Bit 0 drives **configured** GPIO0,
bit 1 **configured** GPIO1, etc. These names refer to the four configuration
entries, not mandated physical pin numbers. Pins are disabled by default (`-1`).
Configure four distinct outputs in menuconfig. The firmware rejects memory,
USB, boot and console UART pins, and GPIO4/5 reserved for future CAN.
Masks remain held until the next command; startup and disconnection reset them
to zero. Windows simulates the same mask. No pending command is replayed after
reconnection.

Android's floating test uses **`keys_pulse`**: a local three-second delay,
then a 500 ms pulse timed on ESP/Windows, independently of acknowledgment.
Capability `key_pulse:true` is advertised in hello/status; older gateways must
be updated. Pulses do not overlap and do not replace an already held manual mask.
`keys:0` releases and cancels; a valid manual command can replace a pulse.
A GPIO failure on release is reported without a false zero and release is
retried on subsequent ticks. No press is persisted or replayed.

## Verification

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File esp/build-windows.ps1 -Test
py -3.10 esp/tests/integration.py
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-can-bridge-tests.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-dbc-signals-tests.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly
```

Web suites: `node esp/tests/web_codec.test.cjs` and `node esp/tests/web_app.test.cjs`.
The two browser tests `web_browser.test.cjs` / `web_native.test.cjs` use
`playwright-core` and Chromium/Edge via `PLAYWRIGHT_CORE_PATH` and `BROWSER_PATH`.
They notably check a real 767296-byte DBC against the Windows executable.

The protocol and all HTTP routes are described in [PROTOCOL.md](PROTOCOL.md).
Licenses are in [third_party/](third_party/README.md).

Validation status: Windows and ESP builds completed, native/web/Android suites
run, APK signed. v0.1 firmware flashed on COM6, hashes checked, USB handshake
and LittleFS access verified; approximately 60,120 frames in PSRAM.
The USB link to the Android head unit, Wi-Fi, GPIOs and electrical CAN reception
on the vehicle still need verification. No implicit APK installation.

## Explicit C5 firmware profiles and Android bundle

`build-esp.ps1 -Profile c5-v0.1` (the default) uses the pinned legacy SDK and
`build-idf-v01/`. `-Profile c5-v1.x` uses the pinned ESP-IDF v5.5.2 SDK and
`build-idf-v1/`. Each build has its own generated sdkconfig, with shared board
settings in `sdkconfig.defaults` and revision selection in `sdkconfig.c5-*`.
The script refuses a mismatched SDK/profile instead of lowering revision checks.
Both explicit profiles enable confirmed TX, with Chargeur CD disabled. The board
wiring and 16 MiB flash/4 MiB PSRAM configuration are unchanged; these profiles
do not establish support for other flash capacities or board pinouts.

Known update revision IDs are exactly **1 (v0.1), 100 (v1.0), 102 (v1.2)**.
The SDK image revision ranges are 1..99 and 100..199 respectively; this does not
authorize automatic updates for unknown intermediate or future revisions.
The silicon revisions are listed in the [official Espressif chip errata](https://docs.espressif.com/projects/esp-chip-errata/en/latest/esp32c5/01-chip-identification/index.html).
Only compilation is checked for v1.x: no physical CAN/electrical validation is
implied, and this work neither flashes hardware nor installs Android.

A clean Windows runner with Python **3.10** can restore either environment:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File esp/setup-sdk.ps1 -Profile c5-v0.1 -Python C:/Python310/python.exe
powershell -NoProfile -ExecutionPolicy Bypass -File esp/setup-sdk.ps1 -Profile c5-v1.x -Python C:/Python310/python.exe
powershell -NoProfile -ExecutionPolicy Bypass -File esp/build-esp.ps1 -Profile c5-v0.1 -AppOnly -KeepDependencyFiles
powershell -NoProfile -ExecutionPolicy Bypass -File esp/build-esp.ps1 -Profile c5-v1.x -AppOnly -KeepDependencyFiles
python esp/package-firmware.py --build-v01 esp/build-idf-v01 --build-v1 esp/build-idf-v1 --output esp/dist/firmware
python esp/tests/test_firmware_package.py
```

For independent CI matrix jobs, package each build using
`--profile c5-v0.1 --build-dir esp/build-idf-v01 --output artifact-v01` (or its
v1.x equivalent). The output contains only `descriptor.json` and `app.bin`.
Combine the downloaded artifacts with
`python esp/package-firmware.py --combine artifact-v01 artifact-v1 --output OUTPUT`.
Both profiles are mandatory. The combined output contains `index.json` plus
`c5-v0.1.bin` and `c5-v1.x.bin`, suitable for embedding below Android's
`assets/firmware/` and protected by APK signing. No bootloader, partition table,
LittleFS image, erase operation, OTA partition or repartitioning is included.

The validator checks image/segment bounds, ESP checksum and appended SHA-256,
chip ID, SDK revision range, app descriptor/version and ELF digest, flash size,
app offset, unchanged partition layout, disabled second controller, and confirmed-TX/cache-safe requirements for normal CAN operation.
The schema-1 index contains `profiles`, each with `id`, `version`, `chip_family`,
`supported_revisions`, `flash_bytes`, `app_offset`, `app_partition_size`,
`partition_table_sha256`, `image_size`, `image_sha256`, `app_elf_sha256`, `asset`.
The partition digest covers all 0x1000 bytes at 0x8000, padding the build artifact
with 0xff; ELF identity comes from the app descriptor, not a computed app-image
hash. The combiner rechecks image identity, lengths/digests, profile allowlists,
matching versions/layouts and safe asset basenames before emitting anything.

Bundle verification can also be run without rebuilding:
`python esp/package-firmware.py --verify-bundle esp/dist/firmware`.
Android release builds require `-Release -FirmwareBundleDirectory esp/dist/firmware`
and a complete verified two-profile bundle matching the Android manifest version
before reading signing settings.
The build stages assets separately below its output directory, never copying
firmware into tracked sources. Development builds reject a supplied bundle and
embed no firmware; they download the exact Android version from GitHub by default.
`--verify-apk APK --bundle-dir DIRECTORY` checks that the signed APK contains
exactly the validated firmware filenames and bytes, with no extra firmware asset.
The release workflow builds both profiles first using `-Version X.Y.Z` from the
Android manifest, uploads only descriptor/app artifacts between jobs, and verifies
the complete bundle before Android release compilation. The release publishes
`firmware-index.json` and both `.bin` files alongside the APK.

## K706 USB diagnostics and application robustness

On the physical K706 (UMS512, Android 10, kernel 4.14.133), MUSB Bulk-IN
stalled even though enumeration and OUT worked. A whole head-unit restart
restored RX; this is not evidence that a permanent kernel fix was installed.
Do not read MUSB debugfs `regdump` or hot-rebind this vendor controller: the
former produced a kernel Oops and the latter lost host role/rebooted the unit.
See [operator notes](AGENTS.md#k706-usb-and-miniz-findings-2026-12-13).

Before application hello, a bounded USB presence beacon is emitted every two
seconds (also during startup), independently of the USB host-detection hint.
It is diagnostic only: Android does not treat it as a valid CAN session.
Normal console output stays off USB. See [protocol](PROTOCOL.md).

Bundled miniz exports are namespaced `rt3_` to avoid C5 ROM ABI collisions.
Both profile builds check actual ELF symbol bindings and storage stack budgets.
DBC filenames encode the entire compressed SHA256 in unpadded base64url (50
characters including prefix/suffix), fitting LittleFS's 63-character limit.
The full raw/compressed hexadecimal hashes remain in metadata; existing legacy
filenames can still be read and are cleaned only after successful replacement.
