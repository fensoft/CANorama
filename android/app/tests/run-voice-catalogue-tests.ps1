param([string]$JdkPath='')
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
if(!$JdkPath){$JdkPath=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName}
$build=Join-Path $project ('build/voice-catalogue-tests-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force $build | Out-Null
& "$JdkPath/bin/javac.exe" -encoding UTF-8 --release 8 -d $build "$project/src/com/fensoft/c4/VoiceCatalogueFilter.java" "$PSScriptRoot/VoiceCatalogueFilterTest.java"
if($LASTEXITCODE -ne 0){throw 'Voice catalogue compilation failed'}
& "$JdkPath/bin/java.exe" -cp $build com.fensoft.c4.VoiceCatalogueFilterTest
if($LASTEXITCODE -ne 0){throw 'Voice catalogue tests failed'}
