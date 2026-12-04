param([switch]$AllVehicles)
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$build=Join-Path $project 'build/dbc-tests'
$library=Join-Path $project 'libs/snakeyaml-2.7.jar'
New-Item -ItemType Directory -Force $build | Out-Null
$sources=@(Get-ChildItem "$project/src/com/fensoft/c4/PsaDbcConverter*.java","$project/src/com/fensoft/c4/DbcCatalogue.java" -ErrorAction SilentlyContinue | ForEach-Object {$_.FullName})
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -cp $library -d $build @sources "$PSScriptRoot/com/fensoft/c4/PsaDbcConverterTest.java"
if($LASTEXITCODE -ne 0){throw 'DBC test compilation failed'}
$extra=@();if($AllVehicles){$extra=@('--all')}
& "$jdk/bin/java.exe" -cp "$build;$library" com.fensoft.c4.PsaDbcConverterTest "$project/assets/psa-re.zip" "$build/B5_LS.CONF.dbc" @extra
if($LASTEXITCODE -ne 0){throw 'DBC tests failed'}
