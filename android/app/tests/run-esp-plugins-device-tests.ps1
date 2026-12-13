param([Parameter(Mandatory=$true)][string]$Device)
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$platform=Join-Path $workspace 'tools/android-platform/android-10/android.jar'
$buildTools=Join-Path $workspace 'tools/android-build-tools/android-15'
$adb=Join-Path $workspace 'tools/platform-tools/adb.exe'
$env:JAVA_HOME=$jdk;$env:PATH="$jdk/bin;"+$env:PATH
$build=Join-Path $project 'build/esp-plugins-device-tests'
New-Item -ItemType Directory -Force "$build/classes","$build/dex" | Out-Null
$manifest=@'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.fensoft.c4.plugintest"><uses-sdk android:minSdkVersion="24" android:targetSdkVersion="35"/><instrumentation android:name="com.fensoft.c4.plugintest.EspPluginsInstrumentation" android:targetPackage="com.fensoft.c4"/><application android:label="Plugin collection tests"/></manifest>
'@
[IO.File]::WriteAllText("$build/AndroidManifest.xml",$manifest)
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath ($platform+';'+(Join-Path $buildTools 'core-lambda-stubs.jar')) -d "$build/classes" "$PSScriptRoot/EspPluginsInstrumentation.java"
if($LASTEXITCODE -ne 0){throw 'Plugin device tests compile failed'}
$classes=@(Get-ChildItem "$build/classes" -Filter *.class -Recurse | ForEach-Object FullName)
& "$buildTools/d8.bat" --min-api 24 --lib $platform --output "$build/dex" @classes
if($LASTEXITCODE -ne 0){throw 'Plugin device tests dex failed'}
& "$buildTools/aapt.exe" package -f -M "$build/AndroidManifest.xml" -I $platform -F "$build/test-unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Plugin device tests package failed'}
Push-Location "$build/dex";try{& "$buildTools/aapt.exe" add "$build/test-unsigned.apk" classes.dex;if($LASTEXITCODE -ne 0){throw 'Plugin device tests dex insert failed'}}finally{Pop-Location}
& "$buildTools/apksigner.bat" sign --ks "$project/build/debug.keystore" --ks-pass pass:android --key-pass pass:android --out "$build/test.apk" "$build/test-unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Plugin device tests sign failed'}
& $adb -s $Device install -r "$build/test.apk"
if($LASTEXITCODE -ne 0){throw 'Plugin device tests install failed'}
try {
    $output=& $adb -s $Device shell am instrument -w com.fensoft.c4.plugintest/.EspPluginsInstrumentation
    $output | Write-Output
    if($LASTEXITCODE -ne 0 -or !($output -match 'PASS \d+ Android packaged plugin checks')){throw 'Plugin device tests failed'}
} finally {
    & $adb -s $Device uninstall com.fensoft.c4.plugintest | Out-Host
}
