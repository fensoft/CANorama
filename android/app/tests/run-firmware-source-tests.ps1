param([string]$JdkPath=$env:JAVA_HOME)
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
if(!$JdkPath){$JdkPath=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName}
$build=Join-Path $project 'build/firmware-source-tests'
New-Item -ItemType Directory -Force $build | Out-Null
$sources=@('CanConnectionOptions','C5ReleaseCatalog','C5FirmwareRepository','C5FirmwareVersion','C5UpdatePolicy','C5RomProtocol','C5RomFlasher') | ForEach-Object {Join-Path $project ('src/com/fensoft/c4/'+$_+'.java')}
& "$JdkPath/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -d $build @sources "$PSScriptRoot/com/fensoft/c4/C5FirmwareRepositoryTest.java" "$PSScriptRoot/com/fensoft/c4/C5ReleaseCatalogTest.java" "$PSScriptRoot/com/fensoft/c4/CanConnectionOptionsTest.java"
if($LASTEXITCODE -ne 0){throw 'Firmware repository test compilation failed'}
& "$JdkPath/bin/java.exe" -cp $build com.fensoft.c4.C5FirmwareRepositoryTest
if($LASTEXITCODE -ne 0){throw 'Firmware repository tests failed'}

& "$JdkPath/bin/java.exe" -cp $build com.fensoft.c4.C5ReleaseCatalogTest
if($LASTEXITCODE -ne 0){throw 'Firmware catalog tests failed'}

& "$JdkPath/bin/java.exe" -cp $build com.fensoft.c4.CanConnectionOptionsTest
if($LASTEXITCODE -ne 0){throw 'USB/TCP options tests failed'}
