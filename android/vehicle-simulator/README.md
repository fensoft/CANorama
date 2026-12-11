# Vehicle simulator

Install build/vehicle-simulator.apk, open it, and visit the displayed URL from the same network. Radar is the only exposed message: the server sends the QF Vehicle radar broadcast using a compatible RadarState parcel. The log confirms the app requested the broadcast, not that QF displayed it. QF radar/reverse settings and a running receiver determine the visible result. Other message types are hidden until an external notification path is established. The HTTP server is open to the local network and remains active while the app is running.

Rebuild: `powershell -NoProfile -ExecutionPolicy Bypass -File android/vehicle-simulator/build.ps1` from the workspace.

## Language

The Android screen and browser panel support English, French, German, Spanish
and Italian. Each has a persisted language selector, defaults to its system or
browser language, and falls back to English. Changing the browser language does
not replace edited JSON; changing the Android language does not restart the
HTTP server or clear its event log. Radar message keys and payloads stay unchanged.

Offline checks (from the workspace):

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/remote-primitives-poc/test-i18n.ps1
node android/remote-primitives-poc/secondary-i18n.test.cjs
powershell -NoProfile -ExecutionPolicy Bypass -File android/vehicle-simulator/build.ps1 -BuildOnly
```

The build command creates and verifies the APK; it does not install it.
