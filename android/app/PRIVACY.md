# CANorama 0.1.1 privacy

Code status as of December 9, 2026. This notice describes current behavior,
including its limitations; it does not describe safeguards that are merely planned.
French UI labels are retained below to identify the current application's controls.

## Data processed

CANorama receives frames from the user-configured USB or TCP CAN server.
DBC decoding and mappings display measurements and trigger configured actions.
Private Android storage notably retains:

- settings, network addresses, mappings, DBCs, and display preferences;
- trip start/end times, distances, and consumption;
- recorded frames and their timestamps, buses, and freely entered markers;
- copies prepared for synchronization, including generated DBCs;
- the HTTPS server token and a random client identifier created for uploads.

SQLite databases, internal files, and preferences remain in the application's
private space. The token has no specific application-level encryption. Android
Auto Backup is disabled; device-to-device transfer behavior may nevertheless
depend on the manufacturer.

The application does not request GPS, contacts, or SMS access. The microphone is
requested for the voluntarily triggered voice assistant described below.
This does not rule out identifying information in raw CAN frames: depending on
the vehicle, they may contain a VIN or multimedia information. Markers and DBCs
may also contain personal text.

## Voluntary voice assistant

The microphone remains closed when idle. An explicit press opens a listening
card; canceling or closing the card ends the session. No continuous listening
or wake word. Recognition is delegated to the installed Google service, which
may transmit audio for processing. That provider's policy applies to this processing.
CANorama does not save audio files or transcription history to disk. Existing
Android voice channels may expose the latest state/result in memory during their
short validity period, for user-configured displays.

Custom phrases, enabled actions, target applications, TTS choices, DBC sources,
home/work destinations, and named favorites (user-entered address or Waze shared
link) are retained in private preferences.
Google TTS voices marked as network-based may transmit response text (including
vehicle information). Requested destinations are passed to the chosen navigation
application. Personal Waze favorites are not read or imported automatically;
its Home and Work favorites are invoked through official links. No billing
account or Cloud API key is added.

Camera permission is used to display the compatible head unit's video input.
The current code neither saves nor sends images from this preview.
Shortcuts display applications accessible through the Android launcher.

## Home Assistant favorite addresses

After Home Assistant is configured, the paired C4 account's list is read over
HTTPS using the existing token and identifier. Adding, editing, enabling,
disabling, or deleting from Android also prepares an upload to that same account.
The routes are `GET /api/c4_vts/favorite-addresses?device_id=…` and
`POST /api/c4_vts/favorite-addresses/sync`. Requests contain the device identifier,
address/operation UUIDs, and, for additions/edits, the name, address, and enabled
state. No new account or secret is created.

Private storage keeps the confirmed HA list and a persistent FIFO queue of
Android changes, without copying the token into the queue. Cache and queue are
bound to the normalized server, device, and a token fingerprint. Pending changes
are visible as a local preview and usable for voice names; they are not presented
as already confirmed by HA. This module does not write names/addresses or the
token to technical logs.

Exchanges occur when opening/resuming the screen, after changes, on request,
and approximately every 20 seconds while it is displayed. If the CANorama service
is already running, its existing cycle also retries approximately every 30 seconds,
after its other uploads, with at most one favorite mutation per pass.
There is no new permanent service. An error retains the head of the queue and
blocks subsequent mutations; retries keep the same UUIDs/bodies to prevent double
application after an acknowledgment is lost.

Discarding the queue requires confirmation on the favorites screen. It removes
still-pending local changes but does not undo what HA has already received.
Changing accounts neither transfers nor automatically deletes the old private
queue. Old Waze preferences are retained and used only when HA is not configured;
personal Waze favorites are not read. Tapping an enabled address passes that
destination to the chosen navigation application without opening the microphone.
Uninstalling/clearing Android data deletes local caches and queues, not copies
already received by HA.

## Destinations and exchange triggers

No HTTPS server or token is preconfigured on a fresh installation. Without both
values, synchronization remains inactive. An update preserves earlier settings;
it does not remove a previously chosen server.

Once configured, the application sends completed trips, prepared captures, and
pending DBCs to the chosen server over HTTPS with a Bearer token and client
identifier. Failed uploads are retried automatically. The routes used are
`/api/c4_vts/trips`, `/api/c4_vts/captures`, and `/api/c4_vts/dbcs`.
The server also receives the normal information of a network connection, such as
the originating IP address; its storage depends on that server's operator.

The project's chosen behavior is automatic uploading after server and token
configuration. The synchronization dialog explains this; the logger offers
“Arrêter et envoyer la capture” (Stop and send capture) and “Enregistrer et envoyer
au serveur” (Save and send to server). Selecting a vehicle may also prepare and
send its DBC. There is no per-batch confirmation or separate per-category setting.
The technical field `raw_consent=true` describes the capture upload mode; it is
not independent proof of agreement.

The CAN TCP connection communicates directly with the chosen server, without TLS
or application authentication; restrict it to a trusted network. USB does not
use the IP network. The connection exchanges frames, commands, and DBC references.
Bundled PSA-RE references can be used offline.

## GitHub update checks

At startup, CANorama checks at most once per 24 hours for a newer version in the
public releases of `fensoft/CANorama`. This HTTPS request occurs even without a
configured synchronization server. Réglages → Applications → Rechercher une mise
à jour (Settings → Applications → Check for updates) allows a manual check.
GitHub and its asset servers receive normal network-connection information,
including the IP address and `CANorama-updater` User-Agent. No synchronization
token, client identifier, trip, or capture is attached to these requests.

Downloading starts after selecting “Télécharger” (Download). The application
checks origin, size, and SHA-256, then the package, its version, minimum Android
version, and signature against installed CANorama. The file remains in the private
cache and is shared read-only with the Android installer. Installation always
requires Android confirmation; from Android 8 onward, permission to install from
CANorama may also be requested.

Check/deferral preferences and metadata for the last verified APK are stored
locally. A new download replaces the previous verified file. The cache can be
cleared through Android settings. “Plus tard” (Later) defers the offered version;
manual checking remains available.

CSV and DBC exports write to the location chosen in the Android picker. A cloud
provider selected there may receive the export under its own rules. Exports are
not deleted when CANorama is uninstalled.

## Retention, stopping, and deletion

The code does not yet enforce an automatic maximum retention period.
Synchronized data may remain on the phone. Application databases and server
copies have separate lifecycles.

- To stop synchronization, clear the server address and token in Réglages →
  Synchronisation (Settings → Synchronization). An already-started synchronization
  cycle may nevertheless continue processing several pending batches with the old configuration.
- In the logger, “Gérer les captures et leurs envois → Tout supprimer” (Manage
  captures and uploads → Delete all) stops capture and deletes frames, markers,
  sessions, and prepared capture copies, including local copies already uploaded.
  This action does not delete trips or DBC references.
- “Annuler les envois” (Cancel uploads) removes only pending CAN batches and retains
  local frames. Canceled batches are not automatically requeued; new recordings
  continue to be uploaded according to the configuration.
- Both actions block new capture uploads during the operation, interrupt the active
  capture connection, and wait for it to exit before confirming. A request already
  received by the server may nevertheless have left a copy there. Deletion errors
  are reported without claiming success.
- To delete all local application data, use Android settings → Applications →
  CANorama → Storage → Clear data, or uninstall the application. Settings and
  mappings will also be lost.
- Data already received by a server and exports must be deleted separately at
  those destinations. Uninstalling CANorama does not remove them.

## Incidents and contact

To report a problem, use the [CANorama project](https://github.com/fensoft/CANorama) issues.
Do not attach tokens, personal databases, non-anonymized captures, VINs, private
server addresses, or screenshots containing personal information.
