param([string]$Device='emulator-5554')
$ErrorActionPreference='Stop'
if($Device -notlike 'emulator-*'){throw 'ADB startup regression is emulator-only.'}
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$platform=(Get-ChildItem (Join-Path $workspace 'tools/android-platform') -Recurse -Filter android.jar | Select-Object -First 1).FullName
$bt=Join-Path $workspace 'tools/android-build-tools/android-15'
$adb=Join-Path $workspace 'tools/platform-tools/adb.exe'
$env:JAVA_HOME=$jdk
$env:PATH="$jdk/bin;"+$env:PATH
$build=Join-Path $project 'build/adb-startup-tests'
New-Item -ItemType Directory -Force "$build/classes","$build/dex" | Out-Null
$manifest='<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.fensoft.c4.adbstartuptest"><uses-sdk android:minSdkVersion="23" android:targetSdkVersion="28"/><instrumentation android:name="com.fensoft.c4.adbstartuptest.AdbStartupInstrumentation" android:targetPackage="com.fensoft.c4"/><application android:label="ADB startup tests"/></manifest>'
[IO.File]::WriteAllText("$build/AndroidManifest.xml",$manifest)
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath ($platform+';'+(Join-Path $bt 'core-lambda-stubs.jar')) -d "$build/classes" "$PSScriptRoot/AdbStartupInstrumentation.java"
if($LASTEXITCODE -ne 0){throw 'Test compile failed'}
$classes=@(Get-ChildItem "$build/classes" -Filter *.class -Recurse | ForEach-Object FullName)
& "$bt/d8.bat" --min-api 23 --lib $platform --output "$build/dex" @classes
if($LASTEXITCODE -ne 0){throw 'Test dex failed'}
& "$bt/aapt.exe" package -f -M "$build/AndroidManifest.xml" -I $platform -F "$build/unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Test package failed'}
Push-Location "$build/dex"
try{& "$bt/aapt.exe" add "$build/unsigned.apk" classes.dex;if($LASTEXITCODE -ne 0){throw 'Test dex insert failed'}}finally{Pop-Location}
& "$bt/apksigner.bat" sign --ks "$project/build/debug.keystore" --ks-pass pass:android --key-pass pass:android --out "$build/tests.apk" "$build/unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Test signing failed'}
& $adb -s $Device install -r "$build/tests.apk"
if($LASTEXITCODE -ne 0){throw 'Test install failed'}
$permission='android.permission.WRITE_SECURE_SETTINGS'
$packageDump=& $adb -s $Device shell dumpsys package com.fensoft.c4
$wasGranted=[bool]($packageDump -match 'android.permission.WRITE_SECURE_SETTINGS: granted=true')
$requested=[bool]($packageDump -match 'android.permission.WRITE_SECURE_SETTINGS')
try {
    # Older APKs lack the requested permission; continue to the meaningful missing-feature assertion.
    if($requested){& $adb -s $Device shell pm revoke com.fensoft.c4 $permission}
    foreach($granted in @('false','true')) {
        if($granted -eq 'true'){
            & $adb -s $Device shell pm grant com.fensoft.c4 $permission
            if($LASTEXITCODE -ne 0){throw 'Test permission grant failed'}
        }
        $output=& $adb -s $Device shell am instrument -w -e granted $granted com.fensoft.c4.adbstartuptest/.AdbStartupInstrumentation
        $output | Write-Output
        if($LASTEXITCODE -ne 0 -or !($output -match 'PASS ADB startup')){throw "ADB startup regression failed (granted=$granted)"}
    }
} finally {
    if($requested){
        if($wasGranted){& $adb -s $Device shell pm grant com.fensoft.c4 $permission}
        else{& $adb -s $Device shell pm revoke com.fensoft.c4 $permission}
        if($LASTEXITCODE -ne 0){throw 'Permission cleanup failed'}
    }
}
