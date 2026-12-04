$ErrorActionPreference='Stop'
$workspace=Split-Path (Split-Path (Split-Path $PSScriptRoot -Parent) -Parent) -Parent
$project=Split-Path $PSScriptRoot -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$platform=Join-Path $workspace 'tools/android-platform/android-10/android.jar'
$buildTools=Join-Path $workspace 'tools/android-build-tools/android-15'
$adb=Join-Path $workspace 'tools/platform-tools/adb.exe'
$env:JAVA_HOME=$jdk
$build=Join-Path $project 'build/save-tests'
New-Item -ItemType Directory -Force "$build/classes","$build/dex" | Out-Null
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath $platform -d "$build/classes" "$project/src/com/fensoft/c4/VehicleStore.java" "$PSScriptRoot/com/fensoft/c4/VehicleStoreSaveTest.java"
if($LASTEXITCODE -ne 0){throw 'Test compilation failed'}
$classFiles=@(Get-ChildItem "$build/classes" -Recurse -Filter *.class | ForEach-Object {$_.FullName})
& "$buildTools/d8.bat" --min-api 23 --lib $platform --output "$build/dex" $classFiles
if($LASTEXITCODE -ne 0){throw 'Test dex generation failed'}
# The fixed emulator target prevents these isolated tests from touching a radio.
& $adb -s emulator-5554 push "$build/dex/classes.dex" /data/local/tmp/c4-save-tests.dex
if($LASTEXITCODE -ne 0){throw 'Emulator unavailable'}
$output=& $adb -s emulator-5554 shell 'CLASSPATH=/data/local/tmp/c4-save-tests.dex app_process /system/bin com.fensoft.c4.VehicleStoreSaveTest'
$output | Write-Output
if($LASTEXITCODE -ne 0 -or !($output -match 'PASS VehicleStoreSaveTest')){throw 'VehicleStore save tests failed; inspect emulator AndroidRuntime logcat'}
