# CANorama 1.0.0

Android internal version **3**, package `com.fensoft.c4`, minimum Android **6 / API 23**.
This monorepo release includes the Android application, ESP/Windows gateway and
Home Assistant backend. It remains an experimental vehicle project.

## Five languages

- English, French, German, Spanish and Italian across Android, CAN Workshop,
  Home Assistant and the secondary test applications.
- Automatic system/browser language detection, a remembered language selector
  and English fallback. Android: **Settings → Appearance → Language**.
- Localized voice commands, recognition requests, responses and per-language
  TTS selection. Custom phrases, enabled actions and application targets are retained.
- Language switching preserves drafts, custom names, authentication, pending work,
  exact numeric input and canonical protocol values.
- Project documentation is now in English.

## Features since 0.1.1

- Configurable dashboard layouts, models, widget editing, backups and quick page
  selection, with improved parking-radar presentation.
- On-demand voice commands, navigation favorites, and ZLink/CarPlay/Android Auto
  launch commands. Launching the projection app does not guarantee phone connection.
- Bundled ESP plugin catalogue with CDCEmu, automatic synchronization and live logs.
- Recovery and ZIP export of verified autonomous ESP CAN archives.
- Home Assistant device pairing, multiple explicitly authorized devices, MCP
  analysis and proposals, with account isolation and human acceptance retained.
- YLog maintenance and Android 6/7 compatibility improvements.

## Installation and assets

- `canorama-1.0.0.apk`: Android release signed with the existing production identity.
- `canorama-1.0.0.apk.sha256` and `update.json`: exact signed-APK checksum and updater metadata.
- `CANorama-windows-1.0.0.zip`: standalone simulated CAN gateway and web interface.
- `c4_backend-1.0.0.zip`: Home Assistant OS local add-on, including its integration.
- `CANorama-esp32c5-v0.1-1.0.0.zip`: firmware for the documented ESP32-C5 v0.1
  board/SDK profile. Keep the existing 16 MiB partition layout and LittleFS data;
  no automatic flashing, erase or storage formatting is included.

Production Android updates retain the signing certificate SHA-256:

```text
18f9e8ccebcabc014d2e78d5359c7f736021afd3e85863f8296c4424054c6438
```

Debug builds use another identity and cannot be upgraded in place with the release APK.
Existing Home Assistant accounts, storage, route names and MQTT identifiers are preserved.

## Verification and limitations

Checks include native/browser five-language rendering and draft preservation,
voice grammars, Android/secondary APK builds, gateway native/TCP/HTTP tests,
backend/OAuth tests, package contents and ESP application compilation.
The ESP32-C5 v0.1 profile remains listen-only; the unwired CD changer bus remains
disabled. Real-vehicle CAN behavior and Google ASR/TTS/audio operation in every
language were not validated on the physical head unit. CAN TCP remains intended
for trusted local networks; optional backend synchronization requires HTTPS.

- [Installation](https://github.com/fensoft/CANorama/blob/v1.0.0/android/app/INSTALL.md)
- [Privacy](https://github.com/fensoft/CANorama/blob/v1.0.0/android/app/PRIVACY.md)
- [Localization](https://github.com/fensoft/CANorama/blob/v1.0.0/LOCALIZATION.md)
- [ESP/Windows guide](https://github.com/fensoft/CANorama/blob/v1.0.0/esp/README.md)
- [Home Assistant guide](https://github.com/fensoft/CANorama/blob/v1.0.0/ha_addons/c4_backend/README.md)
