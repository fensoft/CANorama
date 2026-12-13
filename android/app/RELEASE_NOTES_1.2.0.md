# CANorama 1.2.0

Android versionCode **5**, package `com.fensoft.c4`, minimum Android **6 / API 23**.
Android, both gateway firmware profiles and Home Assistant share version **1.2.0**.

## Settings and terminology

- Reorganize settings into an overview and six families, with searchable pages.
- Preserve drafts, focus, cursor and scroll positions during navigation and refresh.
- Separate application updates, gateway firmware, diagnostics, backup and restore.
- Use CAN Gateway instead of hardware/desktop implementation names in the UI.
- Translate generated reference details and remaining interface labels in five languages,
  without rewriting stored notes, DBC content or protocol identifiers.

## Gateway plugins

- Install a catalogue plugin explicitly without starting it; Run remains a separate action.
- Stop/remove deletes its LittleFS definition and unloads its runtime. Android retains
  the catalogue entry so it can be installed again with one button.
- Persist removal intent across reconnections; stale queued actions cannot reinstall
  or restart a plugin after a newer removal request.
- Report partial cleanup failures and retry safely, including orphaned files.
- Show gateway writability and installed/stopped state; fix the English Run label.

## Single-bus CAN and firmware

- Route production CDCEmu inputs and outputs to the same physical bus 0. Keep the
  second controller disabled; preserve GPIO4/TX, GPIO5/RX and 125000 bit/s defaults.
- Enable confirmed CAN transmission in the explicit silicon profiles. The legacy
  profile uses a project-owned pinned driver backport: only final hardware TOK
  confirms success, never generic completion, failure, abort or timeout.
- Fix the legacy driver's IRAM linker scheme and check actual ELF placement in builds.
- Preserve stable transmit buffers, one outstanding frame, zero automatic retry and
  the unsupported-driver listen-only fallback. Plugins never start automatically.
- Keep release firmware builds ahead of APK packaging. Release APKs embed the matching
  complete bundle; development APKs embed no firmware and use GitHub/cache.

## Compatibility and validation

Home Assistant API/MCP identities, bundled integration and local package version are
aligned without changing accounts, data, routes or MQTT topics. Signing identities
and package identifiers are unchanged.

The permanent C5BL1 loader remains version 1. Ordinary app-only updates do not write
the loader, partition table, NVS, PHY or LittleFS. Existing legacy layouts still need
explicit provisioning; this release does not repartition automatically.

Both silicon profiles were compiled with the preceding local 1.1.0 candidate code;
its rev0.1 app-only deployment and 30-second connection/DBC checks passed. The
physical UI showed CDCEmu installed/stopped with Run enabled. Actual vehicle CAN
transmission was not triggered or validated. v1.x is compile/image-validated only.
Normal CAN operation can acknowledge received frames; confirm board wiring and
vehicle suitability before use. No vendor Android USB driver replacement is included.

GitHub release assets include `canorama-1.2.0.apk`, checksum, `update.json`,
`firmware-index.json`, `c5-v0.1.bin` and `c5-v1.x.bin`. Optional locally packaged
archives are `c4_backend-1.2.0.zip` and `CANorama-windows-1.2.0.zip`.

[Installation](https://github.com/fensoft/CANorama/blob/v1.2.0/android/app/INSTALL.md)
| [Recovery](https://github.com/fensoft/CANorama/blob/v1.2.0/esp/recovery/README.md)
| [Home Assistant](https://github.com/fensoft/CANorama/blob/v1.2.0/ha_addons/c4_backend/README.md)
