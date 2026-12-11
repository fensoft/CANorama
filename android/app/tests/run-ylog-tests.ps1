$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$build=Join-Path $project 'build/ylog-tests'
New-Item -ItemType Directory -Force $build | Out-Null
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -d $build "$project/src/com/fensoft/c4/YLogMaintenance.java" "$PSScriptRoot/com/fensoft/c4/YLogMaintenanceTest.java"
if($LASTEXITCODE -ne 0){throw 'YLog test compilation failed'}
& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.YLogMaintenanceTest
if($LASTEXITCODE -ne 0){throw 'YLog tests failed'}
