# CANorama: remote primitives — POC 0.7

Separate APK `com.fensoft.canoramapoc`, without modifying CANorama or accessing CAN.
All values are **simulated**. Four primitives: `rect`, `text`, `line`, `arc`.
This POC's sender plays the role of CANorama's future presentation engine.
Historical French UI/log examples below identify the original prototype controls
and messages; current presentation supports five languages.

## Language

The phone, built-in demo scene, Android Auto status, notification and widget
support English, French, German, Spanish and Italian. The phone's Language
selector persists an override or follows the Android system language, with
English fallback. Scene refresh after a language change preserves simulation
ticks, pause state, viewport identity and network connections. Received remote
scene text and action titles remain sender-owned data and are not translated.

The retired CANorama browser source and the vehicle simulator browser panel also
have persisted selectors, automatic browser language and English fallback.
Only explicitly marked fixed labels are translated; user-entered names, JSON,
canonical action IDs, bus values and stored simulation data remain unchanged.
The retired browser source remains excluded from the production CANorama APK.

Offline validation, without deploying:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/remote-primitives-poc/test-i18n.ps1
node android/remote-primitives-poc/secondary-i18n.test.cjs
powershell -NoProfile -ExecutionPolicy Bypass -File android/remote-primitives-poc/build.ps1 -BuildOnly
```

The Java tests cover both secondary apps' locale resolution and native catalogs.
The JS tests cover both web catalogs, locale overrides/fallback, live switching
without changing simulation data, preservation of user names and canonical bus/
marker action values. Build-only validation does not exercise Android Auto
admission, real network peers, physical radar or device rendering.

## Current architecture: request a UI, not stretch an image

1. The helper measures the usable area provided by Android Auto.
2. It sends its dimensions to the sender, with a request identifier.
3. **The sender computes a new layout** and returns a complete scene at exactly
   those dimensions. The helper no longer chooses between two predefined
   templates for new scenes.
4. Values then continue arriving as small patches.
5. Every size change triggers a new request and scene, without resetting the
   simulation or Pause/Resume state.

The Canvas may remain 1024 × 520 in split-screen mode while the visible area
becomes `Rect(336,100–1002,508)`, or **666 × 408**. This latter size is requested;
its offset remains local and also applies to clicks.

Dimensions are deduplicated; rapid changes are coalesced over 120 ms. Android Auto
has priority over the phone preview. When hidden, the phone preview can regain
priority. A TCP reconnection resends the latest request. Responses to old
requests and clicks from old UIs are ignored. Buttons are temporarily inactive
while waiting for the new UI.

**No independent axis stretching**: an old scene still visible during negotiation
retains its proportions, with margins if needed. A scene received at the exact
dimensions fills the area and preserves its circles.

## Trying it

1. Install the same APK on the sender (head unit or emulator) and phone.
2. On the sender, choose **Émettre** (Send). Its local IP is displayed.
3. On the phone, enter that IP and choose **Recevoir** (Receive). Use a trusted
   local network reachable between the devices, TCP **29731**.
4. Open **CANorama POC** in Android Auto. The title displays `0.7` and the produced
   scene's dimensions, for example `666x408`.
5. Switch full/split screen: helper logs show `Demande UI` (UI request), sender
   logs show `UI fournie` (UI supplied). Identifiers must match.

**Démo locale** (Local demo) tests the same generator in the local process;
this mode is not evidence of transport. **Arrêter** (Stop) closes the engine
and sockets. Merely closing the activity leaves the test service running.

Three drawn buttons: **Pause/Reprise** (Pause/Resume), **Reset** (restart animation),
**+ Reset / − Reset** (add/remove Reset in the native bar). The native bar remains
controllable through the protocol. Clicks outside buttons have no effect.

On connection loss, the display is marked stale and interactions are ignored.
Only one network receiver at a time. No authentication/encryption in this POC.
No image stream between sender and phone.

## Protocol

Bidirectional TCP, newline-terminated UTF-8 JSON, `v:1`.
Maximum 64 primitives, 16,384 characters per packet. Dimensions: 64 to 4096 pixels
per axis. Objects are drawn in their scene arrival order.

Helper request:

```json
{"v":1,"op":"viewport","id":12,"width":666,"height":408}
```

Sender response: new complete scene, `seq` reset to zero:

```json
{"v":1,"op":"scene","seq":0,"viewportId":12,"width":666,"height":408,"actions":[{"id":"pause","title":"Pause"}],"items":[{"id":"label","type":"text","x":20,"y":30,"size":22,"text":"Bonjour","color":"#FFFFFF"}]}
```

Then only changed properties:

```json
{"v":1,"op":"patch","seq":1,"viewportId":12,"items":[{"id":"label","text":"82 °C"}]}
```

`seq` increments by 1 within a scene. `viewportId` accompanies every response and
action. A batch is fully validated before publication. A broken sequence, missing
ID, or invalid packet closes reception and then triggers reconnection.
No object creation/deletion through patches. Both devices must be updated together
to test version 0.7.

### Primitives

- `rect`: `x,y,w,h,color`. Add `action` for a clickable area.
- `text`: `x,y,size,text,color`; y is the baseline, monospace font.
- `line`: `x,y,x2,y2,stroke,color`.
- `arc`: `x,y,w,h,start,sweep,stroke,color`; angles follow Android Canvas conventions.

The last clickable rectangle drawn wins if they overlap. A drag in the phone
preview is not treated as a click.

Action feedback:

```json
{"v":1,"op":"action","id":"pause","source":"surface","viewportId":12}
```

Sources: `surface`, `toolbar`, `phonebar`, `widget`. The sender determines the
effect and returns the new state. The demo recognizes `pause`, `reset`, `more`.

### Native bar

`actions` in a scene or patch replaces the remote button list. An empty array
removes these buttons; its absence in a patch retains the list.
A dedicated packet is also accepted, in the same sequence:

```json
{"v":1,"op":"actions","seq":2,"viewportId":12,"items":[{"id":"pause","title":"Reprendre"}]}
```

Maximum 3 remote buttons plus the fixed icon: 4 Android Auto actions. Unique ID
`[A-Za-z0-9_.-]{1,48}`, nonempty title of at most 32 characters. The host controls
native button positioning and presentation; they cannot be moved freely into
the middle of the scene. Drawn buttons remain freely positioned.

## Android Auto and Waze

The helper experimentally uses a navigation template to access its surface but
provides no navigation. Its admission without Play depends on the host; this POC
includes neither root nor validation bypass.
[Official testing](https://developer.android.com/training/cars/testing#allow-unknown-sources),
[surfaces](https://developer.android.com/training/cars/apps/library/draw-maps).

An adaptive UI does **not** reserve one third alongside Waze: Android Auto still
decides panel allocation. The same APK also provides the experimental mobile
widget **CANorama compact (POC)**, to try in Android Auto's widget picker if
available. Coexistence with Waze and this widget's size are not guaranteed.
[Official widget announcement](https://developer.android.com/blog/posts/whats-new-in-android-for-cars-unifying-platforms-and-unlocking-premium-experiences).

The widget refreshes once per second while the service runs. To test it on the
phone's home screen, first start Demo or Receive, then add the widget through
the system picker. It is not a second application.

After replacing an APK, the host may retain an old surface. Check the `0.7` title;
if necessary, reconnect Android Auto projection. Hardware trials are separate
from the automated checks below.

## Build / deploy / verify

JDK 17, Gradle 8.9, SDK platform 35. Default local paths are in `tools/` at the
repository root. The Gradle cache remains outside Dropbox, in the temporary
directory. Package and debug key are distinct from CANorama; Android target 28
for this private prototype, minimum Android 6. No automatic deployment.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/remote-primitives-poc/build.ps1
# Or specify -SdkPath, -JdkPath, -GradlePath.
tools/platform-tools/adb.exe devices -l
powershell -NoProfile -ExecutionPolicy Bypass -File android/remote-primitives-poc/install.ps1 -Device SERIAL_EXPLICITE
tools/platform-tools/adb.exe -s emulator-5554 shell am instrument -w com.fensoft.canoramapoc/.PocInstrumentation
```

APK: [helper-debug.apk](helper/build/outputs/apk/debug/helper-debug.apk).
The check tests full-screen/2⁄3/1⁄3/full-screen negotiation over real TCP,
dimensions and circles, buttons, stale responses/actions, pause retention,
resize coalescing, and Android Auto priority. It also tests the widget, but not
its admission to the Android Auto picker.

### Test connection through the PC

```powershell
tools/platform-tools/adb.exe -s emulator-5554 shell am start -n com.fensoft.canoramapoc/.MainActivity --es mode server
tools/platform-tools/adb.exe -s emulator-5554 forward tcp:29731 tcp:29731
tools/platform-tools/adb.exe -s SERIAL_TELEPHONE reverse tcp:29731 tcp:29731
tools/platform-tools/adb.exe -s SERIAL_TELEPHONE shell am start -n com.fensoft.canoramapoc/.MainActivity --es mode client --es host 127.0.0.1
```

Clean up only the test tunnels:

```powershell
tools/platform-tools/adb.exe -s SERIAL_TELEPHONE reverse --remove tcp:29731
tools/platform-tools/adb.exe -s emulator-5554 forward --remove tcp:29731
```
