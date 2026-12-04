# Vehicle simulator

Install build/vehicle-simulator.apk, open it, and visit the displayed URL from the same network. Radar is the only exposed message: the server sends the QF Vehicle radar broadcast using a compatible RadarState parcel. The log confirms the app requested the broadcast, not that QF displayed it. QF radar/reverse settings and a running receiver determine the visible result. Other message types are hidden until an external notification path is established. The HTTP server is open to the local network and remains active while the app is running.

Rebuild: `powershell -NoProfile -ExecutionPolicy Bypass -File android/vehicle-simulator/build.ps1` from the workspace.
