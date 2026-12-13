param([string]$JdkPath='')
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
if(!$JdkPath){$JdkPath=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName}
$build=Join-Path $project ('build/c5-update-tests-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force $build | Out-Null
& "$JdkPath/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -d $build "$project/src/com/fensoft/c4/C5FirmwareVersion.java" "$project/src/com/fensoft/c4/C5UpdatePolicy.java" "$PSScriptRoot/com/fensoft/c4/C5UpdatePolicyTest.java"
if($LASTEXITCODE -ne 0){throw 'C5 update policy compilation failed'}
& "$JdkPath/bin/java.exe" -cp $build com.fensoft.c4.C5UpdatePolicyTest
if($LASTEXITCODE -ne 0){throw 'C5 update policy tests failed'}
