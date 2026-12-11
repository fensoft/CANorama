# Localization

CANorama supports `en`, `fr`, `de`, `es` and `it` for its interfaces and Android
voice commands. English remains the canonical documentation language.

## Choosing a language

- Android: **Settings → Appearance → Language**. Automatic follows Android's
  system languages; a manual choice also applies to overlays and voice commands.
- ESP/Windows CAN Workshop and Home Assistant Ingress: use the language selector.
  Each browser remembers its own choice. Automatic follows browser languages.
- Native Home Assistant integration/add-on settings follow HA's own language,
  independently of the Ingress browser choice.
- The separate vehicle simulator and remote-primitives POC have their own selectors.

Regional tags such as `de-CH` resolve to a supported base language. Unsupported
languages fall back to English. Blocked browser storage does not prevent
changing language for the current page.

Android requests recognition in the selected language from Google. Default
grammars and TTS voice selection follow that language; custom phrases, enabled
actions and target applications are preserved. Changing language cancels an
active speech session rather than executing a result in the wrong language.
Actual ASR/TTS availability depends on the installed Google services and voices;
host-side grammar tests are not hardware speech-recognition tests.

## Data boundaries

Only presentation text is translated. Preserve user-defined names/custom state
labels, DBC names/units/comments, captures, authentication, queues, bus values,
action IDs, routes and JSON fields. A translated bus option must still produce
the canonical key `Confort` or `Chargeur CD`: never persist a translated spinner's
display text as a protocol value.

Switching language must not send a CAN/control command or discard form drafts.
The CAN Workshop accepts a single decimal comma or decimal point without grouping,
so changing language does not reinterpret an in-progress value. Exact arithmetic
and serialization remain independent from display formatting. Known diagnostic
messages have localized presentation; unknown third-party technical details and
historical log payloads remain verbatim.

## Maintaining translations

- Android: [I18n.java](android/app/src/com/fensoft/c4/I18n.java),
  [locale policy](android/app/src/com/fensoft/c4/LocalePolicy.java),
  [presentation catalogs](android/app/assets/i18n/), and the `Voice*` source files.
  See [voice behavior](android/app/VOICE.md).
- ESP/Windows: [i18n.js](esp/web/i18n.js). New assets must also be embedded,
  served by both adapters and included in the Windows package.
- HA: [catalogs](ha_addons/c4_backend/app/static/locales/),
  [runtime](ha_addons/c4_backend/app/static/i18n-runtime.js),
  [bundle builder](ha_addons/c4_backend/app/build_i18n.py), integration and add-on
  translation files. OAuth keeps its existing nonce CSP and trusted inline assets.

All five catalogs must have matching keys, format placeholders and required line
breaks. Use distinct keys where context differs: ignition is not a phone contact.
Cache canonical status data or a message key plus parameters, not eagerly
translated fragments that cannot be retranslated reliably after a switch.

## Verification

From the repository root with the appropriate JDK/Python/Node environment:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-locale-tests.ps1
python android/app/tests/test-localization-catalogs.py
python android/app/tests/test-native-catalog-audit.py
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-voice-tests.ps1 -JdkPath <JDK>
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly
node esp/tests/web_i18n.test.cjs
node ha_addons/c4_backend/tests/editor_i18n.cjs
node ha_addons/c4_backend/tests/oauth_i18n.cjs
```

The native integration test explicitly targets an `emulator-*` device and updates
the app/test APKs there without clearing app data:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-locale-ui-tests.ps1 -Device emulator-5554
```

Run the existing affected dashboard/voice/CAN, browser, OAuth, packaging and backend
regressions too. Regenerate HA's packaged dashboard catalog after changing its
referenced Android source files. A build or emulator test is not a flash operation
or validation on a vehicle.
