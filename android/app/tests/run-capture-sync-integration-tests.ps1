param([string]$Device='emulator-5554')
$ErrorActionPreference='Stop'
if($Device -ne 'emulator-5554'){throw 'Capture sync tests are restricted to emulator-5554.'}
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$platform=Join-Path $workspace 'tools/android-platform/android-10/android.jar'
$buildTools=Join-Path $workspace 'tools/android-build-tools/android-15'
$adb=Join-Path $workspace 'tools/platform-tools/adb.exe'
$env:JAVA_HOME=$jdk; $env:PATH="$jdk/bin;"+$env:PATH
$build=Join-Path $project 'build/capture-sync-tests'
$productionClasses=Join-Path $project 'build/classes'
if(!(Test-Path -LiteralPath "$productionClasses/com/fensoft/c4/SimulationService.class")){throw 'Build production classes before this test; the test does not rebuild the APK.'}
$qemu=& $adb -s $Device shell getprop ro.kernel.qemu
if($LASTEXITCODE -ne 0 -or "$qemu".Trim() -ne '1'){throw 'Expected running Android emulator.'}
New-Item -ItemType Directory -Force "$build/classes","$build/dex" | Out-Null
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath ($platform+';'+(Join-Path $buildTools 'core-lambda-stubs.jar')) -cp $productionClasses -d "$build/classes" "$PSScriptRoot/com/fensoft/c4/CaptureSyncIntegrationTest.java"
if($LASTEXITCODE -ne 0){throw 'Capture sync test compilation failed'}
$classes=@(Get-ChildItem "$build/classes",$productionClasses -Filter *.class -Recurse | ForEach-Object FullName)
$inputs=@('--min-api','23','--lib',$platform,'--output',"$build/dex")+$classes+@(Join-Path $project 'libs/snakeyaml-2.7.jar')
$argsFile=Join-Path $build 'd8-inputs.txt'
[IO.File]::WriteAllLines($argsFile,[string[]]$inputs,(New-Object Text.UTF8Encoding($false)))
& "$buildTools/d8.bat" "@$argsFile"
if($LASTEXITCODE -ne 0){throw 'Capture sync test dex generation failed'}
& $adb -s $Device push "$build/dex/classes.dex" /data/local/tmp/c4-capture-sync-tests.dex
if($LASTEXITCODE -ne 0){throw 'Capture sync test push failed'}
$output=& $adb -s $Device shell 'CLASSPATH=/data/local/tmp/c4-capture-sync-tests.dex app_process /system/bin com.fensoft.c4.CaptureSyncIntegrationTest'
$testExit=$LASTEXITCODE
$output | Write-Output
$output | Set-Content -LiteralPath "$build/last-result.txt" -Encoding UTF8
if($testExit -ne 0 -or !(($output -join "`n") -match 'PASS CaptureSyncIntegrationTest')){throw 'Capture sync integration failed; inspect emulator AndroidRuntime logcat'}
