# Android pre-release 0.1 review

This review describes local preparation of 0.1.0. The next version, **0.1.1 (2)**,
adds the updater and GitHub Actions publishing: see its
[release notes](RELEASE_NOTES_0.1.1.md) and the [CI procedure](GITHUB_RELEASES.md).

Date: December 4, 2026. **The requested fixes and preparation are complete for
an experimental 0.1.0 (1) APK distribution.** No code or APK was published to
GitHub during this pass. Physical testing was explicitly excluded;
JVM/emulator validation is not vehicle validation.
French control names below identify the application's current UI labels.

## Selected behavior

- [x] Automatic uploading retained after HTTPS server and token configuration,
  with an explanation in the synchronization dialog. This covers completed trips,
  stopped/saved captures, and DBC references; no per-batch confirmation is added.
  The button reads “Arrêter et envoyer” (Stop and send).
- [x] “Gérer les captures et leurs envois → Tout supprimer” (Manage captures and
  uploads → Delete all) stops capture and deletes frames, markers, sessions, and
  capture copies from the SQLite queue. Trips and DBC references are preserved.
- [x] “Annuler les envois” (Cancel uploads) removes pending CAN batches while
  retaining local frames and the watermark to avoid requeuing old batches.
  New recordings continue to be uploaded automatically.
- [x] A shared lock blocks new transfers during these operations, invalidates the
  current transfer, disconnects HTTP, and waits for it to exit before confirming.
  A copy already received by the server cannot be recalled.
- [x] SQLite purging is transactional; a late CAN callback cannot recreate a
  deleted session. The busy state survives activity recreation.
- [x] Camera close/state-change events require a signature-level sender
  permission. Other unauthorized applications are rejected.

## Privacy, sources, and resources

- [x] Former personal server removed from Android defaults and replaced with
  `example.org` examples in backend documentation. No server/token value is
  preconfigured on a fresh installation.
- [x] Auto Backup explicitly disabled. Preferences and databases remain private
  to the application; the token has no specific application-level encryption.
  Device-to-device transfers still need checking for each manufacturer.
- [x] Git rules exclude local tools, builds, data, keys, browser/emulator profiles,
  private notes, decompilations, and out-of-project prototypes. They do not erase
  any secrets already present in remote history.
- [x] Old unused web interface and reference image excluded from the APK; the
  old vehicle reference is also excluded from the future repository.
- [x] ImageGen grey three-door/panoramic-roof car integrated into the radar.
  Its generation provenance is documented; that of the earlier reference is
  unattested, and generation is not certification of third-party rights.
- [x] Original code under [MIT](../../LICENSE), bundled copy and
  Apache-2.0/Lucide-Feather attributions retained. See [LICENSING](LICENSING.md).
- [x] [Privacy notice](PRIVACY.md) and [installation guide](INSTALL.md) describe
  current data, destinations, triggers, purging, and limitations.

The scan of files intended for publication uses a temporary Git index, without
creating a repository at the root or sending code. It checks sensitive patterns,
not the absence of every conceivable secret. A maintainer's public contact in
miniz is retained. Third-party archives/binaries are not claimed to have been
fully audited. The `com.fensoft.c4` package is a public technical identity retained
for data and update continuity.

## Version and signing

- [x] `versionName=0.1.0`, `versionCode=1`, monotonic progression documented.
- [x] Long-term RSA3072 key, CN=CANorama certificate, created outside the
  repository/Dropbox in `%LOCALAPPDATA%/CANorama/signing`. Random password
  protected by DPAPI and directory restricted to the Windows account and SYSTEM.
  Secrets are not passed as arguments.
- [x] `-Release` mode separate from debug, key prevalidation before compilation,
  v1/v2/v3 signing, verification, and SHA-256 generation. No automatic deployment,
  even without `-BuildOnly`.
- [x] Signing tests confined to fixture artifacts, without overwriting the main
  deliverable or using the long-term key.
- [x] APK `build/canorama-0.1.0.apk`, `.sha256` file, and
  [release notes](RELEASE_NOTES_0.1.0.md) prepared.
- [ ] **The owner still needs to back up the key and its password off-PC**,
  following the guide. The DPAPI file alone is not portable.

The new signature prevents direct updating of an old debug APK signed with
another key. Preserve useful data before deciding to uninstall.
A release installation was not forced onto the emulator or head unit.

## Checks

- [x] SQLite tests: automatic save/stop, cancellation, copy purging, transactional
  rollback on failure, late callback, reopening, and stable identity retention;
  trips are not deleted along with captures.
- [x] Transfer-lock tests: disconnection, lease invalidation, purge order, no old
  uploads after deletion, recovery after an error.
- [x] Real `SimulationService.syncCaptures` method with network-free simulated
  HTTPS: first batch blocked, cancellation through disconnect before timeout,
  two batches purged, no second upload, then a new capture uploaded and
  acknowledged with the correct ID.
- [x] Camera instrumentation: RED before the fix, then four GREEN cases, two
  external events rejected and two internal events authorized.
- [x] Real activity recreation during purging: RED before the fix, then GREEN;
  an actual new-capture click rejected and isolated database deletion completed.
- [x] Signing tests: missing/wrong key rejected before compilation, DPAPI, ACLs,
  overwrite refusal, signatures, checksum, identity distinct from debug, and no
  automatic deployment. The test does not replace the main APK.
- [x] Build from a clean local Git clone with external SDK/JDK, a space and
  accented character in the path, and pinned-hash verification. D8 inputs in UTF-8.
- [x] Previous checks still applicable to unchanged components: mappings/measurements,
  CAN bridge, learning, DBC decoding, DBC queue, six inputs, settings interface,
  and 77 DBC conversions; cantools 45.3.0 B5 comparison (298 frames, 2,745 signals).
  Local backend: 146 tests passed.
- [x] SnakeYAML and PSA-RE SHA-256 match provenance; OSV query for 25 pinned
  Java/Vue/Python versions returned no advisories at the time of checking.
  This search is not an exhaustive security or firmware audit.
- [ ] Physical head-unit/ESP testing: **excluded at the owner's request**.
- [ ] Deployed Home Assistant backend, device-to-device transfer, and remote
  GitHub history: not validated during this pass.

## 0.1 limitations

CAN TCP without authentication/TLS: use USB or a trusted network; classic CAN
and mainly PSA bundled references, without validated universal compatibility;
CVBS video specific to the QF 7862 head unit. Retention is not automatically
limited. Captures still declare `source=simulation` to the backend, even when
a real CAN source is connected.

Target API 28/build API 29 prepares a GitHub APK, not a current Google Play
submission: [Google Play requirements](https://support.google.com/googleplay/android-developer/answer/11926878)
require separate SDK and permission work. Special HOME, overlay, and system-settings
permissions must be validated on the target hardware.
