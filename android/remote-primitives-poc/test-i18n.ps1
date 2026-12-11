param([string]$JdkPath)
$ErrorActionPreference='Stop'
$workspace=Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
if(!$JdkPath){$JdkPath=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName}
$build=Join-Path $PSScriptRoot ('build/i18n-tests-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force $build | Out-Null
$poc=Join-Path $PSScriptRoot 'helper/src/main/java/com/fensoft/canoramapoc/SecondaryStrings.java'
$sim=Join-Path $workspace 'android/vehicle-simulator/src/com/fensoft/vehiclesim/SecondaryStrings.java'
& "$JdkPath/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -d $build $poc $sim "$PSScriptRoot/SecondaryStringsTest.java" "$workspace/android/vehicle-simulator/tests/SecondaryStringsTest.java"
if($LASTEXITCODE -ne 0){throw 'Secondary locale tests compilation failed'}
foreach($package in @('canoramapoc','vehiclesim')){
    & "$JdkPath/bin/java.exe" -cp $build "com.fensoft.$package.SecondaryStringsTest"
    if($LASTEXITCODE -ne 0){throw "Secondary locale tests failed: $package"}
}
