$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$build=Join-Path $project 'build/dbc-signals-tests'
New-Item -ItemType Directory -Force $build | Out-Null
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -d $build "$project/src/com/fensoft/c4/DbcCatalogue.java" "$project/src/com/fensoft/c4/DbcSignalLearner.java" "$PSScriptRoot/com/fensoft/c4/DbcSignalsTest.java" "$PSScriptRoot/com/fensoft/c4/DbcDecodeTest.java"
if($LASTEXITCODE -ne 0){throw 'DBC signals test compilation failed'}
& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.DbcSignalsTest
if($LASTEXITCODE -ne 0){throw 'DBC signal tests failed'}
& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.DbcDecodeTest
if($LASTEXITCODE -ne 0){throw 'DBC legacy decoding tests failed'}
