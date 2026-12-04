param([string]$Device='emulator-5554')
$ErrorActionPreference='Stop'
if($Device -ne 'emulator-5554'){throw 'Camera security tests are restricted to emulator-5554.'}
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$platform=Join-Path $workspace 'tools/android-platform/android-10/android.jar'
$buildTools=Join-Path $workspace 'tools/android-build-tools/android-15'
$adb=Join-Path $workspace 'tools/platform-tools/adb.exe'
$env:JAVA_HOME=$jdk; $env:PATH="$jdk/bin;"+$env:PATH
$build=Join-Path $project 'build/camera-security-tests'
$qemu=& $adb -s $Device shell getprop ro.kernel.qemu
if($LASTEXITCODE -ne 0 -or "$qemu".Trim() -ne '1'){throw 'Expected running Android emulator.'}
$targetKey=Join-Path $project 'build/debug.keystore'
if(!(Test-Path -LiteralPath $targetKey)){throw 'Build/install the target debug APK first; this script never installs a release APK.'}
New-Item -ItemType Directory -Force $build | Out-Null
$externalKey=Join-Path $build 'external-test-only.keystore'
if(!(Test-Path -LiteralPath $externalKey)){
    & "$jdk/bin/keytool.exe" -genkeypair -keystore $externalKey -storepass android -keypass android -alias attacker -dname 'CN=Camera Security External Test Only' -keyalg RSA -validity 10000
    if($LASTEXITCODE -ne 0){throw 'External fixture key generation failed'}
}
function Build-Fixture($Name,$Source,$Manifest,$Key){
    $dir=Join-Path $build $Name
    New-Item -ItemType Directory -Force "$dir/classes","$dir/dex" | Out-Null
    [IO.File]::WriteAllText("$dir/AndroidManifest.xml",$Manifest)
    & "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath ($platform+';'+(Join-Path $buildTools 'core-lambda-stubs.jar')) -d "$dir/classes" (Join-Path $PSScriptRoot $Source)
    if($LASTEXITCODE -ne 0){throw "$Name compile failed"}
    $classes=@(Get-ChildItem "$dir/classes" -Filter *.class -Recurse | ForEach-Object FullName)
    & "$buildTools/d8.bat" --min-api 23 --lib $platform --output "$dir/dex" @classes
    if($LASTEXITCODE -ne 0){throw "$Name dex failed"}
    & "$buildTools/aapt.exe" package -f -M "$dir/AndroidManifest.xml" -I $platform -F "$dir/unsigned.apk"
    if($LASTEXITCODE -ne 0){throw "$Name package failed"}
    Push-Location "$dir/dex"
    try { & "$buildTools/aapt.exe" add "$dir/unsigned.apk" classes.dex; if($LASTEXITCODE -ne 0){throw "$Name dex insert failed"} } finally { Pop-Location }
    & "$buildTools/zipalign.exe" -f 4 "$dir/unsigned.apk" "$dir/aligned.apk"
    if($LASTEXITCODE -ne 0){throw "$Name alignment failed"}
    & "$buildTools/apksigner.bat" sign --ks $Key --ks-pass pass:android --key-pass pass:android --out "$dir/test.apk" "$dir/aligned.apk"
    if($LASTEXITCODE -ne 0){throw "$Name signing failed"}
    & $adb -s $Device install -r "$dir/test.apk"
    if($LASTEXITCODE -ne 0){throw "$Name install failed (never uninstall or erase target data)"}
}
$testManifest=@'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.fensoft.c4.cameratest"><uses-sdk android:minSdkVersion="23" android:targetSdkVersion="28"/><instrumentation android:name=".CameraSecurityInstrumentation" android:targetPackage="com.fensoft.c4"/><application android:label="Camera security tests"/></manifest>
'@
$externalManifest=@'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.fensoft.c4.cameraattacker"><uses-sdk android:minSdkVersion="23" android:targetSdkVersion="28"/><uses-permission android:name="com.fensoft.c4.permission.INTERNAL_CAMERA"/><application android:label="Camera external sender test"><receiver android:name=".CameraAttackReceiver" android:exported="true"/></application></manifest>
'@
Build-Fixture 'instrumentation' 'CameraSecurityInstrumentation.java' $testManifest $targetKey
Build-Fixture 'external' 'CameraAttackReceiver.java' $externalManifest $externalKey
# Deny actual camera access for this receiver/lifecycle test, then restore AppOps.
$priorOp=& $adb -s $Device shell appops get com.fensoft.c4 CAMERA
if($LASTEXITCODE -ne 0){throw 'Cannot read prior camera AppOp'}
$priorMode='default'
if(($priorOp -join "`n") -match 'CAMERA:\s*(allow|ignore|deny|default|foreground|errored)'){$priorMode=$Matches[1]}
try {
    & $adb -s $Device shell appops set com.fensoft.c4 CAMERA ignore
    if($LASTEXITCODE -ne 0){throw 'Cannot prevent camera hardware access'}
    $output=& $adb -s $Device shell am instrument -w com.fensoft.c4.cameratest/.CameraSecurityInstrumentation
    $instrumentExit=$LASTEXITCODE
    $output | Write-Output
    $output | Set-Content -LiteralPath "$build/last-result.txt" -Encoding UTF8
    if($instrumentExit -ne 0 -or !(($output -join "`n") -match 'Camera security: 4 cases, 0 failures')){throw 'Camera security regression failed'}
} finally {
    & $adb -s $Device shell appops set com.fensoft.c4 CAMERA $priorMode
    if($LASTEXITCODE -ne 0){throw 'Camera AppOp restoration failed'}
}
