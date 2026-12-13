param([string]$JdkPath=$env:JAVA_HOME)
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=$JdkPath
if(!$jdk){$jdk=(Get-ChildItem "$workspace/tools/jdk" -Directory | Select-Object -First 1).FullName}
$build=Join-Path $project 'build/c5-recovery-tests';New-Item -ItemType Directory -Force $build | Out-Null
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -d $build "$project/src/com/fensoft/c4/C5RecoveryWire.java" "$PSScriptRoot/com/fensoft/c4/C5RecoveryWireTest.java"
if($LASTEXITCODE -ne 0){throw 'Recovery Java compilation failed'}
& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.C5RecoveryWireTest
if($LASTEXITCODE -ne 0){throw 'Recovery Java tests failed'}
