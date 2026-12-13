# CANorama Android

UI labels quoted in French below identify the application's current controls.
English explanations describe their behavior; protocol identifiers and literal
commands retain their original spelling.

## Settings overview and dedicated pages

Settings has a fixed seven-entry rail: **Overview, Vehicle, Screen, Commands,
Connections, Data, System**. CAN Gateway is the public name of the gateway; USB
and Network (TCP) are transport choices, not separate product/platform names.
Search finds translated page titles and common
aliases. Each setting has one owner; contextual links open the same page.

- **Vehicle:** vehicle/DBC reference, reusable signal favorites and learning.
- **Screen:** language/appearance, dashboard pages/widgets and overlays.
- **Commands:** key/signal automations, searchable voice commands, separate
  voice/navigation preferences, and the Android-managed gateway plugin catalogue.
- **Connections:** CAN Gateway over USB/network, read-only gateway information, Home
  Assistant pairing/sync and optional Android sources.
- **Data:** separate save/restore pages for display configuration, and distinct
  active DBC, CAN CSV and autonomous ESP ZIP exports. Cached ESP archives can be
  exported offline; an empty archive collection disables that export.
- **System:** Android/CAN Gateway updates, permissions, startup/apps, diagnostics and
  maintenance, and About. Zlink opens its Android application settings; YLog
  cleanup and KEY actions remain explicit maintenance operations.

Overview and status polling update existing views, without rebuilding the page.
Navigation/recreation retain per-page scroll, cursor, focus and unsaved drafts.
The firmware version list returns to firmware first, then to the update center.
Long HA sync status has a stable, explicitly refreshed detail page. Opening ESP
information/diagnostics does not prepare firmware or restart USB ownership.

The update center retains all existing version/development/signature guards.
The Android leaf reports checking, availability, verified readiness and signature
incompatibility; installation still requires an explicit action and Android
confirmation. Firmware has no automatic-update checkbox and defaults to the
Android version. Display backups never silently include connection credentials,
DBC selection or CAN/KEY associations.

Emulator regressions: `tests/run-settings-hub-tests.ps1` (optional
`-FontScale 1.3`), existing sidebar/KEY UI tests and native locale UI tests. The
hub suite covers canonical routes, no firmware preparation-on-view, drafts,
recreation, external-settings return, Back, APK states/detachment, search and
five-language geometry. It refuses physical devices and invokes no flash/KEY
output/plugin/cleanup actions.

Connection contains USB/TCP tabs, mode-specific labelled fields and Apply. Only
Apply changes stored connection settings. Captures/ZIP export and KEY testing live
only in Diagnostics. The version list reads GitHub; unavailable stable releases
remain visible disabled with a reason. The default continues following Android.

Regression: `tests/run-can-settings-layout-tests.ps1 -Device <target>` exercises
detached views, navigation/back, draft and saved-instance restoration, cursor,
font scaling, fixed diagnostics rows and disabled choices without CAN actions.

## ESP firmware sources and automatic alignment

Release APKs include both C5 silicon profiles at the Android version. The workflow
finishes both ESP builds and verifies the bundle before building/signing the APK.
The exact index and binaries are also published as GitHub release assets.
Development APKs embed no firmware, including when reusing release staging.

The version picker reads GitHub Releases. Only stable, non-draft releases with
`firmware-index.json`, `c5-v0.1.bin` and `c5-v1.x.bin` from the exact project/tag are
selectable. The default is Same version as Android. There is no free-form version
input or fallback to latest. Loading, empty, offline/error and retry states remain
explicit. Missing legacy release assets do not make a release installable.

There is no automatic-update checkbox. A connected microcontroller running a
**different stable version** is automatically aligned to the selected version,
including a deliberately selected older stable version. Equal versions are left
alone even if the ELF differs. Development identifiers (git-describe, `-dirty`,
`-dev`, or a Git hash) are preserved; unknown versions fail closed. The ROM flasher
independently rejects development firmware before any erase, including retry paths.

Before interrupting CAN, the complete bundle is downloaded, validated and cached
in app-private storage. Cache reads recheck size/hash, version and image identity.
Chip revision, security, partition, device identity and cancellation checks remain.
Embedded release firmware works offline; other choices use that exact GitHub tag.

Checks: `tests/run-firmware-source-tests.ps1` (repository/catalog/USB validation),
`tests/run-c5-update-tests.ps1`, `tests/C5FlashTests.ps1`,
`tests/run-release-workflow-tests.ps1` and `tests/run-firmware-mode-tests.ps1`.
`tests/run-can-settings-layout-tests.ps1 -Device <target>` measures detached views
without invoking CAN/firmware actions or modifying preferences.
`tests/run-firmware-apk-tests.ps1` builds test-only release/dev APKs with synthetic
images and a throwaway key, verifies their assets, and never deploys/flashes them.

## CAN Gateway plugins

**Réglages → Commandes → Plugins de la passerelle** (Settings → Commands →
Gateway plugins) displays Android-supplied plugins, with **CDCEmu** first.
**Installer** (Install) transfers and loads an absent plugin without starting it;
it is available even when CAN transmission is unavailable. **Lancer** (Run) is
separate and only available for an installed plugin when transmission is allowed.
**Arrêter** (Stop) removes its LittleFS file and
unloads its gateway runtime; an installed-but-idle plugin also has an explicit
removal action. The Android source definition is retained for a later installation.
Status distinguishes checking, installed, running, removal pending and confirmed
removal. Read-only CAN blocks Run with an explanation, never a listen-only bypass.
Log viewing is unavailable after unloading. No JSON editing/import or manual
synchronization is introduced. Definitions are listed in
[assets/plugins/index.json](assets/plugins/index.json); the CDC profile is in
[assets/plugins/CDCEmu.jsonc](assets/plugins/CDCEmu.jsonc).

At each compatible connection, nonremoved Android catalogue entries remain
authoritative: unknown IDs are removed, and differing JSON is replaced using
SHA-256 and block transfer. Explicit removal intent is durable and never silently
reinstalled on reconnect. Per-ID generations prevent older operations from
overriding newer requests; removal is confirmed only after the gateway ACK and
absence checks. Incomplete cleanup stays pending and retryable. Reconciliation
never automatically runs/rearms a plugin; Run is always explicit.
Old editable preferences are retained but no longer used. A validated update is
saved to LittleFS and stays stopped until explicitly started. Identical content
retains its execution state. Several plugins can run without Android. An
indeterminate TX failure, however, suspends all plugins on the same backend
before another attempt. The collection is limited to 16 plugins, 32 KiB of JSON
per entry, and 128 KiB overall. The log is limited to plugin events: loading,
synchronization, start/stop, condition changes, frames actually transmitted, and
errors. It is read live while the window remains open. Restarts and lost lines
are reported; times come from the ESP, not invented dates. Volatile log: 64
entries per plugin on the ESP, 200 lines in the viewer, with no flash write per event.

The engine knows nothing about CDC: it repeats bytes under masked/fresh RX
conditions. It simulates neither track changes nor playback time. The buses
(0 Comfort, 1 CD changer) and supplied profile timings need checking on the car.
The current ESP32-C5 v0.1 board remains listen-only, and its CDC channel is disabled
until its wiring is defined: TX startup is explicitly rejected even though
storage and synchronization are available.

Contract: [ESP protocol](../../esp/PROTOCOL.md). Checks:
`tests/run-esp-plugin-tests.ps1`, `tests/run-can-bridge-tests.ps1`, isolated Android
test `tests/run-esp-plugins-device-tests.ps1 -Device <cible>`, build
`build.ps1 -BuildOnly`, and gateway native/TCP tests. No flashing, LittleFS
formatting, or deployment to the actual head unit is implicit.

## Quick page switching

Double-tapping the menu bar's car icon opens dashboard pages in three columns.
The active page is highlighted; tapping a page activates it and closes the picker.
A single tap still opens the dashboard, and a long press retains Layout mode.

Widgets on previously visited pages retain their history and extrema when
switching pages. A configuration change reloads widgets to apply new sources
and dimensions.

## Parking radar: display without a dedicated command

For a **Radar de recul** (Parking radar) overlay triggered by **Marche arrière**
(Reverse), if neither a **Marche arrière** nor **Affichage radar** (Radar display)
source is configured, a known nonzero level on any of the six sensors can trigger
display. Each sensor's own sources and conversions are taken into account.
Unknown, invalid, or unavailable (`-1`) levels trigger nothing.

Without a dedicated trigger source, **Si valeur non nulle** (If nonzero) also
monitors all six sensors, not the widget's main source. The overlay remains
visible while at least one valid sensor is nonzero: the “Sur changement” (On
change) duration does not limit this display. A dedicated trigger source, if
chosen, retains its usual role.

A configured command source retains priority even when inactive or unavailable:
this fallback does not replace it. Overlay conditions, enabling, CAN connection,
explicit hide commands, and the existing delay once all levels are zero still apply.

Checks: `tests/run-dashboard-tests.ps1` and
`tests/run-portable-runtime-tests.ps1` on the emulator with the updated APK.
The optional diagnostic `adb -s emulator-5554 shell am instrument -w -e liveRadar true com.fensoft.c4.portableruntime/.PortableRuntimeInstrumentation`
observes the connection, levels, and actual overlay presence for seven seconds
without changing settings. It requires the test package to be installed.

## On-demand voice commands

The button mapped to **Assistant vocal** (Voice assistant) opens a small temporary
card, with no display or listening when idle. French Google recognition, local
actions, and editable phrases in **Réglages → Vocal** (Settings → Voice); optional
Google TTS. No wake word, volume control, or added local recognition engine.
See the [voice guide](VOICE.md) for commands, permissions, response DBC sources,
navigation destinations, and hardware validation.

## Volume and brightness: Direct / Percentage

In a **Volume** or **Luminosité** (Brightness) widget/overlay editor, open
**Valeurs → Affichage du niveau** (Values → Level display):

- **Direct** retains the decoded value and decimal places, without limiting it to 100.
- **Pourcentage** (Percentage) converts physical DBC bounds to 0–100%: for example,
  `16` in a `0–32` range becomes `50 %`. The unit and gauge follow this mode.
  Factor/offset conversions are included; a missing DBC reference or constant
  range does not produce an invented percentage.

The choice is per widget/overlay and retained in backups. Internal sources already
in % are not normalized a second time. This setting affects display only: it
neither adjusts audio nor changes Android brightness commands. Configurations
without this field remain in Direct mode. Checks: gauge-range tests (JVM and UI),
widgets, and layout backups.

## Free-form pages, templates, and removal of the Vehicle Center

The **Centre véhicule** (Vehicle Center) and its windows/tabs have been removed:
no banner, menu, catalog card, or old shortcut reopens them. Free-form pages,
configurable widgets, and individual overlays remain independent. **Historique**
(History), **Entretien** (Maintenance), **Sources / intégrations** (Sources /
integrations), and **Apparence → DARK / écran noir** (Appearance → DARK / black
screen) do not depend on a Center controller.

Before local migration, the application retains a raw archive separate from
**Annuler la dernière restauration** (Undo last restore). Removed old cards/shortcuts
are not replaced by another global screen. Other widgets retain their positions;
a personal page that becomes empty is preserved. Learned mappings targeting a
removed action are marked **Action à réaffecter** (Action to reassign). Existing
captures, trips, favorites, DBCs, fill-ups, and reminders are not deleted.
Preserving old logbooks does not promise a new dedicated interface. An old backup
containing these cards announces their removal in the import summary before confirmation.

Ready-to-copy templates are found only in **Réglages → Données →
Restaurer → Modèles** (Settings → Backup / restore → Restore → Templates).
**Tableau de bord véhicule** (Vehicle dashboard) combines **38 pages** and
**24 overlays**, all optional and available offline. Nothing is selected or
installed automatically; **Essentielles** (Essentials) selects the four summaries
**Conduite** (Driving), **Économie** (Economy), **Alertes** (Alerts), and **Confort
et stationnement** (Comfort and parking). Equipment-specific pages are identified
without assuming actual equipment presence. Active capacity is **64 pages** and
**64 overlays**; exceeding it blocks the entire operation, without partial import
or truncation of a recovered old state.

Templates use **197 graphical widgets**: dials, arcs, charts, indicators, door
and lighting silhouettes, belt buckles, climate control, and tire pressures
around a top view. Grouped information uses compact cards rather than text lists.
**Ouverte / Bouclée** (Open / Buckled) buckles remain distinct from vehicle seatbelt
reminders. Updated templates are copied again through normal restore; the
application does not automatically replace already customized pages.

**Réglages → Écran → Superpositions** (Settings → Overlay) retains only the shared generic
catalog, added instances, and Android overlay permission. Generic panels cover
doors/openings, climate, multiple values, alerts, trip, media, call, navigation,
tires, and connection. Each instance can use CAN/DBC, Android, or local sources,
with its own labels, units, conversions, and conditions. A template's prefilled
sources and interpretations remain editable per instance; optional Android
sources do not implicitly replace OEM signals.

The template provides no operational demo values or CAN commands. A definition's
presence in a DBC guarantees neither equipment nor signal transmission. A missing,
stale, or invalid value remains unknown, distinct from zero. On-change alerts
establish an initial reference without all appearing at startup; repeating an
identical value does not extend their window. Persistent conditions and unknown
sources remain distinct. Overlay copies have their own duration, priority, size,
and position; priority resolves overlapping instances without automatic RT3 grouping.

DBC overlay gauges respect physical bounds and factor/offset conversions,
including negative factors. A missing reference or constant range does not invent
a 0–100 scale. Small tiles prioritize readable two-line titles and keep their
full text accessible.

Checks: `tests/run-vehicle-dashboard-model-tests.ps1`,
`tests/run-dashboard-backup-tests.ps1`, `../../tests/run-dashboard-backup-selection-tests.ps1`,
`tests/run-portable-panels-tests.ps1`, `tests/run-portable-runtime-tests.ps1`,
`tests/run-overlay-policy-tests.ps1`, and `tests/run-overlay-relocation-ui-tests.ps1`.
UI tests remain emulator-only; vehicle validation is separate.

## ADB at startup

Notification access is configured in **Réglages → Autorisations** (Settings →
Permissions). Android observations always remain enabled within CANorama, without
an additional switch; they read no notifications until Android access is granted.
Navigation preferences remain in Sources / integrations.

In **Réglages → Autorisations**, **ADB on au démarrage** (ADB on at startup)
reenables debugging at Android startup and when CANorama opens. The option is
disabled by default. Unchecking it only removes automatic reenabling: an already
open ADB session is not disconnected. The application changes neither USB role,
TCP port, nor firmware ADB authentication.

Initial configuration is required after installation: the system permission
declared by the APK must be granted through an already authorized ADB connection
(or root, depending on firmware):

```text
adb -s <appareil> shell pm grant com.fensoft.c4 android.permission.WRITE_SECURE_SETTINGS
```

This permission normally survives restarts and data-preserving updates, not an
uninstall. Without it, enabling is refused with an explicit message. The application
does not grant itself root rights. On the examined K706, the persistent network
port is already configured as 9876; this setting restores `adb_enabled`, it does
not by itself configure a new network ADB server. Firmware that overwrites the
setting after `BOOT_COMPLETED`, or a host-only USB port, may require head-unit-specific
configuration.

Emulator tests: `tests/run-adb-startup-tests.ps1` (permission absent/granted, boot
receiver, activity launch, switch, and choice retention without disconnecting ADB).
A complete physical restart remains to be validated.

Native Android dashboard and CAN signal-mapping application. Declared minimum
Android 6. The application remains experimental; see the
[historical readiness review](RELEASE_0.1_REVIEW.md) for the original validation
scope and [current release notes](RELEASE_NOTES_1.0.0.md) for this version.

Release version: **1.0.0**, internal code **3**. Consult the
[installation and build guide](INSTALL.md), [privacy notice](PRIVACY.md), and
[licenses and provenance](LICENSING.md). Original code is under the
[MIT license](../../LICENSE); third-party components retain their own licenses.

Synchronization remains inactive until an HTTPS address and token are entered.
Previously configured values are retained on update. Android Auto Backup is
disabled. The build script offers debug mode and a separately signed release
mode (`-Release`). Captures and their pending batches can be deleted or canceled
from the logger. Automatic uploads after server configuration are retained.

## CAN search and latest values

In **CAN logger**, the search field filters captures for the selected bus by
hexadecimal/decimal ID, bytes with or without spaces, and DBC message/signal names,
ignoring case and accents. Multiple words refine the search. Raw searching remains
available without a DBC.

**Log / Dernières valeurs** (Log / Latest values) switches between the last 100
entries and the last recorded frame for each CAN ID and type (standard/extended),
without duplicates, including infrequent IDs no longer in the log. Markers remain
in the log only. This filter changes neither captures nor exports. Search and
mode switching remain usable on a paused snapshot. Both views depend on recorded
frames: start a capture to populate them. Search and mode survive activity recreation.

Checks: `tests/run-dbc-signals-tests.ps1` and, after building and installing the
current APK on the emulator, `tests/run-can-monitor-tests.ps1`.
The latter uses an isolated test database.

## Settings by category (2026-12-04)

Settings use a category bar on the left: CAN connection, Vehicle and DBC,
Appearance, Overlay, Synchronization, Permissions, and Applications. Content scrolls
independently on the right; each category retains its position, including after
an action, DBC load, or activity recreation. Buttons share the same dark style,
touch feedback, and accessible labels. Bottom shortcuts remain editable here.

Test on the emulator connected to Windows CAN:
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-settings-ui-tests.ps1`.
The test checks categories, floating KEY test without returning to the top,
per-category positions, shortcut addition/deletion, and activity recreation.

## Measurements through DBC mappings

Automatic generation of speed, RPM, engine temperature, consumption, and climate
values has been removed, as has the radar demo. At startup, measurements are
unavailable and gauges show a dash until the first mapped signal. A CAN
disconnection or DBC reference change invalidates them.

In **Association → Rechercher / Apprendre → Fonction cible** (Mapping → Search /
Learn → Target function), choose **SET Vitesse (km/h)** (Speed), **SET Régime moteur
(tr/min)** (Engine RPM), **SET Température moteur (°C)** (Engine temperature),
**SET Consommation (L/100 km)** (Consumption), **SET Consommation moyenne (L/100 km)**
(Average consumption), or **SET Climatisation (°C)** (Climate).
Decoded physical values are passed without implicit unit conversion.
**SET Contact** (Ignition), **SET Marche arrière** (Reverse), and **SET Défaut
moteur** (Engine fault) interpret zero as false and any nonzero value as true.
Volume, brightness, and six radar bar-level targets remain available.

Mapped average consumption directly feeds its gauge. Otherwise, it is calculated
from the trip when speed and consumption are known. A trip starts after active
ignition and RPM above 500 are received. Integration waits for speed and
consumption; unknown ignition after disconnection is not equivalent to a received
ignition-off state.

## External CAN connection (2026-12-03)

In Réglages → Liaison CAN ESP / Windows (Settings → ESP / Windows CAN connection),
choose TCP (Windows IP address, default port 29500) or native ESP32-C5 USB. The
USB selector lists only Espressif Serial/JTAG CDC-ACM devices (303A:1001), not
CH340/CP210x adapters. Connect in USB/OTG host mode, accept Android permission,
then Connect. The connection belongs to the foreground service and continues
when the activity closes. Disconnect closes the session; a desired connection
reconnects with delays from 1 to 30 seconds, pings every 5 seconds, and silence
detection after 15 seconds. Firmware resets the four KEY outputs to zero when
the connection closes. **Tester les sorties KEY** (Test KEY outputs) opens a movable
floating panel (Android overlay permission required). Checking KEY 1 through 4
tests an output or combination: **Tester** (Test) starts the **3–2–1** countdown,
then a **0.5-second** pulse. The gateway ensures release independently of Android
acknowledgment timing. The panel remains visible above other applications.
Touching again during the countdown cancels it; closing the panel or changing
connection cancels an unsent test. **Libérer les KEY** (Release KEYs) explicitly
requests mask zero. Canceled or expired tasks are checked inside the write lock
and cannot run later or on a new session. This temporary panel is not saved.

ESP firmware / Windows server must advertise **`key_pulse: true`**. An old version
is reported without falling back to held outputs: update the gateway for timed
testing. Manual `keys` commands remain available for other uses. An already held
mask or ongoing pulse must be released before a new test.

Local Android CAN generation has been removed. Only before the handshake, USB
ROM banners are ignored; hello is retried without reopening the port during
startup (15-second limit). Vehicle measurements come from DBC mappings. ESP status
reflects transport. The Android web interface and HTTP server have been removed:
the application opens no port 8888. Frame composition and transmission from a web
interface are handled on ESP / Windows. Android USB/TCP CAN and HTTPS
synchronization are retained.

The boot/sequence cursor is persisted after consumption, before the received
acknowledgment. Reconnections deduplicate and catch up from the available buffer;
gaps are reported. Dates come from the source anchor received before catch-up.
Historical frames enter the logger (if capturing) and decoder with their estimated
original date; they do not change live values or trigger mappings, learning, or
overlays. Unacknowledged send/keys commands are never resent automatically.
Each command (including delayed KEY clicks) and DBC transaction retains its
original session token: reconnection invalidates them. Writes are serialized
per session and bounded to five seconds; Disconnect closes the connection without
waiting for the write lock.

At each USB/TCP connection, the handshake compares the SHA-256 of the UTF-8 DBC
content selected on Android with that announced by ESP / Windows. **Same hash:
no transfer. Source DBC missing or different: automatic upload of Android's DBC**,
in 768-byte gzip blocks. Android is now authoritative at connection: it no longer
automatically downloads a different server DBC. “Publier la DBC” (Publish DBC) has
been removed from settings; synchronization status remains visible in CAN
connection. To send a selection changed during an open connection, reconnect it.

The remembered reference is loaded even without an open activity; uploading waits
for this load and an already accepted local selection. A missing/corrupt reference
is reported, never silently replaced by the default DBC. Comparison and upload
use the same immutable snapshot. SHA covers decompressed bytes, not the gzip
header. The archive is limited to 1 MiB, content to 2 MiB; gzip CRC, size, and hash
are checked before atomic activation at the source. Interruption preserves the
previous reference; reconnection rechecks the hash, including when a commit
acknowledgment was lost. CAN and KEY commands continue during transfer, without
replaying an old command on a new session.

Build without installation:
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly`.
Hardware-independent JVM test:
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-can-bridge-tests.ps1`.

### Standalone ESP archives

On power alone, updated firmware records frames to LittleFS as per-minute gzip
files. Detecting a USB host (PC/head unit), even without an active reader,
immediately returns it to normal RAM/transfer mode.

After connecting, the app automatically retrieves archives in the background,
checks size/SHA-256/gzip integrity, and makes its local copy durable before
allowing deletion on the ESP. Interruption preserves remote archives; reconnection
reuses already verified local copies. The transport panel offers **Exporter les
archives autonomes gzip (ZIP)** (Export standalone gzip archives (ZIP)).
This ZIP preserves original JSONL gzip files: boot, sequences, and source timestamps.
It is separate from CAN-session CSV; no action is replayed, and calendar dates
for previous boots are not invented.

Device-free test:
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-can-capture-tests.ps1`.
Isolated TCP tests and startup without activity, without publishing to the real ESP:
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-can-dbc-sync-tests.ps1`.
Compilation does not validate real USB wiring or board GPIOs.

## Backgrounds and transparency

In **Réglages → Arrière-plan → Changer le fond** (Settings → Background → Change
background), tap a thumbnail. The catalog contains **31 backgrounds**: the six
initial ones (Carbone, Bleu nuit, Lignes turquoise, Topographie, Métal brossé,
Horizon), plus Obsidienne, Ardoise, Nid d’abeille, Carbone rouge, Bleu électrique,
Maillage cuivre, Graphite diagonal, Circuit ambre, Vagues émeraude, Aurore boréale,
Forêt brumeuse, Dunes noires, Horizon pourpre, Océan abyssal, and Nébuleuse, along
with ten light variants: Perle satinée, Aluminium brossé, Marbre ivoire, Bleu
glacier, Lin naturel, Vagues champagne, Dunes blanches, Brume alpine, Lignes sauge,
and Porcelaine hexagonale. These are the literal catalog names. The grid scrolls
with three columns in landscape and two in portrait, including the final
incomplete row. The choice immediately applies to all main-activity screens
and persists after closing. Bleu nuit is the initial choice. Cards and buttons
are slightly transparent (82% opacity), icons 90%, and the shortcut bar 63%.
Text and measurements remain opaque. CVBS input retains its video display.

Visuals are individually generated with ImageGen in HD (at least 1600 px wide)
in [HD backgrounds](assets/backgrounds/), no longer enlarged from thumbnails
in the [old contact sheet](assets/backgrounds/backgrounds-atlas.png).
Rendering center-crops without distortion, then downsizes in filtered steps
to the actual view size. Thumbnails are decoded with subsampling and each view
retains only its resized image. The radar car retains its transparent HD source
(1402 × 1122 px); cutout and rotation are prepared once, then downsizing is
recomputed only when radar size changes. Final drawing is pixel-for-pixel,
without new interpolation on every refresh.

## Favorite signals and DBC mappings

**Réglages → Signaux favoris** (Settings → Favorite signals) centralizes reusable
signals: **Apprendre · exactement 5 réceptions** (Learn · exactly 5 receptions)
retains five-press detection; **Ajouter depuis la DBC** (Add from DBC) allows
searching by identifier, message, or name, with bus selection. Each favorite gets
a custom name and can be renamed or removed by tapping its row. Its current value
is displayed if available. Removing a favorite deletes no existing mapping or
widget. Identity includes DBC, bus, and signal, never its latest received value.
Favorites from another DBC are retained and marked unavailable.

In **Réglages → Association** (Settings → Mapping), **＋ Association** opens the
favorite picker. Mapping is no longer a main-menu destination. Old links open
this settings section; existing commands are retained. The Instant measurements
page and its old shortcuts are removed. Measurements remain available in widgets.
The CAN analyzer uses a more compact font (13 sp for frames), without changing
decoding. Old **Rechercher** (Search) and **Apprendre** (Learn) buttons have moved
to settings. The picker shared by mappings, widgets, composite inputs, and
overlays shows **Tous / Récents / Favoris** (All / Recent / Favorites) to the
right of the bus, defaulting to **Favoris** even without CAN reception. **Tous**
shows the entire DBC; **Récents** shows signals received in the current CAN session
on the selected bus. Search and selection survive filter or bus changes.
Custom names are searchable too.

The source button directly opens the DBC without an intermediate menu. **Aucune**
(None) at the bottom removes the source without selecting a signal. Selection
returns directly to the widget/overlay editor; **Valeurs** (Values) groups precision,
unit, and conversions (factor, offset, and signal min/max). These settings belong
to the draft and are validated when saving the widget, not in another window.
Old vehicle/radar shortcuts and mapping reuse are no longer offered as sources.
Already saved sources continue working and remain configurable. After the mapping
name, the editor allows filter and target selection.

The list uses **checkboxes**, preserved across searches and bus changes. Checking
one signal creates a simple mapping; checking one or more creates an **all inputs
zero function**, without a six-input limit. Configure its name, **X** if all physical
values are zero, **Y** if at least one is nonzero, and a SET target. Unknown inputs
are not zero: no output before all signals are received. Each input's latest value
is retained until disconnection or DBC change. All signals from one frame update
together before evaluation, once per function per relevant frame. SET Volume
remains strictly display-only. Functions expand, can be edited (name, X, Y, target),
and deleted from Mapping; to change their signals, recreate a function with the
desired selection. Each addition is independent: several mappings can use the
same signal with different filters (for example show on 1, hide on 0).

**Apprendre** in favorites retains observation-based learning. It opens a dedicated
DBC, decoding, and observation screen without asking for a name. The main screen
retains only saved mappings. Each mapping occupies one compact row (name and
target), with pencil and trash icons on the right. Description is hidden by default:
tapping expands it immediately below across the full width; tapping again collapses
it. Several mappings can stay open. Deletion retains confirmation and icons remain
independent of expansion. Press the button to recognize five times: candidates
are analyzed and refreshed **automatically every two seconds**. Search and check
signals to keep, tap **Ajouter aux favoris (N)** (Add to favorites (N)), then name
each signal. No action is created or target requested at this stage. **DBC et
décodage** (DBC and decoding) opens full details. Old **SET · marqueur simulé**
(SET · simulated marker) remains compatible; new **SET Volume** and **SET Luminosité**
(Brightness) pass the decoded value to the chosen setting.

The Learn screen offers a numeric filter separate from search: all values, =,
≠, <, ≤, >, ≥, or inclusive range. It compares physical values after DBC factor
and offset, without comparison rounding, including 64-bit values. This filter
changes display only, without clearing checkmarks or counts.

A mapping's pencil and import open the same editor: decoded-value filter and
target function. Switching to **SET Volume** or **SET Luminosité** defaults to all
values; a threshold or range can still be added. Each new value from the same
signal and DBC passing this filter is directly passed as a percentage, rounded
and clamped to 0–100. There is no automatic DBC-scale conversion: a signal from
0 to 30 directly sends 0 to 30%.
**Head-unit audio volume must remain at 100%: it is managed by the car's amplifier.
SET Volume only remembers and displays the decoded value.** The application
calls neither Android audio settings nor MCU volume commands. MODIFY_AUDIO_SETTINGS
permission is no longer requested. VOL +/− commands also remain updates of the
displayed value. SET Luminosité uses the system setting with its usual permission.

**Parking · afficher** (Parking · show) and **Parking · cacher** (Parking · hide)
control the existing parking radar. Hide takes priority over reverse and demo;
Show opens it without reverse. The override remains in memory for the service's
lifetime. Overlay permission and connection states remain necessary.
The six **SET Parking avant/arrière gauche/centre/droite** targets (front/rear,
left/center/right) use **bars**, not centimeters. The associated DBC signal's
min/max bounds define its scale: minimum = zero bars, maximum = all bars.
For example, 0…7: value 3 = **three of seven segments**, value 7 = seven lit
segments. Each sensor retains its own capacity; unlit segments remain visible
in grey. The radar displays no label or counter: spaced segments follow rounded
bumper corners, with aligned rows across left, center, and right sectors.
Colors progress from green to yellow then red according to fill, without fixed
distance thresholds. Out-of-range/noninteger values and invalid bounds remain
unavailable (dash). A scale must contain 1 to 64 integer bars to be usable on
the overlay. A DBC change or disconnection invalidates old values and scales.
Existing mapping identifiers do not change. A multi-input radar function derives
its range from its two configured outputs rather than an arbitrarily selected input.

The radar can be dragged. On release, it snaps to center axes if nearby (up to
about 24 dp, reduced on small screens). Its relative position is retained after
popup closure/reappearance and service restart, and adapts to size/orientation
changes. Movement stays within screen bounds; touches outside the radar still
reach the underlying application. Canceling a gesture does not replace the saved
position. Automatic hiding when all six values are zero waits for interaction
to finish before resuming its delay.

Candidates are signal / raw-value pairs received exactly five times during
observation, using the DBC from session start. Other bytes may change without
preventing recognition. Four or six receptions are excluded. This counts
receptions, not state changes or detected presses: periodic or constant values
can also be candidates. Counting remains cumulative during the session; periodic
analysis does not reset it. Checkmarks and search remain stable. A checked signal
retains its snapshot even if a sixth reception removes it from current candidates.
Adding to favorites stops observation. Each favorite is saved after its name is
validated; cancellation preserves other unimported selections. Several selected
values of the same signal on the same bus create only one favorite.
A mapping remembers bus, DBC reference, signal, filter, and target. An old mapping
retains exact raw-value triggering until reconfigured; new rules follow decoded
values allowed by their filter, independently of the learning sample. Another DBC
reference does not trigger this mapping. Old raw-frame mappings are retained.

Actions are suspended during learning. Canceling, changing screens, or leaving
the activity cancels observation. More than 16,384 distinct pairs invalidate
the session rather than offering partial results.

DBC decoding, learning, and mappings use frames received through the ESP / Windows
CAN connection. Learning works without logger capture.

Check:
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-dbc-signals-tests.ps1`.
Filters and SET functions are also checked by
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-association-rules-tests.ps1`.
Variable-input-count (1, 2, 5, 6, 9) functions and boolean outputs are checked by
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-six-input-tests.ps1`.

## Vehicle selection and offline DBC generation

In **Réglages → Véhicule et DBC → Choisir mon véhicule** (Settings → Vehicle and
DBC → Choose my vehicle), search for the model and select its version. For C4 I
2004–2011, choose **citroen C4 I · c4** (PSA-RE B5 entry). The `LS.CONF` bus DBC
is generated in Java within the application, cached, and retained after restart.
**Utiliser la DBC confort embarquée** (Use bundled comfort DBC) returns to the
previously prepared comfort reference. **Exporter la DBC sélectionnée** (Export
selected DBC) saves the file through Android's document picker.

The [complete PSA-RE repository](assets/psa-re.zip) is bundled as a source ZIP
archive without Git history, at revision `67f7581e7622410efdbb29c7eda3b86982b9b450`.
The [manifest](assets/psa-re-provenance.json) retains asset and SnakeYAML 2.7 hashes
(Apache 2.0 license in [libs](libs/)). No network connection is needed to list
vehicles or generate their DBCs.

The catalog offers the 77 versions with `LS.CONF` in this revision.

Each generated (or cached) vehicle DBC also enters a persistent SQLite queue and
is automatically sent to the backend, resuming after network loss or restart.
The trips HTTPS address and token are reused; the receiving path is
`/api/c4_vts/dbcs`. Upload status appears below the vehicle in settings, with a
retry button. Backend 0.5.0 and HA integration 0.4.0 are required; see the
[update instructions](../../ha_addons/c4_backend/DOCS.md).
The viewer offers received DBCs for dumps on the same bus, without duplicates
or overwriting edits made in the web editor.

The [converter](src/com/fensoft/c4/PsaDbcConverter.java) resolves architecture,
inheritance, and bus frame files. It retains Motorola/Intel positions, sign,
factors, enumerations, and periods. Ambiguous identifiers are excluded with a
warning visible in **Détails de la référence** (Reference details). B5/c4 produces
298 frames and 2,745 signals. ISO-TP frames remain raw transports; YAML variants
not representable in DBC remain in the archive.

The logger decodes signal values, units, and labels from the selected reference
at both capture points. Unknown frames remain raw. Historical labels Confort
(Comfort) and Chargeur CD (CD changer) identify two access points to the same
logical comfort CAN network; they are not two independent networks.
An ESP / Windows source can still supply synthetic frames: matching IDs does
not validate their meaning on an actual vehicle. The DBC enables no CAN transmission.

Local verification:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-dbc-tests.ps1 -AllVehicles
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly
```

After generating all vehicles, `python android/app/tests/verify-dbc-exports.py`
independently checks outputs with cantools 45.3.0 and compares every B5 signal
to the pinned Python reference.

`-BuildOnly` builds and signs the APK without deployment. Without it, the script
installs and launches the application in `emulator-5554` by default.
`C4_DEVICE` explicitly selects another target.

## HAOS backend — December 2, 2026 update

The Android service now has a completed-trip SQLite queue and HTTPS uploading
with a Bearer token and idempotency key. The matching backend is in
[ha_addons/c4_backend](../../ha_addons/c4_backend/README.md); see
[its Android configuration](../../ha_addons/c4_backend/DOCS.md#android-settings).
The logger's disk button now saves new entries and triggers their HTTPS upload
to `/api/c4_vts/captures`. Capture can continue; the SQLite queue retries pending
batches and acknowledges them only after server confirmation. The backend lists
them directly in CAN Dumps and applies the saved active DBC for their bus.
CSV export remains optional and separate. Android measurements follow DBC
mappings; their actual or simulated origin depends on the connected ESP / Windows
CAN source.

The head-unit interface uses native Android components. The application no longer
hosts a web page or local HTTP server. Old web simulator files and the reference
image are retained in the sources but excluded from the APK. Trips and captures
persist in SQLite; the CAN connection and overlays belong to the foreground service.

**SET Parking affichage** (SET Parking display) is boolean: **Faux · masquer**
(False · hide) and **Vrai · afficher** (True · show) outputs. Boolean DBC signals
are offered alongside others. Six radar sensors at zero bars for two seconds
automatically hide the popup.

## Twenty visual themes (2026-12-05)

In **Réglages → Apparence → Choisir un thème** (Settings → Appearance → Choose a
theme), twenty thumbnails present palettes on an identical widget: OEM Ambre,
Carbone Sport, Bleu Nuit, OLED Minimal, GT Rouge, Rallye, Endurance, Cockpit
Aviation, Électrique Cyan, Émeraude, Métal Brossé, Titane Premium, Ivoire Classique,
LCD Rétro, Synthwave, Cyberpunk, Topographie, Horizon, Plein Jour, and Nuit Rouge.
These are the actual catalog names.

Selection immediately applies the background, cards, text, controls, shortcuts,
and gauge colors, then persists after closing. Type and presentation are now
chosen **per widget** from the home screen. Old global settings are retained for
compatibility but do not override individual configuration. Choosing another theme
preserves layout and widgets. Unknown measurements remain unavailable, with no
fake needle or progress. Alerts and CVBS video retain their behavior.

**Style d’origine** (Original style) restores the former presentation. Existing
installations retain it until a theme is chosen. **Changer le fond** (Change
background) still selects one of the six HD backgrounds independently of the
palette; subsequently choosing a theme restores its own background. Android
system windows and standard dialogs retain their Android style.

Catalog and contrast validation:
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-theme-tests.ps1`.
Browsing all twenty thumbnails and persistence on the emulator:
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-theme-ui-tests.ps1`.
The latter requires the current APK already installed with the project's debug
key and an emulator reserved for testing; it restores initial theme preferences.

Widget scale and format validation:
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-widget-tests.ps1`.
The old global-selection flow is replaced by the modular dashboard test below.

## 8 × 5 home screen and individual overlays (2026-12-05)

The home screen uses exactly **8 columns and 5 rows** in the available space above
shortcuts, without a title banner. Enable **Réglages → Apparence → Mode Disposition**
(Settings → Appearance → Layout mode), or hold the menu bar (long-pressing any of
its icons also enables this mode). **＋** then appears in the bottom bar, offering
**Ajouter une icône** (Add icon) or **Ajouter un widget** (Add widget). The latter
opens a catalog of **36 templates**. Outside Layout mode, ＋ stays hidden.
Only in Layout mode, tapping a widget opens configuration; directly dragging it
moves it in the grid. This mode reveals cells; width, height, column, and row can
also be adjusted in the editor. Overlaps and out-of-grid placement are rejected
without losing previous configuration. No preliminary long press is needed: the
widget follows the finger, highlights target cells according to availability,
and snaps to the grid on release. Occupied placement or a canceled gesture
restores the original position. The mode stays active across navigation and
activity recreation. To exit, use settings, hold the menu-bar background, or
hold ＋. Outside this mode, measurements are read-only: no configuration,
addition, deletion, or movement. Shortcut widgets still open their screens normally.

Templates include numbers, dial, arc, segments, horizontal/vertical bars,
five-minute history, indicator, conditional text, min/max, speed, RPM, temperature,
consumption, climate, ignition, reverse, engine fault, radar, volume, brightness,
clock, date, trip information, connection and CAN bus, alerts, and
logger/settings/camera/history shortcuts. Each instance has its own title, unit,
style, color, scale, decimals, and threshold. Min/max and history belong to the
current view.

The widget editor has a **live preview** and four tabs: **Signaux** (Signals:
source selection), **Valeurs** (Values: precision, unit, conversions), **Apparence**
(Appearance: presentation, colors, gauge scale, text), **Disposition** (Layout:
page, size, interactive grid). Title and enabling remain in the header.
In Layout, sections follow **Tailles prédéfinies** (Preset sizes), **Taille du
widget** (Widget size: custom width/height), **Page du widget** (Widget page), then
**Emplacement sur la grille** (Grid placement). Presets 1×1, 2×1, 2×2, 4×2, 2×3,
and 8×5 change dimensions only; page and position stay unchanged. The preset
matching current dimensions is highlighted without preventing intermediate sizes.
In landscape, preview stays on the left; in portrait, it sits above settings and
hides when the keyboard needs room. **Position précise** (Precise position) shows
numeric coordinates if needed. **Annuler** (Cancel), **Enregistrer** (Save), and
deletion remain accessible in the window footer; no draft change persists before
Save. Errors appear within the window without closing it. Explicit colors also
apply to large numbers and clock, independently of the theme.

**Source de la valeur** (Value source) directly selects a DBC signal, its bus,
factor, and offset, or reuses an internal measurement / existing mapping. A DBC
source belongs to its reference: it becomes unavailable after DBC change or
disconnection. Specialized vehicle widgets (speed, RPM, ignition, consumption…)
also feed internal measurements and trips. If several instances target one
internal measurement, the first enabled instance with a DBC source owns it;
their individual displays remain independent. Title, color, or layout changes
do not invalidate trip measurements.

**Réglages → Écran → Superpositions → Ajouter un overlay** (Settings → Overlay → Add overlay)
offers **32 templates**, ordered parking radar, volume, brightness, then
instruments, alerts, and information. Each overlay is configured, enabled, and
deleted independently: signal, style, nine anchor positions, 50–200% size,
always-on, on-change, nonzero, above/below-threshold, or reverse triggering.
On-change duration is adjustable from 1 to 120 seconds.
A separate trigger source is optional. Windows are movable and their positions
are remembered; **Aperçu 5 s** (5 s preview) uses available values without demo
signals. Android must allow overlays.

Adding uses a **card catalog with thumbnails** and accent-insensitive search.
Radar, volume, and brightness remain first. The widget catalog uses the same
presentation. The overlay editor shares widgets' live preview and fixed footer,
with **Signaux**, **Valeurs**, **Apparence**, **Disposition**, **Déclenchement**
(Signals, Values, Appearance, Layout, Trigger) tabs. Layout groups nine anchors
and 50–200% size. Trigger groups condition, duration, threshold, and optional
source; that source's conversion is configured in Values. Fields irrelevant to
the chosen trigger are hidden without erasing configuration. Neither catalog nor
editor preview creates a floating window, and **Annuler** (Cancel) does not modify
saved overlays. Overlays appear **one per row**, regardless of orientation, in
both catalog and configured-overlay list. The latter uses compact rows: enabling
switch, name/trigger, and preview button; tapping the row opens configuration.
The widget catalog retains its card grid.

The radar retains six sensors, their DBC scales, and hiding after two seconds
when all six known sensors are zero; an ongoing drag suspends that delay. Its
sensors, reverse, and display signal are configured in its editor. Volume remains
strictly display-only; a brightness source can control Android with the corresponding
permission.

On first opening with a loaded DBC, that reference's simple **unfiltered** display
mappings transfer to corresponding widgets or overlays if space permits, without
overwriting an already customized source. They disappear from the command list
and no longer run as global rules; originals remain archived in preferences to
preserve data. Multi-input functions, filters, and commands remain in **Association**
(Mapping). A new installation starts empty; an existing installation retains an
initial dashboard and the three historical overlays.

Checks:

- `tests/run-dashboard-tests.ps1`: placement/collisions, transformations, DBC
  references, source priority, and timed triggers.
- `tests/run-dashboard-ui-tests.ps1`: test-reserved emulator with overlay permission
  and current APK installed; actual DBC signal selection, addition/editing/cancellation/
  deletion, persistence after recreation, isolated migration, attachment/removal
  of real Android windows, and rendering all 36 templates. Restores initial
  dashboard preferences. Screenshots in the application's external directory
  `dashboard-previews/`.

## Backups, restore, and templates

In **Réglages → Données** (Settings → Backup / restore),
**Sauvegarder** (Back up) asks which sections to include: pages with their widgets,
overlays, favorite signals. The document is frozen before choosing **Fichier local**
(Local file), **Cloud**, or **Cloud et fichier local** (Cloud and local file),
including if Android recreates the activity during the system picker.

**Restaurer → Fichier local / Cloud / Modèles** (Restore → Local file / Cloud /
Templates) uses a common flow:

1. Individually choose pages and overlays, and optionally favorites. Nothing is
   preselected, even for a single-page file. Search preserves hidden selections;
   families and **Essentielles** (Essentials) are explicit shortcuts. A page is
   copied with all its widgets.
2. Choose **Tout remplacer** (Replace all) or **Ajouter (append)** (Add), with no
   default mode. The same mode applies to actually selected pages, overlays,
   and favorites.
3. Review the summary: source, pages/widgets, retained or removed items, renamed
   duplicates, obsolete old cards, DBC compatibility, and final totals.
4. Confirm **Restaurer** (Restore). Canceling any step changes neither layout nor DBC.

**Layout mode** protects restore and its undo. **Activer le mode Disposition**
(Enable Layout mode) in this category unlocks it without restoring anything.
Backup remains available outside editing mode.

In replace mode, all current pages are replaced only if pages were selected;
the first imported one opens. Unselected overlays and favorites are strictly
preserved. An explicitly empty section can clear current overlays only after
selection and a summary explicitly stating this effect.

In append mode, selected pages follow current pages without merging by name.
They receive new identifiers; duplicates get **(2)**, **(3)**… suffixes announced
before confirmation. Selected overlays are added as independent copies; favorites
merge by reference/bus/signal, keeping local names. The current page stays open;
**Ouvrir les pages ajoutées** (Open added pages) is offered after success. Adding
the same template twice preserves two independent copies.

`CANorama.dashboard` **version 3** also imports versions 1 and 2. It preserves
the **8 × 5** grid, sources/conversions/interpretations, per-instance settings,
and normalized floating positions. Identifiers, page references, collisions,
numbers, and limits are validated before any write: **64 active pages**,
**40 widgets per page**, **64 overlays**, **32 MiB UTF-8**. A recovered local
configuration beyond capacity is not truncated; its previous state can be
recovered through **Annuler la dernière restauration** (Undo last restore),
including the selected page. Saving is atomic; failure leaves no half-restored
state and preserves the previous state.

This restore concerns display only. It changes neither CAN/KEY mappings, active
DBC, tokens, integrations, captures, trips, logbooks, theme, nor global background.
Unrelated sections in a global file are not applied. Required references are
computed from the actual selection. An incompatible DBC is never automatically
selected or remapped: pages can be prepared offline with unavailable sources.

### Bundled catalog

[Vehicle dashboard](assets/dashboard-presets/vehicle-dashboard.json) offers
38 everyday-use pages and 24 optional overlays, without a hidden technical
catalog. The four summaries and equipment variants belong to this same library.
Old files remain readable for compatibility; no separate Profils C4 I / Profils
RT3 (C4 I profiles / RT3 profiles) button bypasses shared selection.

The technical reference is **Citroën C4 I, B5/c4, AEE2004.full, bus LS.CONF**, from
bundled PSA-RE revision `67f7581e7622410efdbb29c7eda3b86982b9b450` (not B5/picasso),
SHA-256 `8373def19c1855eb7d0b5f1c49a6d06083f41c60ce832508232c34b196e0d1cf`.
Expected mappings are versioned in the
[template definition](../scripts/vehicle-model-definition.json). Conversions,
guards, and triggers are built by the
[generator](../scripts/generate-vehicle-model.mjs), without depending on local notes.
After generating the canonical DBC with `tests/run-c4-dashboard-presets-tests.ps1`,
run `node android/scripts/generate-vehicle-model.mjs` from the root to reproduce
the bundled asset; another DBC path can be passed as an argument. Climate setpoints,
tire pressures, and navigation distances are interpreted, not displayed as raw
codes. A candidate definition is not vehicle validation; no transmission or
command is added.

Checks: `tests/run-dashboard-backup-tests.ps1` (SAF, selection, templates,
cancellation, undo, actual positions), `../../tests/run-dashboard-backup-selection-tests.ps1`
(fine-grained selection, references, identifiers, capacity, and round-trip of 64
complete pages exceeding 2 MiB), `tests/run-dashboard-cloud-ui-tests.ps1`, and
`tests/run-vehicle-dashboard-model-tests.ps1` (exact DBC, 38 pages, 24 overlays,
conversions, triggers). These are software/emulator checks, not vehicle acceptance tests.

# HA pairing without copying a token

In **Réglages → Connexions → Home Assistant → Configurer la connexion Home Assistant**
(Settings → Synchronization · HA → Configure Home Assistant connection), enter
the server and device name, then **Générer un token et demander l’accès** (Generate
a token and request access). Keep the window open and accept the request in HA's
C4 application. The token is generated with SecureRandom and saved on Android
only after acceptance is confirmed. The accepted HA account remains on disk;
only the last ten requests remain in RAM (expire after ten minutes). Manual
configuration with an existing token remains available. This feature requires
backend 0.6.0 and an HA restart after installing its relay.

**Synchronisation · HA** groups the connection to Home Assistant's C4 VTS
integration and CAN/DBC upload status. **Réessayer** (Retry) appears only after
an attempt leaves failed uploads; it disappears during retry and after success.
Automatic retries remain active every 30 seconds. **Options avancées** (Advanced
options) contains pending CAN upload cancellation. Cancellation preserves local
captures; subsequent recordings continue uploading automatically. The logger
retains capture and local-deletion actions, without HA upload settings.

### Dashboard pages

The home screen can contain up to **64 pages**, each with its independent
**8 × 5** grid. Bottom tabs select a page; outside Layout mode, a horizontal
swipe within the grid switches to the neighboring page. The last open page is
retained on restart. No header is added.

In **Layout mode**:

- **+ → Ajouter une page** (Add page) creates and selects an empty page.
- **•••** beside tabs adds, renames, reorders, or deletes the current page.
  Deletion requires confirmation and removes its widgets; the last page cannot
  be deleted.
- **Configurer le widget → Disposition → Page du widget** (Configure widget →
  Layout → Widget page) moves the widget to another page. Collisions are checked
  only at the destination.
- **Réglages → Écran → Pages et widgets → Gérer les pages du dashboard** (Settings → Appearance →
  Manage dashboard pages) enables this mode and opens management. Widget-drag
  gestures retain priority during editing.

Only the displayed page creates and refreshes its views; restoring a catalog
does not create all its pages in the background. Overlays remain global and
explicit. **Version 3** JSON backup includes every page, order, names, open page,
all widgets, and overlays with positions. Restore opens the first replaced page
or retains the current page when appending; undo restores the previous state.
Version 1 files without pages remain importable as an “Accueil” (Home) page;
old multipage versions retain their structure.

### Missing-page recovery

If old local state references a page absent from the page list, the application
recovers it on load, keeping its identifier and original widget positions.
DBC sources, conversions, and overlays are not rewritten. An invalid page
selection falls back to the first page. Recovery also allows saving the previous
state before restore and subsequently undoing it, even when that state was
inconsistent. Creation remains limited to 64 pages; additional recovered pages
are preserved rather than deleted. Imports remain validated: no unknown page
reference is ignored and no widget is silently deleted.

### Page animation

Swipe and tab changes use a 240 ms horizontal transition in the navigation
direction. Background and menus stay fixed. Instruments and histories are retained;
the temporary snapshot is released at transition end, on a new gesture, size
change, or screen closure. Disabled Android animations are respected.

### Automatic units and readability

In Values, **Unité automatique (DBC)** (Automatic unit (DBC)) replaces the auto
text: checked, it hides the manual field; unchecked, it allows customizing the
unit. Custom text is retained while toggling within the draft. New widgets and
overlays use this automatic mode. With a DBC source, the unit comes from the exact
signal in the selected DBC; a different DBC reference or unitless signal displays
no unit. Internal measurements use their native unit. A manually entered unit
retains priority; an empty field hides the unit. Old configurations retain their
explicit units, notably profiles with custom conversion.

Titles, values, and units are enlarged, with distribution adapted for dials,
charts, bars, and small widgets. Long text still fits the available width.

### Unified section and selective restore

**Réglages → Données** (Settings → Backup / restore) now groups
JSON backup, Local file / Cloud / Templates restore, and undo. Duplicate links
in Appearance and Overlay have been removed. DBC and CAN CSV exports are also
in this category under **Exports de données** (Data exports), instead of vehicle/logger.

When exporting, choose **Pages et widgets** (Pages and widgets), **Overlays**,
and/or **Signaux favoris** (Favorite signals), including favorites alone.
During restore, pages and overlays are selected individually, favorites as an
independent section. A partial file identifies its sections; an absent section
is not offered for import and never deletes current data. An explicit common
mode is required for all selected sections:

- **Tout remplacer** (Replace all) replaces current pages and widgets. Overlays
  are replaced only if checked.
- **Ajouter aux pages existantes** (Add to existing pages) adds pages after current
  pages without changing the open page. If overlays are checked, they too are
  added without removing current ones.

Appending assigns new identifiers to imported pages/widgets/overlays and remaps
their positions: the same file can be added several times. DBC sources and their
conversions remain unchanged. Limits are validated before writing; no partial
addition when exceeded. Undo preserves a complete previous state and commit
remains atomic. Existing overlays are not reset when appending or restoring only
pages. Version 1/2 files without explicit selection remain compatible (two sections).
New version 3 exports add `favorites` to `sections` and the `favoriteSignals`
array (fields `dbc`, `bus`, `signal`, `name`, maximum 2048 entries). In append
mode, selected favorites merge and local names take priority on duplicates.
In replace mode, only explicitly selected favorites are replaced, including with
a confirmed empty list. An old backup or template without favorites never touches
local favorites. Undo restores favorites too. Old `pages` and `overlays` markers
remain compatible. The DBC itself and CSV captures remain separate exports, not
data changed by dashboard JSON restore.

### Cloud backups (Home Assistant server)

After selecting Pages and widgets / Overlays / Favorite signals, **Sauvegarder**
(Back up) offers **Fichier local** (Local file), **Cloud**, or **Cloud et fichier
local** (Cloud and local file). Cloud uses the HTTPS server, accepted token, and
device identifier from **Réglages → Connexions → Home Assistant** (Settings → Synchronization).
Each backup is named and timestamped. The document contains no login identifiers
or connection tokens.

**Restaurer → Cloud** (Restore → Cloud) displays this device's backups. Downloading
verifies identity, SHA-256, and the document before offering the same flow as a
file: individual choices without preselection, **Tout remplacer** (Replace all)
or **Ajouter (append)** (Add) without a default mode, then a summary. It applies
nothing without confirmation and requires Layout mode. Undo last restore remains available.

Cloud backup is announced successful only after a verified server acknowledgment.
Retry retains the same identifier and document to prevent duplicates after a
lost response. In cloud + file mode, the file is offered after cloud confirmation,
with exactly the same snapshot; if cloud fails, a local-only save is still
explicitly offered. Requests run off the UI thread, are bounded, and tied to the
screen lifecycle; TLS is validated normally and redirects are refused.

Requires backend and HA integration **0.7.0** (rebuild the add-on and reload the
integration/restart HA). HTTP404 can notably indicate an outdated server.
The feature is developed/tested locally; generating a package does not mean it
has been installed on an HA instance.

### Widget numeric precision

In **Configurer le widget → Valeurs → Précision** (Configure widget → Values →
Precision), **Auto (DBC)** is enabled when a signal is selected. It derives
decimal places from DBC step and offset, including widget factor and offset,
without waiting for CAN reception. Step 1 yields zero decimal places, 0.1 yields
one, 0.125 yields three. Decimal arithmetic avoids binary artifacts and can display
up to 18 decimal places automatically. Composite panels compute precision per
directly mapped source. Without a compatible DBC, saved manual precision is the fallback.

A manual exponent of **−6 to +6** relative to unit 1.0 can always be chosen:
0 rounds to units, 1 to tenths, −1 to tens, −2 to hundreds. Examples: 12.34 becomes
12 with 0, 12.3 with 1, 10 with −1. Halfway values round away from zero.
This setting is shared by numeric values and min/max, as well as overlays.
Dates, clocks, and durations retain dedicated formats.

Only display is rounded: sources, conversions, triggers, and commands do not
change. Volume/brightness fractions remain available for display while triggering
logic remains unchanged. The historical field `decimals` keeps its JSON name
and accepts manual values −6..6; `autoPrecision` remembers automatic mode.
Its absence preserves old widgets' manual precision. Earlier configurations
and local/cloud backups remain readable; new precision settings are retained
in exports/restores.

### Representative template previews

The widget and overlay catalog presents **visual examples**: speed, RPM, filled
gauges, nonflat history, min/max, indicators, and six-sensor radar. These samples
are private to thumbnails and configure no signal or mapping when selecting a template.

In the editor, available data remains displayed live. Otherwise, **EXEMPLE VISUEL**
(Visual example) identifies demonstration rendering; once a real measurement
arrives, preview returns to live data and clears demo points/min/max. After saving,
the actual widget remains bound to its source and never receives sample values.
Configuration, backups, and CAN/KEY commands neither contain nor use these samples.

### Specialized vehicle instruments

The catalog now offers **Ouvrants** (Doors/openings), **Eclairage** (Lighting),
**Climatisation bi-zone** (Dual-zone climate), **Régulateur / limiteur** (Cruise
control / speed limiter), **Pression des pneus** (Tire pressure), **Échéance
d’entretien** (Service due), **Températures eau / huile** (Coolant / oil temperatures),
**Réservoir et autonomie** (Tank and range), **Ceintures** (Seatbelts), **Rapport et
mode de boîte** (Gear and gearbox mode), **Tension calculateur frein** (Brake ECU
voltage), and **Diagnostic climatisation** (Climate diagnostics). They use dedicated
views, not merely a generic numeric value. Comfort sources are preconfigured for
the audited B5/c4 DBC; no automatic DBC-reference change occurs. Unreceived,
sentinel, or other-DBC values remain unavailable.

Each input is reassignable in Données (Data). Doors/openings offers a **3- or
5-door** body. Color, precision, and layout remain adjustable, and inputs/body
are retained in local/cloud backups. Coolant/oil and voltage charts retain up to
five minutes of bounded samples without carrying sample points into live charts.

Composite decoding respects enumerations: centered climate + offsets and LO/HI,
blower levels, compressor polarity, nonlinear gears, and service-due signs.
Seatbelts show **alerts**, without inferring occupancy or buckling from the absence
of an alert. The tire alert from the log is identified as a startup alert; no
recommended pressure is invented. Displayed voltage is the brake ECU's, not a
battery state of charge. All these instruments are read-only.

Values and units are grouped on one line when space permits, with a smaller
unit. Narrow numeric widgets retain a two-line fallback to avoid excessively
shrinking the main value.

### Exhaustive size verification

Rendering now reserves independent areas for title, measurement, unit, charts,
and secondary information. Measurement and small unit are grouped if they fit;
otherwise they have two separate areas. Text is measured at its final size
(including actual glyph outlines), not only before font reduction.

C4 panels switch to a useful summary when too small for a complete diagram.
Their alert and unknown-data counts remain exact regardless of the precision
chosen for measurements. Catalog thumbnails have a dedicated mode without an
internal title duplicating the card name.

The `tests/run-dashboard-layout-audit-tests.ps1 -Mode all` check in the Android
directory covers all 48 templates, 40 sizes 1×1..8×5, 54/70 dp thumbnails,
three datasets (examples, unavailable, long text/units and precision 6), and three
display contexts including portrait and enlarged font. It checks text ink rectangles
after Canvas transformation and fails on collision, overflow, or an incomplete
matrix. PNG contact sheets complement this geometric check with visual inspection
of diagrams and readability.

## Explicit local C5 deployment through an Android head unit

[Operator maintenance](maintenance/README.md) compiles/transfers verified local
firmware through ADB and Android USB, with pinned ROM identity/layout checks. It is
not a test and is used only for an explicitly requested hardware deployment. Normal
automatic updates retain development-firmware protection; the signed operator tool
has a separate explicit opt-in for replacing an identified development build.
A successfully verified local bundle is cached privately and labelled Local; dev
APKs still embed no firmware and nothing is published to GitHub by this procedure.

Known ROM/IDF console lines (including colored logs and blanks) are not JSON CAN
messages, even if delayed until after hello. They are filtered; malformed protocol
JSON remains rejected. Heartbeat failures/timeouts re-establish the handshake.
