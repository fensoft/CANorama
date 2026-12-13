# Permanent C5BL1 USB loader

Initial provisioning replaces IDF's second-stage loader and partition table.
Ordinary firmware bundles remain **application-only**, never updating this loader.
No eFuse protection is enabled: permanence is the update contract, not an
irreversible hardware lock.

| Region | Offset | Size | Recovery writes |
|---|---:|---:|---|
| Loader reservation | `0x2000` | `0xe000` | Never |
| Partition table | `0x10000` | `0x1000` | Never |
| NVS | `0x11000` | `0x6000` | Never |
| PHY | `0x17000` | `0x1000` | Never |
| Application | `0x20000` | `0x1e0000` | Sequential transaction only |
| LittleFS | `0x200000` | `0xe00000` | Never |

Canonical padded table SHA256:
`ff20d53c1abb76165cdcd7cd78f624bcfcc0cbcaa8657481debab33c4e808994`.
Full table identity and security settings are checked before enabling writes.
Legacy ROM updates remain restricted to the old layout; no automatic migration.

## Protocol v1

Commands are bounded ASCII LF lines, fewer than 640 bytes:

```
C5BL1 1 HOLD
C5BL1 2 HELLO
C5BL1 3 PARTITIONS
C5BL1 4 READ 65536 256
C5BL1 5 BEGIN <size> <64-lowercase-hex-SHA256>
C5BL1 6 DATA <sequential-relative-offset> <up-to-256-bytes-as-hex>
C5BL1 7 END
C5BL1 8 BOOT
```

Replies: JSON `type:bl_reply,rid:<number>,ok:<boolean>` with `error` on failure.
READ adds exact offset and hex data; PARTITIONS includes names/offsets/sizes and
writable flags. HELLO also requests the JSON `type:bootloader,protocol:1,
loader:C5BL1,app_valid:<bool>,firmware:{...}` identity announcement.

Announcements repeat every 500 ms during a five-second boot window. A verified
application boots automatically without HOLD. Invalid images stay in recovery.
HOLD suppresses periodic output and prevents timeout races with preparation or
flashing. Explicit loader HELLO or ordinary CAN hello rediscovers held recovery.
BEGIN only stages metadata; DATA lazily erases application sectors, requires
four-byte alignment and strictly increasing offsets. END hashes actual flash and
runs IDF image verification. BOOT verifies before ACK and handoff. No command can
erase/write loader, table or data. Power loss returns to image validation.

## Tools

- [PC migration](../maintenance-c5.py): pinned same-device backup/MD5, structural
  image validation and explicit loader SHA, one-time migration with NVS/PHY restore.
- [PC recovery client](../c5-recovery.py): inspect partitions; raw read with
  `--read OFFSET LENGTH --output FILE`; explicit app-only `--flash-build`; BOOT.
- [Native checks](../tests/run-recovery-tests.ps1): assertions explicitly enabled;
  bounds, five-second/hold/invalid-boot, sequence/hash guards and USB readiness/ZLP.
  The same C test runs in CI before the ESP matrix. Both loaders cross-compile.
- Android detects recovery separately from CAN, sends HOLD, and shows Bootloader
  detected / Updating firmware / Booting at command send; Connected only on CAN
  ready. Dev protection, complete verified bundle and explicit-Retry guards apply.

The application's USB-only `recovery_enter` command restarts into this loader;
TCP and portable simulators do not implement it.

## Hardware evidence (2026-12-13)

C5 rev0.1 `6055f9fc7458` migrated, loader/table/application MD5 verified, NVS/PHY
restored. Initial recovery application ELF:
`5ccf70c6c7ec7a4c5e86c3140e61233dbddda49c156e258a02ed01433484a903`.
Initial C5BL1 table/NVS reads, hold >5 seconds, BOOT ACK, CAN hello/ready and
30-second application heartbeats passed. APK installed on K706, matching local
two-profile bundle cached with no USB access.

The initial long-read failure was corrected by explicit 64-byte USB packet
scheduling and terminal ZLP handling. Revised loader installed with ROM MD5;
physical 120 KiB protected-prefix read passed. Actual C5BL1 application flash
passed END verification and full byte-for-byte readback; the complete loader,
table, NVS/PHY prefix remained unchanged. Application-to-loader recovery_enter
(no ROM reset), HOLD/BOOT, and another 30-second heartbeat test passed. Without
HOLD the application handshake arrived at 8187 ms (five-second loader window
plus application initialization).

Frozen v1 loader artifacts are retained in `../dist/c5bl1-v1.zip`. Rev0.1 loader
SHA256: `611bcca687f5fa76c572e8be3d2e285b82c0bd13caa7cf8aa5dc60b84e90cafd`;
v1.x: `841de28a82e1bd115660cc0b6945d6ce3d9b654b3ab9d743d58f392b2cebe521`.
The v1.x build is compile/image-validated, not physically tested on v1.x silicon.

### Final K706 Android validation

The head unit's vendor MUSB Bulk-IN path was stuck while enumeration/OUT still
worked; a whole head-unit restart restored RX. Driver debugfs register reads
caused a kernel Oops/reboot and controller hot-rebind was unsafe (lost host role,
then parent rebind rebooted the unit). Do not repeat either diagnostic. No vendor
driver/boot image was changed and DMA remained at its original setting.

Once RX worked, DBC sync exposed a separate ESP ROM/bundled-miniz symbol ABI
collision. Namespacing project miniz fixed the panic. DBC archive activation then
exposed a 136-character basename exceeding LittleFS's 63-character limit; full
compressed SHA256 encoded as base64url now yields 50-character basenames without
truncating identity, with legacy read compatibility.

Final app-only bundle: `../dist/firmware-local-1.0.0-archive-fix`, version 1.0.0.
Installed rev0.1 application ELF:
`3da7773f9d69bced5da6743b79001c07cecbf91fdd8e07690ab0ed3fc1f28989`.
Image SHA256:
`21b3a5e3fe0b4e6c5c74c27b06b83702d4cf069a3488216d6e2ef34abfe33c6e`.
Both profiles compiled and passed ELF miniz binding and measured storage stack
checks; native suite passed 1071 checks. Only rev0.1 was physically exercised.

K706 C5BL1 application flash passed END SHA verification, boot identity proof,
and before/after hashes of the complete protected loader/table/NVS/PHY prefix.
Normal Android ownership observed Bootloader detected -> Booting -> Connected;
DBC upload and 30 seconds with unchanged boot/session and no errors passed.
A separate read-only recovery/BOOT cycle (no flash) then proved persisted DBC
reload (`DBC a jour` in localized UI) and another 30-second stable session.
Both-profile bundle cached privately with local provenance; dev APK embeds none.
This verifies the application fixes, not a permanent vendor-kernel repair.

Final-image passive beacon check also passed: three USB beacons at 2004 ms
intervals, zero application TX bytes, then normal Android ownership restored.

### Previous local plugin-removal patch (2026-12-13)

Before the single-bus update, the physical rev0.1 application was the local version 1.1.0 patch from
`../dist/firmware-local-1.1.0-plugin-lifecycle`, not the original GitHub 1.1.0
image. Its ELF identity is
`efbd6ab4491ef930622354a74a268a22a0a7a5ca6e9b161d700e54539bd529ce`;
application image SHA256 is
`fd2a37b71bc8f3c28108952798dc6962de221524c8b5841c44aaa4089b449bbf`.
Pinned C5BL1 app-only END/boot verification and unchanged protected prefix passed;
30 seconds Connected/DBC-current observation passed. Frozen loaders are unchanged.
Both profiles compiled; v1.x remains compile/image-validated only.

Physical CDCEmu deletion was acknowledged only after storage cleanup; subsequent
hello/ready reported plugin_count=0, size=0, enabled=false and emissions=0 after
connection/process recreation. Android's removal marker and matching confirmed
generation persisted, preventing reinstallation. No physical plugin Run or CAN
TX was performed: at that point the backend was nonwritable and the UI explained this.
Cached reference-note SHA256 values stayed unchanged while the details dialog
displayed translated generated labels and dynamic 0x4A8 warnings.

### Latest local single-CAN patch (2026-12-14)

The physical rev0.1 gateway `6055f9fc7458` now runs local version 1.1.0 from
`../dist/firmware-local-1.1.0-single-can-tx`, not the original GitHub release.
Application ELF SHA256:
`2115893933fe1d50fd6e70d2d5319b7e00c35e00539135a41b3be91571da05f7`.
Application image SHA256:
`318401f0e0aee773cd84d19fe73cd78f7373fde4e9086f390159edee30a1129f`.
Pinned C5BL1 app-only END/boot identity verification passed. Protected prefix
remained `24c1440cf6e2e52623d116c079c9f42e73dd8ed950757b8e00a1d8c6b20a134f`;
loader/table/NVS/PHY/LittleFS were not updated. Connected/current firmware/DBC
health remained stable for 30 seconds with no error or boot/session change.

Owner confirms one physical CAN bus. CDCEmu now routes every input/output to bus 0,
GPIO4/5 at 125000 bit/s; the second controller is disabled. Normal CAN is enabled
with the [pinned result backport](../compat/c5-v01/esp_driver_twai/README.rt3.md).
Both silicon profiles compile; the four legacy ISR entry points and both adapter
callbacks were verified in IRAM, and the backend object in internal DRAM.

Updated development APK installed in-place on K706 and emulator, with no embedded
firmware. CDCEmu explicitly installed and left stopped; physical UI shows enabled
Run and no read-only warning. No physical Run was pressed and real CAN transmission
has not been validated; normal controller operation may acknowledge received CAN.
