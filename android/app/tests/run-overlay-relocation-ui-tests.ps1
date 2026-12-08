param([string]$Device='emulator-5554',[switch]$CompileOnly)
$ErrorActionPreference='Stop'
if($Device -notlike 'emulator-*'){throw 'This UI regression is limited to an emulator.'}
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$platform=(Get-ChildItem (Join-Path $workspace 'tools/android-platform') -Recurse -Filter android.jar | Select-Object -First 1).FullName
$buildTools=Join-Path $workspace 'tools/android-build-tools/android-15'
$adb=Join-Path $workspace 'tools/platform-tools/adb.exe'
$env:JAVA_HOME=$jdk;$env:PATH="$jdk/bin;"+$env:PATH
$build=Join-Path $project 'build/overlay-relocation-ui-tests'
New-Item -ItemType Directory -Force "$build/classes","$build/dex" | Out-Null
Copy-Item -LiteralPath $platform -Destination "$build/android.jar" -Force
$platform=Join-Path $build 'android.jar'
$lambdaStubs=Join-Path $build 'core-lambda-stubs.jar'
Copy-Item -LiteralPath (Join-Path $buildTools 'core-lambda-stubs.jar') -Destination $lambdaStubs -Force
$manifest=@'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.fensoft.c4.relocationtest"><uses-sdk android:minSdkVersion="23" android:targetSdkVersion="28"/><instrumentation android:name="com.fensoft.c4.relocationtest.OverlayRelocationInstrumentation" android:targetPackage="com.fensoft.c4"/><application android:label="Overlay relocation tests"/></manifest>
'@
[IO.File]::WriteAllText("$build/AndroidManifest.xml",$manifest)
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath ($platform+';'+$lambdaStubs) -d "$build/classes" "$PSScriptRoot/OverlayRelocationInstrumentation.java"
if($LASTEXITCODE -ne 0){throw 'Overlay relocation test compile failed'}
$classes=@(Get-ChildItem "$build/classes" -Filter *.class -Recurse | ForEach-Object FullName)
& "$buildTools/d8.bat" --min-api 23 --lib $platform --output "$build/dex" @classes
if($LASTEXITCODE -ne 0){throw 'Overlay relocation test dex failed'}
& "$buildTools/aapt.exe" package -f -M "$build/AndroidManifest.xml" -I $platform -F "$build/test-unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Overlay relocation test package failed'}
Push-Location "$build/dex";try{& "$buildTools/aapt.exe" add "$build/test-unsigned.apk" classes.dex;if($LASTEXITCODE -ne 0){throw 'Overlay relocation test dex insert failed'}}finally{Pop-Location}
& "$buildTools/apksigner.bat" sign --ks "$project/build/debug.keystore" --ks-pass pass:android --key-pass pass:android --out "$build/overlay-relocation-ui-tests.apk" "$build/test-unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Overlay relocation test sign failed'}
if($CompileOnly){Write-Output 'PASS overlay relocation instrumentation compiled';return}
& $adb -s $Device install -r "$build/overlay-relocation-ui-tests.apk"
if($LASTEXITCODE -ne 0){throw 'Overlay relocation test install failed'}
$output=& $adb -s $Device shell am instrument -w com.fensoft.c4.relocationtest/.OverlayRelocationInstrumentation
$output | Write-Output
if($LASTEXITCODE -ne 0 -or !($output -match 'PASS overlay settings relocation')){throw 'Overlay relocation regression failed'}
