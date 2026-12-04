$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$platform=Join-Path $workspace 'tools/android-platform/android-10/android.jar'
$buildTools=Join-Path $workspace 'tools/android-build-tools/android-15'
$env:JAVA_HOME=$jdk
$build=Join-Path $project 'build/dbc-sync-tests'
New-Item -ItemType Directory -Force "$build/classes","$build/dex" | Out-Null
$sources=@(Get-ChildItem "$project/src/com/fensoft/c4/DbcUploadStore.java","$project/src/com/fensoft/c4/SyncAddress.java" -ErrorAction SilentlyContinue | ForEach-Object {$_.FullName})
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath $platform -d "$build/classes" @sources "$PSScriptRoot/com/fensoft/c4/DbcUploadStoreTest.java"
if($LASTEXITCODE -ne 0){throw 'DBC upload test compilation failed'}
$classes=@(Get-ChildItem "$build/classes" -Filter *.class -Recurse | ForEach-Object {$_.FullName})
& "$buildTools/d8.bat" --min-api 23 --lib $platform --output "$build/dex" $classes
if($LASTEXITCODE -ne 0){throw 'DBC upload test dex generation failed'}
$adb=Join-Path $workspace 'tools/platform-tools/adb.exe'
& $adb -s emulator-5554 push "$build/dex/classes.dex" /data/local/tmp/c4-dbc-sync-tests.dex
if($LASTEXITCODE -ne 0){throw 'Emulator unavailable'}
$output=& $adb -s emulator-5554 shell 'CLASSPATH=/data/local/tmp/c4-dbc-sync-tests.dex app_process /system/bin com.fensoft.c4.DbcUploadStoreTest'
$output | Write-Output
if($LASTEXITCODE -ne 0 -or !($output -match 'PASS DbcUploadStoreTest')){throw 'DBC upload tests failed'}
