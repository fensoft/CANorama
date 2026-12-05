$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$build=Join-Path $project 'build/association-rules-tests'
New-Item -ItemType Directory -Force $build | Out-Null
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -d $build "$project/src/com/fensoft/c4/DecodedValueFilter.java" "$project/src/com/fensoft/c4/SignalAssociation.java" "$project/src/com/fensoft/c4/ParkingRadar.java" "$project/src/com/fensoft/c4/RadarPosition.java" "$project/src/com/fensoft/c4/VehicleMeasurements.java" "$project/src/com/fensoft/c4/DbcCatalogue.java" "$PSScriptRoot/com/fensoft/c4/DecodedAssociationTest.java" "$PSScriptRoot/com/fensoft/c4/VehicleMeasurementsTest.java" "$PSScriptRoot/com/fensoft/c4/ParkingRadarTest.java" "$PSScriptRoot/com/fensoft/c4/RadarPositionTest.java"
if($LASTEXITCODE -ne 0){throw 'Association tests compilation failed'}
& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.DecodedAssociationTest
if($LASTEXITCODE -ne 0){throw 'Association tests failed'}
& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.VehicleMeasurementsTest
if($LASTEXITCODE -ne 0){throw 'Vehicle measurement tests failed'}
& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.ParkingRadarTest
if($LASTEXITCODE -ne 0){throw 'Parking radar tests failed'}
& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.RadarPositionTest
if($LASTEXITCODE -ne 0){throw 'Radar position tests failed'}
