param([string]$Device='emulator-5554',[string]$AppApk,[string]$BuildDirectory)
$ErrorActionPreference='Stop'
if($Device -notlike 'emulator-*'){throw 'Locale UI tests are restricted to an emulator.'}
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$platform=Join-Path $workspace 'tools/android-platform/android-10/android.jar'
$buildTools=Join-Path $workspace 'tools/android-build-tools/android-15'
$adb=Join-Path $workspace 'tools/platform-tools/adb.exe'
$env:JAVA_HOME=$jdk;$env:PATH="$jdk/bin;"+$env:PATH
$build=if($BuildDirectory){[IO.Path]::GetFullPath($BuildDirectory)}else{Join-Path $project 'build/locale-ui-tests'}
if(!$AppApk){$AppApk=Join-Path $project 'build/c4-vts-simulation.apk'}
New-Item -ItemType Directory -Force "$build/classes","$build/dex" | Out-Null
$manifest=@'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.fensoft.c4.localetest"><uses-sdk android:minSdkVersion="23" android:targetSdkVersion="28"/><instrumentation android:name="com.fensoft.c4.localetest.LocaleInstrumentation" android:targetPackage="com.fensoft.c4"/><application android:label="CANorama locale tests"/></manifest>
'@
[IO.File]::WriteAllText("$build/AndroidManifest.xml",$manifest)
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath ($platform+';'+(Join-Path $buildTools 'core-lambda-stubs.jar')) -d "$build/classes" "$PSScriptRoot/LocaleInstrumentation.java"
if($LASTEXITCODE -ne 0){throw 'Locale UI test compilation failed'}
$classes=@(Get-ChildItem "$build/classes" -Filter *.class -Recurse | ForEach-Object FullName)
& "$buildTools/d8.bat" --min-api 23 --lib $platform --output "$build/dex" @classes
if($LASTEXITCODE -ne 0){throw 'Locale UI test dex failed'}
& "$buildTools/aapt.exe" package -f -M "$build/AndroidManifest.xml" -I $platform -F "$build/test-unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Locale UI test packaging failed'}
Push-Location "$build/dex"
try {& "$buildTools/aapt.exe" add "$build/test-unsigned.apk" classes.dex;if($LASTEXITCODE -ne 0){throw 'Locale UI test dex insertion failed'}}finally{Pop-Location}
& "$buildTools/apksigner.bat" sign --ks "$project/build/debug.keystore" --ks-pass pass:android --key-pass pass:android --out "$build/locale-tests.apk" "$build/test-unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Locale UI test signing failed'}
& $adb -s $Device install -r $AppApk
if($LASTEXITCODE -ne 0){throw 'Updated app installation on emulator failed'}
& $adb -s $Device install -r "$build/locale-tests.apk"
if($LASTEXITCODE -ne 0){throw 'Locale test installation on emulator failed'}
$result=& $adb -s $Device shell am instrument -w com.fensoft.c4.localetest/.LocaleInstrumentation
$result | Write-Output
if($LASTEXITCODE -ne 0 -or !($result -match 'PASS .*native locale UI')){throw 'Native locale UI regression failed'}
