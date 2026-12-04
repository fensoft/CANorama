param([string]$Device='emulator-5554')
$ErrorActionPreference='Stop'
if($Device -ne 'emulator-5554'){throw 'Updater instrumentation is restricted to emulator-5554.'}
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$platform=Join-Path $workspace 'tools/android-platform/android-10/android.jar'
$bt=Join-Path $workspace 'tools/android-build-tools/android-15'
$adb=Join-Path $workspace 'tools/platform-tools/adb.exe'
$env:JAVA_HOME=$jdk;$env:PATH="$jdk/bin;"+$env:PATH
$build=Join-Path $project 'build/update-android-tests'
New-Item -ItemType Directory -Force "$build/classes","$build/dex","$build/assets","$build/fixture" | Out-Null
$fixture='<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.fensoft.c4" android:versionCode="999999" android:versionName="9.9.9"><uses-sdk android:minSdkVersion="23" android:targetSdkVersion="28"/><application android:label="Updater fixture"/></manifest>'
[IO.File]::WriteAllText("$build/fixture/AndroidManifest.xml",$fixture)
& "$bt/aapt.exe" package -f -M "$build/fixture/AndroidManifest.xml" -I $platform -F "$build/assets/unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Fixture packaging failed'}
& "$bt/apksigner.bat" sign --ks "$project/build/debug.keystore" --ks-pass pass:android --key-pass pass:android --out "$build/assets/fixture.apk" "$build/assets/unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Fixture signing failed'}
$manifest='<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.fensoft.c4.updatertest"><uses-sdk android:minSdkVersion="23" android:targetSdkVersion="28"/><instrumentation android:name="com.fensoft.c4.updatertest.UpdateInstrumentation" android:targetPackage="com.fensoft.c4"/><application android:label="Updater tests"/></manifest>'
[IO.File]::WriteAllText("$build/AndroidManifest.xml",$manifest)
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath ($platform+';'+(Join-Path $bt 'core-lambda-stubs.jar')) -d "$build/classes" "$PSScriptRoot/UpdateInstrumentation.java"
if($LASTEXITCODE -ne 0){throw 'Updater instrumentation compile failed'}
$classes=@(Get-ChildItem "$build/classes" -Recurse -Filter *.class | ForEach-Object FullName)
& "$bt/d8.bat" --min-api 23 --lib $platform --output "$build/dex" @classes
if($LASTEXITCODE -ne 0){throw 'Updater instrumentation dex failed'}
& "$bt/aapt.exe" package -f -M "$build/AndroidManifest.xml" -A "$build/assets" -I $platform -F "$build/unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Updater instrumentation package failed'}
Push-Location "$build/dex"
try{& "$bt/aapt.exe" add "$build/unsigned.apk" classes.dex;if($LASTEXITCODE -ne 0){throw 'Updater instrumentation dex insert failed'}}finally{Pop-Location}
& "$bt/apksigner.bat" sign --ks "$project/build/debug.keystore" --ks-pass pass:android --key-pass pass:android --out "$build/tests.apk" "$build/unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Updater instrumentation sign failed'}
& $adb -s $Device install -r "$build/tests.apk"
if($LASTEXITCODE -ne 0){throw 'Updater instrumentation install failed; target must retain its matching debug signature.'}
$output=& $adb -s $Device shell am instrument -w com.fensoft.c4.updatertest/.UpdateInstrumentation
$output | Write-Output
if($LASTEXITCODE -ne 0 -or !($output -match 'PASS updater Android security')){throw 'Updater instrumentation failed'}
