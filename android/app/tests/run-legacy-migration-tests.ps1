param([string]$Device='emulator-5554')
$ErrorActionPreference='Stop'
if($Device -notlike 'emulator-*'){throw 'This UI regression is limited to an emulator.'}
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$platform=(Get-ChildItem (Join-Path $workspace 'tools/android-platform') -Recurse -Filter android.jar | Select-Object -First 1).FullName
$buildTools=Join-Path $workspace 'tools/android-build-tools/android-15'
$adb=Join-Path $workspace 'tools/platform-tools/adb.exe'
$env:JAVA_HOME=$jdk;$env:PATH="$jdk/bin;"+$env:PATH
$build=Join-Path $project 'build/legacy-migration-tests'
New-Item -ItemType Directory -Force "$build/classes","$build/dex" | Out-Null
$manifest=@'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.fensoft.c4.migrationtest"><uses-sdk android:minSdkVersion="23" android:targetSdkVersion="28"/><instrumentation android:name="com.fensoft.c4.migrationtest.LegacyDashboardMigrationInstrumentation" android:targetPackage="com.fensoft.c4"/><application android:label="Legacy migration tests"/></manifest>
'@
[IO.File]::WriteAllText("$build/AndroidManifest.xml",$manifest)
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath ($platform+';'+(Join-Path $buildTools 'core-lambda-stubs.jar')) -d "$build/classes" "$PSScriptRoot/LegacyDashboardMigrationInstrumentation.java"
if($LASTEXITCODE -ne 0){throw 'Legacy migration test compile failed'}
$classes=@(Get-ChildItem "$build/classes" -Filter *.class -Recurse | ForEach-Object FullName)
& "$buildTools/d8.bat" --min-api 23 --lib $platform --output "$build/dex" @classes
if($LASTEXITCODE -ne 0){throw 'Legacy migration test dex failed'}
& "$buildTools/aapt.exe" package -f -M "$build/AndroidManifest.xml" -I $platform -F "$build/test-unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Legacy migration test package failed'}
Push-Location "$build/dex";try{& "$buildTools/aapt.exe" add "$build/test-unsigned.apk" classes.dex;if($LASTEXITCODE -ne 0){throw 'Legacy migration test dex insert failed'}}finally{Pop-Location}
& "$buildTools/apksigner.bat" sign --ks "$project/build/debug.keystore" --ks-pass pass:android --key-pass pass:android --out "$build/legacy-migration-tests.apk" "$build/test-unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Legacy migration test sign failed'}
& $adb -s $Device install -r "$build/legacy-migration-tests.apk"
if($LASTEXITCODE -ne 0){throw 'Legacy migration test install failed'}

$output=& $adb -s $Device shell am instrument -w com.fensoft.c4.migrationtest/.LegacyDashboardMigrationInstrumentation
$output | Write-Output
if($LASTEXITCODE -ne 0 -or !($output -match "PASS: removal")){throw "Legacy migration regression failed"}
