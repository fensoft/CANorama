# CANorama

## Running locally in VS Code

- **Agents window → Run Primary Task**: starts **Émulateur + simulateur CAN** (the task marked `inAgents`).
- **F5 / Run and Debug**: select **Émulateur + simulateur CAN**.
- **Terminal → Run Task**: select **Émulateur + simulateur CAN**.
- Each tool can also be started separately using its dedicated entry.

The current task label **Émulateur + simulateur CAN** means **Emulator + CAN simulator**.

F5 opens the tools in separate terminals; the primary task starts them
in parallel from a single Windows command, with logs stored in
`tools/dev-launch/` (without attaching a Java/C++ debugger).
These entries reuse the **C4_Autoradio** AVD and the existing simulator
build, and avoid restarting a detected instance. Web interface:
[CAN Workshop](http://localhost:8888/), Android TCP port **29500**.

An Android dashboard configurable through DBC files and CAN signal mappings,
with a USB/TCP connection to an ESP32/Windows gateway and optional HTTPS
synchronization with a Home Assistant backend.

## Languages

The Android application, voice commands, CAN Workshop, Home Assistant interface,
and secondary test applications support **English, French, German, Spanish and Italian**.
Automatic mode follows the system/browser language and falls back to English.
The Android selector is under **Settings → Appearance → Language**; web interfaces
provide their own language selector. Home Assistant's native configuration uses
the language selected in Home Assistant.

See [localization behavior and maintenance](LOCALIZATION.md). User-defined names,
DBC data, saved values and protocol identifiers are not translated.

The current release line is **1.2.0**, with versioned GitHub ESP firmware,
permanent C5 USB recovery, redesigned CAN settings and verified APK updates.
Android, both ESP silicon profiles and Home Assistant share this version.
It remains experimental: the release checks do not replace validation on the
target vehicle. See the [release notes](android/app/RELEASE_NOTES_1.2.0.md).

- [Android application](android/app/README.md) and [installation/build instructions](android/app/INSTALL.md).
- [Privacy and uploaded data](android/app/PRIVACY.md).
- [ESP32 and Windows CAN gateway](esp/README.md).
- [Optional Home Assistant backend](ha_addons/c4_backend/README.md).
- [MIT license for original code](LICENSE) and [third-party components/artwork](android/app/LICENSING.md).

The bundled references primarily cover PSA vehicles. A DBC configuration is
neither universal validation nor evidence of correct decoding on a particular
vehicle. Experimental hardware features must be validated on the target
hardware; they do not replace the vehicle's original instruments.

Local tools, user data, signing keys, and private work are excluded from Git.
APKs must be distributed as identified release assets, with their signature
and SHA-256 checksum, once the blocking issues have been resolved.
