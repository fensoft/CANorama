# Installing and building CANorama 0.1.1

The prepared version is **0.1.1**, `versionCode=2`, package `com.fensoft.c4`.
A release signature separate from development mode is available.
See the [readiness review](RELEASE_0.1_REVIEW.md) and
[privacy notice](PRIVACY.md). Hardware testing was excluded from this preparation:
this version remains experimental.

## Compatibility and limitations

| Feature | Code scope | Available validation |
| --- | --- | --- |
| Native Android interface | Declared minimum Android 6 / API 23, target API 28 | Android 10 / API 29 emulator and JVM tests; Android 6 not physically validated |
| CAN over TCP | Windows/ESP gateway protocol v1, default port 29500 | Protocol tests; use a trusted network |
| CAN over USB | USB/OTG host; native ESP32-C5 Serial/JTAG VID:PID 303A:1001 | Transport code and tests; physical Android testing outstanding |
| CH340/CP210x USB serial adapters | Not supported by the current selector | Not compatible within this scope |
| DBCs and mappings | Standard/extended classic CAN; bundled PSA-RE references | Generation of all 77 variants and independent B5 comparison |
| Radar overlay | Bar levels, per-sensor DBC min/max scales; overlay permission | Software tests; vehicle testing outstanding |
| CVBS/AUX video | QF 7862-specific system interfaces | Validation on this head unit still required; not universal camera compatibility |
| HTTPS synchronization | User-configured server and token; optional HA backend | Local backend tests; no evidence of an actual HA deployment provided here |

The multi-brand name refers to configuration through DBCs and mappings. The
provided references are mainly PSA; no universal vehicle compatibility is claimed.
Signal meanings must be validated on the target vehicle. Do not use experimental
readings as a replacement for the vehicle's instruments.

## Installing an APK

UI paths and button names below retain the application's current French labels.

1. Use only an identified APK and the SHA-256 checksum supplied with the release.
   The release APK is `canorama-0.1.1.apk`, accompanied by its `.sha256` file.
   Debug mode still produces `c4-vts-simulation.apk`, with a different signature.
2. Temporarily allow installation from the chosen source in Android, then install
   the APK. Screen names vary by head unit.
3. The home-screen role is optional: keep the existing launcher until configuration
   and testing are complete.
4. In Réglages → Véhicule et DBC (Settings → Vehicle and DBC), choose the reference;
   create suitable mappings before expecting measurements. Gauges without a
   signal display a dash.
5. In Réglages → Liaison CAN (Settings → CAN connection), choose TCP or USB. For TCP,
   enter the gateway's address, not the synchronization server's. In a standard
   emulator, `10.0.2.2` refers to the host machine, not a physical head unit's address.
6. Synchronization is optional. Before entering a server and token, read the
   automatic triggers and deletion limitations in the notice.

A future release key different from the development key may prevent direct
updating. Do not uninstall or clear data to bypass this without deciding what
to preserve: settings and local queues would be lost.

## Permissions

| Access | Purpose | If refused or not granted |
| --- | --- | --- |
| Internet | Configured CAN TCP and HTTPS synchronization | Corresponding network connection unavailable; local storage retained |
| USB host and device permission | ESP32-C5 USB connection | USB unavailable; TCP can be configured separately |
| Camera | Compatible CVBS/AUX preview | Permission-required message; no preview |
| Installing applications from CANorama | Install a verified update APK | Download possible; installation deferred until Android permission and confirmation |
| Overlay | Radar popup above other applications | Overlay unavailable |
| Modifying system settings | Brightness according to mapped actions | System setting unavailable or limited |
| HOME screen | Optional use as a launcher | Manual launch from the existing launcher |
| Foreground service and startup | Maintain/resume background functions | Behavior depends on Android and manufacturer restrictions |
| Stopping background processes | Application cleanup action | Results limited by Android restrictions |

GPS, microphone, contacts, and SMS are not requested by the current manifest.

## Application updates

An HTTPS check of public releases runs at startup, at most once per 24 hours.
The **Réglages → Applications → Rechercher une mise à jour** button (Settings →
Applications → Check for updates) checks immediately. Automatic check errors remain
silent; a manual check explains a missing release or network error.

If a newer version is offered, choose **Télécharger** (Download) or **Plus tard**
(Later). Before offering installation, CANorama checks the file's SHA-256, size,
identity, version, and signature. Older versions, other applications, or different
signatures are rejected. Final confirmation always belongs to the Android
installer; there is no silent installation.

On Android 8 and later, temporarily authorize CANorama as an installation source
if requested, then resume installation when returning to the application.
An initial installation of version 0.1.1 is still required to obtain the updater:
the old 0.1.0 APK does not have this mechanism. Debug builds use a different key
and cannot receive public release APKs through this updater.

Releases are built and signed by the
[GitHub Actions workflow](../../.github/workflows/release.yml), with the key stored
only in encrypted secrets. See the [publishing procedure](GITHUB_RELEASES.md).

## Building from source on Windows

Prerequisites for the verified configuration: PowerShell 5.1 or later, Git,
Temurin JDK 17.0.21.1+2, SDK platform **android-29 revision 5**, Build Tools
**35.0.0**, and Platform Tools if ADB deployment is wanted. The release target
remains API 28; compiling with API 29 is not a Google Play migration.
The SnakeYAML 2.7 JAR and pinned references are already in the sources.

Install these tools separately; the local `tools/` directory is not distributed.
Standard SDK installations can use:

```powershell
sdkmanager 'platforms;android-29' 'build-tools;35.0.0' 'platform-tools'
$env:JAVA_HOME = 'C:/Android/jdk-17'
$env:ANDROID_SDK_ROOT = 'C:/Android/sdk'
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly
```

Adapt the example paths. For a different tool layout:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly `
  -JdkPath 'C:/Android/jdk-17' `
  -AndroidJar 'C:/Android/sdk/platforms/android-29/android.jar' `
  -BuildToolsPath 'C:/Android/sdk/build-tools/35.0.0'
```

The development APK is produced at `android/app/build/c4-vts-simulation.apk`.
The historical name is retained for scripts. Without `-BuildOnly`, the script
installs and launches the application on `emulator-5554` by default, or the target
explicitly specified by `C4_DEVICE`. Omit it only for an intentional deployment.

To verify independence from existing build files, the following test creates a
disposable local Git repository of Android inputs, clones it into a directory
with a space and accented character, checks pinned dependency hashes, and builds
that clone with external tools. It does not modify the GitHub repository:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-clean-build-tests.ps1 `
  -JdkPath 'C:/Android/jdk-17' `
  -AndroidJar 'C:/Android/sdk/platforms/android-29/android.jar' `
  -BuildToolsPath 'C:/Android/sdk/build-tools/35.0.0'
```

This check validates a build from a clean clone using the specified tools, not
bit-for-bit APK equality: the test notably generates a new debug key.
The build verified here requires neither Gradle nor Android Studio.

## Version numbers

The displayed version is `versionName`, currently `0.1.1`. The internal number
`versionCode`, currently `2`, must strictly increase for every new version
distributed under the same package and key, including patches.
For example: `0.1.2` → `3`, `0.2.0` → `4`. Never reuse a distributed code.

## Release signing

The long-term key is stored outside the repository and Dropbox, at
`%LOCALAPPDATA%/CANorama/signing/canorama-release.p12`. Its random password is
protected by Windows DPAPI in `password.dpapi`, accessible to the current Windows
account; the directory is restricted to that account and SYSTEM. Passwords are
passed to Java tools through temporary environment variables, not argument values.

For an initial identity on a new project only:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/initialize-release-signing.ps1
```

This script refuses to overwrite an existing identity. To rebuild with an
already-created key, do not rerun initialization:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -Release -BuildOnly -FirmwareBundleDirectory esp/dist/firmware
```

Release mode checks key access before building, signs with v1/v2/v3, verifies the
APK, and produces `build/canorama-0.1.1.apk.sha256`. It never installs the APK
automatically, even if `-BuildOnly` is omitted. Do not install this version over
a debug build with a different signature by clearing data without preparation.

To restore an identity managed elsewhere, provide `CANORAMA_KEYSTORE`,
`CANORAMA_KEY_ALIAS`, and secrets through `CANORAMA_STORE_PASSWORD` /
`CANORAMA_KEY_PASSWORD`, or `CANORAMA_PASSWORD_FILE` encrypted for the Windows account.
A PKCS12 key uses the same password for the store and private key.
Never put these values in the repository, an issue, or a recorded command.

### Key backup

The owner still needs to make an off-PC backup. Keep a protected copy of the
PKCS12 file and store its password in a password manager or another independent
secure medium. Copying only `password.dpapi` to another machine is not a portable
backup. To transfer the password manually to the manager without displaying it
in the console, from a private Windows session:

```powershell
. ./android/app/release-signing.ps1
$configuration = Get-CanoramaSigningConfiguration
Invoke-CanoramaSigningEnvironment $configuration {
    Set-Clipboard -Value $env:CANORAMA_SIGN_STORE_PASSWORD
}
# Paste into the password manager, then clear the clipboard.
Set-Clipboard -Value ''
```

This step is not performed automatically. Verify restoration of the copy and
password before relying on this backup. Without the same key, future direct
updates of the existing package may become impossible.

## Current firmware build modes

Release builds require both C5 profiles at the exact manifest version, supplied
using `-Release -FirmwareBundleDirectory <verified-bundle>`. The hosted workflow
builds both ESPs first with `esp/build-esp.ps1 -Version <Android-version>` and
publishes their index/binaries alongside the final APK. Development builds use
`-BuildOnly` without a bundle; supplying one is an error. They retrieve firmware
from the matching GitHub tag, or from the explicitly chosen version, then cache
and verify the complete bundle before any USB update. There is no latest fallback.
See [firmware behavior](README.md#esp-firmware-sources).

Firmware selection is a GitHub-backed list, with Same version as Android as the
default. There is no automatic-update toggle: differing stable firmware versions
are aligned automatically to the selection, including older stable choices.
Development firmware on the microcontroller is protected; unknown identities are
not overwritten. USB/TCP setup only applies changes on Save; USB does not require
validating inactive TCP fields. See the current Android README for diagnostics.
