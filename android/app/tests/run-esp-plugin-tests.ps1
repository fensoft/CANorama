$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$build=Join-Path $project 'build/esp-plugin-tests'
New-Item -ItemType Directory -Force $build | Out-Null
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -d $build "$project/src/com/fensoft/c4/EspPluginTransfer.java" "$project/src/com/fensoft/c4/EspPluginLifecycle.java" "$project/src/com/fensoft/c4/EspPluginCatalogue.java" "$project/src/com/fensoft/c4/EspPluginLog.java" "$PSScriptRoot/com/fensoft/c4/EspPluginTest.java" "$PSScriptRoot/com/fensoft/c4/EspPluginCatalogueTest.java" "$PSScriptRoot/com/fensoft/c4/EspPluginLogTest.java" "$PSScriptRoot/com/fensoft/c4/EspPluginSyncTest.java" "$PSScriptRoot/com/fensoft/c4/EspPluginLifecycleTest.java"
if($LASTEXITCODE -ne 0){throw 'ESP plugin compilation failed'}
& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.EspPluginTest
if($LASTEXITCODE -ne 0){throw 'ESP plugin tests failed'}
& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.EspPluginCatalogueTest
if($LASTEXITCODE -ne 0){throw 'ESP plugin catalogue tests failed'}
& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.EspPluginLogTest
if($LASTEXITCODE -ne 0){throw 'ESP plugin log tests failed'}
& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.EspPluginSyncTest
if($LASTEXITCODE -ne 0){throw 'ESP authoritative plugin sync tests failed'}
& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.EspPluginLifecycleTest
if($LASTEXITCODE -ne 0){throw 'ESP plugin lifecycle tests failed'}
