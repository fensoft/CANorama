# CANorama 0.1.0

First experimental Android version prepared on December 4, 2026.
Internal version: `1`. Package: `com.fensoft.c4`. Original code under the MIT license.

## Features

- Native dashboard, gauges, and customizable DBC signal mappings.
- Bundled PSA-RE community references, signal search and learning.
- External TCP or native ESP32-C5 USB CAN connection; measurements unavailable without a signal.
- Persistent captures and markers, CSV/DBC exports, and optional HTTPS synchronization.
- Automatic uploading of trips, stopped/saved captures, and DBCs after server and
  token configuration, with pending-batch retries.
- Parking radar with a grey three-door car and panoramic roof; customizable
  CANorama interface, backgrounds, and shortcuts.

## Preparation fixes

- Complete deletion of local captures and their copies in the upload queue.
- Cancellation of pending CAN batches without deleting local frames.
- Coordination with the active transfer and operation state retained after recreation.
- Internal camera events protected by signature permission.
- No preconfigured personal server, Android backups disabled, old unused assets
  excluded, and licenses/provenance documented.
- Release signature distinct from the debug key, with a supplied SHA-256 checksum.

## Installation and verification

Use `canorama-0.1.0.apk` and its `canorama-0.1.0.apk.sha256` file.
The release key differs from that of old debug APKs; direct updates from those
may be refused. Do not clear data without preparing to preserve it. See the
[guide](INSTALL.md) and [privacy notice](PRIVACY.md).

SHA-256 of the prepared APK:

```text
e2dc74b1863217119cff154ebdec02d72a7f04a3a05a4dcb7984ad3fb77b39fe
```

Release certificate CN=CANorama, RSA3072; SHA-256 fingerprint:

```text
18f9e8ccebcabc014d2e78d5359c7f736021afd3e85863f8296c4424054c6438
```

## Known limitations

Physical head-unit/ESP testing was excluded from this preparation. JVM/emulator
and local backend tests do not constitute vehicle validation. Video depends on
QF 7862 interfaces; multi-brand support remains a configuration capability,
with mainly PSA references. CAN TCP requires a trusted network. Captures are
still labeled `source=simulation` on the backend. This APK delivery is not a
Google Play submission.

The private key must be backed up off-PC with its password before relying on
future updates. No APK or code was published automatically.
