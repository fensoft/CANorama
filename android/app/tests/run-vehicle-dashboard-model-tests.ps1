param([string]$DbcPath)
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
if(!$DbcPath){$DbcPath=Join-Path $project 'build/c4-dashboard-presets-tests/B5_LS.CONF.dbc'}
if(!(Test-Path -LiteralPath $DbcPath)){throw 'Generate the canonical DBC with run-c4-dashboard-presets-tests.ps1 first, or pass -DbcPath.'}
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$build=Join-Path $project 'build/vehicle-dashboard-model-tests'
$library=Join-Path $project 'libs/snakeyaml-2.7.jar'
New-Item -ItemType Directory -Force $build | Out-Null
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -cp $library -d $build "$project/src/com/fensoft/c4/DbcCatalogue.java" "$project/src/com/fensoft/c4/VehicleModelSources.java" "$project/src/com/fensoft/c4/DashboardLayout.java" "$project/src/com/fensoft/c4/C4Widgets.java" "$project/src/com/fensoft/c4/PortablePanels.java" "$PSScriptRoot/com/fensoft/c4/VehicleDashboardModelTest.java"
if($LASTEXITCODE -ne 0){throw 'Vehicle model tests compilation failed'}
& "$jdk/bin/java.exe" -cp "$build;$library" com.fensoft.c4.VehicleDashboardModelTest $workspace $DbcPath
if($LASTEXITCODE -ne 0){throw 'Vehicle model tests failed'}
