$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$build=Join-Path $project 'build/cockpit-event-tests'
New-Item -ItemType Directory -Force $build | Out-Null
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -d $build "$project/src/com/fensoft/c4/CockpitNotificationData.java" "$PSScriptRoot/com/fensoft/c4/CockpitNotificationDataTest.java"
if($LASTEXITCODE -ne 0){throw 'Cockpit event tests compilation failed'}
& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.CockpitNotificationDataTest
if($LASTEXITCODE -ne 0){throw 'Cockpit event tests failed'}
