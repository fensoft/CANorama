# CANorama voice commands

The voice assistant follows CANorama's persisted language selection: automatic
system language, or English, French, German, Spanish, or Italian. Unsupported
system languages fall back to English. Some historical examples below retain
their original French wording; equivalent commands are available in every
supported language.

## Language and voice selection

The selected language applies to action/category labels, permission screens,
listening/error messages, spoken answers, navigation commands and the Google
recognizer language tag. Google TTS defaults to the same language. The installed
voice picker lists only voices for that language, with names displayed in that
language. Each language remembers its own selected voice; the previous French
voice preference is preserved. Changing the language closes an active session
and resets its TTS engine. Google recognition/TTS availability still depends on
the device, installed language data, chosen voice and network access.

| Language | Music | Home | Named favorite |
| --- | --- | --- | --- |
| English | play music | navigate home | navigate to my favorite garage |
| French | jouer de la musique | rentrer chez moi | naviguer vers mon favori garage |
| German | Musik abspielen | nach Hause navigieren | navigiere zu meinem Favoriten Garage |
| Spanish | reproducir música | navegar a casa | navegar a mi favorito garaje |
| Italian | riprodurre musica | navigare a casa | navigare al mio preferito garage |

All 32 action IDs have a native grammar in each language, including imperative,
infinitive and polite forms. A free destination is still represented by the
literal token `{destination}` when editing phrases. Action IDs, CAN action
names, package targets, URLs, saved destinations and favorites do not change
with the display language. Existing custom phrases override the locale defaults
without being translated or discarded; per-action enablement and app targets
are preserved. Restoring an action's defaults selects the current language's
grammar for that action only.

## Usage

Nothing is displayed and no microphone is open when idle. In CAN mappings,
choose **Assistant vocal** (Voice assistant) as the desired button's action.
One press opens a small card above the current application; wait for
**J'écoute…** (Listening…), then speak. Google's end-of-utterance detection starts
interpretation. **Terminer** (Finish) can request this earlier; a second press or
**Annuler** (Cancel) closes the card and stops listening.

Microphone and overlay access are required and offered at first use if missing.
No automatic listening at startup. No wake word or volume command in the base
application; the test bench remains independent. These permissions are grouped
under **Réglages → Autorisations** (Settings → Permissions), not Voice.

An **optional** microphone shortcut can be added/removed in **Réglages → Vocal**
(Settings → Voice), or selected from the bottom bar's internal shortcuts in
Layout mode. It is never added automatically on a fresh installation. It opens
the same card as the CAN button and uses the same second press to cancel.

## Réglages → Vocal (Settings → Voice)

- Enable/disable the module; disabling also stops any active listening session.
- Try the assistant using the microphone.
- The typed-phrase test has been removed from this menu; the resolver remains
  automatically tested by JVM tests.
- Enable Google TTS responses and, separately, action confirmations.
- Choose a Google voice marked local or network-based from the installed catalog
  for the selected language.
- Choose Waze or Google Maps for destinations. With Waze, Home and Work directly
  use native Waze favorites without copying their addresses. With Maps, enter
  home/work addresses in CANorama.
- **Adresses favorites · Home Assistant** (Favorite addresses · Home Assistant):
  view, add, edit, disable, or delete addresses from the paired C4 account.
  Tapping an enabled address sends it to the chosen navigation application,
  without the microphone. Voice example: name “garage”, then “va à mon favori garage”.
  Old local Waze preferences are not deleted; they are used only without Home
  Assistant configuration. Personal Waze favorites are not imported automatically.
- For each action, enable/disable and edit phrases (one per line). Restoring
  defaults does not erase other actions.
- For applications, select the actual installed target application.
  **Ouvrir ZLink / CarPlay / Android Auto** (Open ZLink / CarPlay / Android Auto)
  targets ZLink by default; its **Application cible** (Target application) button
  selects another projection application. It opens that application without
  guaranteeing that the phone actually connects.
- For physical questions (range, fuel, average consumption, outside temperature),
  choose **le signal véhicule de cette réponse** (this response's vehicle signal)
  if necessary. The DBC picker is CANorama's. The DBC reference, bus, signal,
  and unit are saved; there is no implicit scaling.
- A red **KO** badge identifies unmapped, invalid, or current-DBC-incompatible
  sources in the list. Trip questions also check their dependencies (ignition/RPM,
  plus speed/consumption for distance). A correct configuration merely waiting
  for a frame is not marked KO.

## Favorite addresses and bidirectional synchronization

Android and the Home Assistant C4 panel use the same list of names/postal addresses
or textual places: no executable links. Disabled rows remain editable but are
not offered to navigation or voice.

Every Android change is first saved in a persistent private queue, in input order
(FIFO). Server, device, and token fingerprint isolate queue and cache: they are
not uploaded or reused under another account. The cache represents exclusively
the last list **confirmed by HA**. Pending changes are overlaid on this cache for
both the Android list **and voice names**, with a counter and “en attente” (pending)
marking. A confirmed empty HA list remains authoritative: it does not reactivate
old local favorites.

Synchronization starts when opening/resuming the screen, after a change, through
**Synchroniser / réessayer** (Synchronize / retry), then approximately every
**20 seconds** while the screen is visible. The existing synchronization cycle
of the CANorama service, when already running, also retries approximately every
**30 seconds**, after its other uploads and with **only one favorite mutation per
pass**. No new permanent service is created. Without that service or an open
screen, the queue is retained until the next resume.

Only the head of the queue is sent; its UUID and body remain identical after a
connection loss or restart. Server receipt is deduplicated and local removal
requires a valid acknowledgment. Any network, pairing, response, or conflict
error blocks this head and retains subsequent changes. Errors appear on the
screen; **réessayer** (retry) deletes nothing. Editing an address deleted from
HA does not silently recreate it. The queue is limited to 500 changes and 1 MiB;
when full, new input is explicitly rejected without removing previous entries.

**Abandonner la file en attente…** (Discard pending queue…) requires confirmation,
removes unconfirmed local changes, and reloads HA. It does not undo a mutation
already received by the server, even if its response was lost. Between HA and
disconnected devices, final ordering follows server arrival order, not a global
FIFO clock.

Local validation of this change: **76 transport/cache/queue checks**,
**229 command/lifecycle checks**, and **22 destination checks** passed; APK built
and signature verified. These tests do not open real routes and do not by
themselves prove HA deployment or installation of this APK.

## Actions and examples

The [catalog](src/com/fensoft/c4/VoiceCommands.java) defines the defaults.
The following are literal supported French utterances, not English commands.

- Play/pause/next/previous: “lance la musique”, “mets en pause”,
  “change de morceau”, “reviens au morceau précédent”.
- Applications: “ouvre Waze”, “affiche le GPS”, “lance Spotify”,
  “ouvre la radio”, “ouvre le téléphone” (opens Bluetooth; does not make calls).
- Phone projection: “ouvre ZLink”, “ouvrir z link”, “lance CarPlay”,
  “lancer car play”, “mets Android Auto”, “démarre Apple CarPlay”,
  “passe sur Android Auto”, “connecte CarPlay”, or simply “CarPlay”.
  All these phrases open the same customizable target application.
- Pages: “retourne à l'accueil” (Trip dashboard), “affiche les trajets”
  (History), “affiche les données de la voiture” (dashboard),
  “ouvre le journal CAN”, “ouvre les paramètres”.
- Display only: “affiche la caméra”, “ferme la caméra”,
  “affiche le radar de recul”, “masque le radar de recul”.
- Questions: “quelle autonomie reste-t-il”, “quel est le niveau de carburant”,
  “quelle est la consommation moyenne”, “température extérieure”,
  “quelle distance a-t-on parcourue”, “depuis combien de temps je roule”.
- Destinations: “rentre à la maison”, “emmène-moi au travail”,
  “navigue vers {destination}”, “va à {destination}”, “va à mon favori garage”.
- Cancellation: “annule”, “laisse tomber”, “ferme l'assistant”.

Defaults also include infinitives and many variants:
“ouvrir Waze”, “jouer de la musique”, “afficher la caméra de recul”,
“naviguer vers maison”, “naviguer vers la maison”, “rentrer chez moi”,
“ramène-moi chez moi”, “aller au travail”, “conduis-moi au bureau”,
“itinéraire pour Paris”, “direction Lyon”. The transcription “naviger vers”
is also accepted. Home and work remain saved destinations, not searches for
addresses with those names. “S'il te plaît” and “s'il vous plaît” are accepted
at the beginning or end of a command. Custom phrases always replace an action's
defaults: use **Valeurs d'origine** (Defaults) in its editor to obtain new
equivalents if that action had already been customized.

The catalog also accepts common expressions: “basculer sur Android Auto”,
“démarrer ZLink”, “ouvre zed link”, “lance la projection du téléphone”,
“ramène-moi à mon domicile”, “on rentre chez nous”, “emmène-moi au boulot”,
“je veux aller à Paris”, “itinéraire jusqu'à mon travail”, “montre la caméra
arrière”, “il reste combien dans le réservoir”, “on a fait combien de
kilomètres”, “ça fait combien de temps qu'on roule”. Applications and displays
recognize several imperative and infinitive verbs. Actions accept up to
**512 phrases** each. Defaults are prenormalized so that expanding the catalog
does not slow voice matching.

Recognition is French. Accents, case, and punctuation are normalized; no fuzzy
matching or LLM. Complete phrases take priority over free-form destinations.
No action on an interim result or ambiguity. Up to ten final transcriptions are
requested from Google (the actual number supplied depends on the engine).
Received alternatives are tried in ranking order: an unknown transcription is
skipped for the next one, and the first recognized command is selected. If that
command matches several actions, nothing executes; subsequent alternatives do
not bypass that ambiguity. The card displays the selected transcription. If no
alternative is understood, no action executes. A final response can execute only once.

## Information and limitations

Physical responses use recently received values (five-second freshness), the
current DBC, and expected units: km, %, L/100 km, or °C. Missing, stale, or
other-DBC values remain unavailable. Without a specific source, average consumption
can use the measurement already supplied to the dashboard. Distance requires a
complete trip; duration comes from its start timestamp.

Opening Spotify does not automatically start playback. Navigation passes a
destination to the chosen navigation application; CANorama does not confirm its
success or route. Links follow the official
[Waze](https://developers.google.com/waze/deeplinks) and
[Google Maps Android](https://developer.android.com/guide/components/google-maps-intents)
interfaces.

The diagnostic test in **Sources / intégrations** (Sources / integrations) remains
transcription-only, without automatic commands. It is separate from the configurable
assistant above.

## Architecture and validation

Isolated voice module owned by the already-foreground CANorama service. The card
and recognizer exist only during a request; Google TTS may remain initialized
between responses to avoid reconnecting every time. Stopping the service releases
everything. Late callbacks and repeated utterances are invalidated.

The raw CAN button is filtered by a quiet interval; decoded signals and functions
use edges to prevent repetition from a held button. The card shows distinct
preparing/listening/analyzing/result states, a microphone, Google's RMS-level
visualization, and Terminer/Annuler (Finish/Cancel) controls. No animation keeps
listening or a window alive when the assistant is closed.

JVM tests:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-voice-tests.ps1 `
  -JdkPath 'C:/chemin/du/jdk-17'
```

December 11, 2026 multilingual validation: **3,057 existing command/gate/session
checks**, **22 destination/favorite checks**, and **11,780 multilingual checks**
passed. The multilingual suite exercises every catalog expression and every
action in all five languages, polite prefixes/suffixes, custom-phrase replacement,
ambiguity refusal, disabled actions, named favorites, English fallback, all
119 UI translation entries, decimal formatting and unavailable vehicle data.
The original French catalog retains its 2,753 expressions, including 262 for
ZLink/CarPlay/Android Auto. The test runner compiles with Java 8 source/target
compatibility. This validation is JVM-only: no real device was deployed and no
real microphone, TTS audio or route was exercised for the multilingual change.

December 9, 2026 validation: successful build/signing, actual head unit updated
without uninstalling, settings visible, “ouvre Spotify” text test correct without
execution, Google **J'écoute…** card observed then closed by a second press.
Command/session, CAN filter, six-input function, and learning tests passed.
Recognition of a real spoken command, the chosen physical button, calls,
sleep/wake, and different music sources remain for the operator to confirm.

December 9 refinements: KO badges and microphone moved to Permissions observed
on the head unit; bottom shortcut addition/removal and opening the new card
through this icon verified. **229 command/lifecycle checks** and **17 Waze
destination/favorite checks** passed. Checks started no real route. The shortcut
added for testing was subsequently removed, and no listening session remains active.
