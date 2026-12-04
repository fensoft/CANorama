param([string]$Device='emulator-5554')
$ErrorActionPreference='Stop'
if($Device -ne 'emulator-5554'){throw 'Capture recreation tests are restricted to emulator-5554.'}
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$platform=Join-Path $workspace 'tools/android-platform/android-10/android.jar'
$buildTools=Join-Path $workspace 'tools/android-build-tools/android-15'
$adb=Join-Path $workspace 'tools/platform-tools/adb.exe'
$env:JAVA_HOME=$jdk; $env:PATH="$jdk/bin;"+$env:PATH
$build=Join-Path $project 'build/capture-recreation-tests'
$qemu=& $adb -s $Device shell getprop ro.kernel.qemu
if($LASTEXITCODE -ne 0 -or "$qemu".Trim() -ne '1'){throw 'Expected running Android emulator.'}
New-Item -ItemType Directory -Force "$build/classes","$build/dex" | Out-Null
$manifest=@'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.fensoft.c4.recreationtest"><uses-sdk android:minSdkVersion="23" android:targetSdkVersion="28"/><instrumentation android:name=".CaptureRecreationInstrumentation" android:targetPackage="com.fensoft.c4"/><application android:label="Capture recreation regression"/></manifest>
'@
[IO.File]::WriteAllText("$build/AndroidManifest.xml",$manifest)
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath ($platform+';'+(Join-Path $buildTools 'core-lambda-stubs.jar')) -d "$build/classes" "$PSScriptRoot/CaptureRecreationInstrumentation.java"
if($LASTEXITCODE -ne 0){throw 'Capture recreation compile failed'}
$classes=@(Get-ChildItem "$build/classes" -Filter *.class -Recurse | ForEach-Object FullName)
& "$buildTools/d8.bat" --min-api 23 --lib $platform --output "$build/dex" @classes
if($LASTEXITCODE -ne 0){throw 'Capture recreation dex failed'}
& "$buildTools/aapt.exe" package -f -M "$build/AndroidManifest.xml" -I $platform -F "$build/unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Capture recreation package failed'}
Push-Location "$build/dex"
try { & "$buildTools/aapt.exe" add "$build/unsigned.apk" classes.dex; if($LASTEXITCODE -ne 0){throw 'Capture recreation dex insert failed'} } finally { Pop-Location }
& "$buildTools/zipalign.exe" -f 4 "$build/unsigned.apk" "$build/aligned.apk"
if($LASTEXITCODE -ne 0){throw 'Capture recreation alignment failed'}
& "$buildTools/apksigner.bat" sign --ks "$project/build/debug.keystore" --ks-pass pass:android --key-pass pass:android --out "$build/test.apk" "$build/aligned.apk"
if($LASTEXITCODE -ne 0){throw 'Capture recreation signing failed'}
& $adb -s $Device install -r "$build/test.apk"
if($LASTEXITCODE -ne 0){throw 'Capture recreation fixture install failed'}
$output=& $adb -s $Device shell am instrument -w com.fensoft.c4.recreationtest/.CaptureRecreationInstrumentation
$instrumentExit=$LASTEXITCODE
$output | Write-Output
$output | Set-Content -LiteralPath "$build/last-result.txt" -Encoding UTF8
if($instrumentExit -ne 0 -or !(($output -join "`n") -match 'PASS real recreation preserves pending purge')){throw 'Capture recreation regression failed'}
