# CANorama 1.1.0

Android internal version **4**, package `com.fensoft.c4`, minimum Android **6 / API 23**.
Android, both ESP32-C5 silicon profiles and Home Assistant use version **1.1.0**.

## Android and firmware updates

- Verified automatic APK downloads, reusable private cache, readiness notification
  and foreground installation offers. Android confirmation remains required.
- ESP firmware versions listed from GitHub, defaulting to the Android version.
  Different selected stable versions are aligned automatically; known development
  firmware is protected and unknown identities fail closed.
- Release APKs embed the matching complete two-profile firmware bundle. Development
  APKs embed no firmware and retrieve the exact selected GitHub version or cache.
- Release builds finish and verify both ESP profiles before building the APK.

## CAN settings and USB recovery

- Stable overview with dedicated connection, firmware, C5-detail and diagnostic
  pages, preserving drafts and back navigation.
- Persistent asynchronous USB reads, bounded startup resynchronization and
  explicit Bootloader detected / Booting / Connected states.
- ESP presence beacons every two seconds before hello, including during startup.
  Presence alone never enables CAN commands or firmware updates.
- Permanent C5BL1 recovery provides a five-second window, partition listing/reads,
  verified application-only flashing and explicit boot. Ordinary application
  updates cannot overwrite the loader, partition table, NVS or PHY data.

## ESP robustness

- Prevent bundled miniz functions from resolving to incompatible C5 ROM symbols.
- Reduce DBC storage stack usage and check measured stack/ELF bindings at build time.
- Keep full DBC archive hashes in filenames compatible with LittleFS, retaining
  legacy reads and atomic metadata activation.
- Preserve panic diagnostics and complete remaining five-language UI translations.

## Home Assistant

- Align the add-on, bundled integration, HTTP health/API metadata and MCP server
  version. Existing accounts, data, identifiers, routes and MQTT topics are retained.

## Assets and compatibility

The automated GitHub release publishes `canorama-1.1.0.apk`, its `.sha256`,
`update.json`, `firmware-index.json`, `c5-v0.1.bin` and `c5-v1.x.bin`.
The separately packaged local add-on is `c4_backend-1.1.0.zip`; the portable
Windows simulator is `CANorama-windows-1.1.0.zip`. These two archives are prepared
locally and are not uploaded by the Android/ESP workflow.
Use only the firmware profile validated for the device's silicon revision.

Production APK signing identity is unchanged. Debug APKs use a different key and
cannot be upgraded in place with a production APK without Android's usual
signature constraints.

Existing legacy ESP layouts require explicit operator provisioning to install
C5BL1; a normal automatic firmware update does not repartition or migrate them.
The frozen recovery loader remains version 1: the application version bump does
not require rewriting it. v1.x firmware is compile/image-validated; physical
recovery and DBC checks were performed on rev0.1 with the preceding 1.0.0 build.

On the K706, a vendor MUSB receive stall cleared after a head-unit restart.
No vendor driver replacement or permanent kernel repair is included.

[Installation](https://github.com/fensoft/CANorama/blob/v1.1.0/android/app/INSTALL.md)
| [ESP recovery](https://github.com/fensoft/CANorama/blob/v1.1.0/esp/recovery/README.md)
| [Home Assistant](https://github.com/fensoft/CANorama/blob/v1.1.0/ha_addons/c4_backend/README.md)
