$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$build=Join-Path $project 'build/c4-dashboard-presets-tests'
$library=Join-Path $project 'libs/snakeyaml-2.7.jar'
New-Item -ItemType Directory -Force $build | Out-Null
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -cp $library -d $build "$project/src/com/fensoft/c4/PsaDbcConverter.java" "$project/src/com/fensoft/c4/DbcCatalogue.java" "$project/src/com/fensoft/c4/DashboardLayout.java" "$project/src/com/fensoft/c4/C4Widgets.java" "$project/src/com/fensoft/c4/PortablePanels.java" "$PSScriptRoot/com/fensoft/c4/C4DashboardPresetsTest.java"
if($LASTEXITCODE -ne 0){throw 'Preset tests compilation failed'}
& "$jdk/bin/java.exe" -cp "$build;$library" com.fensoft.c4.C4DashboardPresetsTest "$project/assets/psa-re.zip" "$project/assets/dashboard-presets" "$build/B5_LS.CONF.dbc"
if($LASTEXITCODE -ne 0){throw 'C4 preset tests failed'}
& "$PSScriptRoot/generate-dashboard-presets.ps1" -DbcPath "$build/B5_LS.CONF.dbc" -Check
