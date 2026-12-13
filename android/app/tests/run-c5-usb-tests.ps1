param([string]$JdkPath=$env:JAVA_HOME)
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
if(!$JdkPath){$JdkPath=(Get-ChildItem "$workspace/tools/jdk" -Directory | Select-Object -First 1).FullName}
$build=Join-Path $project 'build/c5-usb-tests';New-Item -ItemType Directory -Force $build | Out-Null
& "$JdkPath/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -d $build "$project/src/com/fensoft/c4/C5UsbReadPump.java" "$PSScriptRoot/com/fensoft/c4/C5UsbReadPumpTest.java"
if($LASTEXITCODE -ne 0){throw 'USB pump compilation failed'}
& "$JdkPath/bin/java.exe" -cp $build com.fensoft.c4.C5UsbReadPumpTest
if($LASTEXITCODE -ne 0){throw 'USB pump tests failed'}
