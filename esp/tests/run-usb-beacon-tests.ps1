$ErrorActionPreference='Stop'
$workspace=Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$compiler=(Get-ChildItem (Join-Path $workspace 'tools/zig') -Filter zig.exe -Recurse | Select-Object -First 1).FullName
$build=Join-Path ([IO.Path]::GetTempPath()) 'can-usb-beacon-tests'
New-Item -ItemType Directory -Force $build | Out-Null
# Reuse the native build's standard-library cache when available.
$warm=Join-Path $workspace 'esp/build-native/zig-global'
$env:ZIG_GLOBAL_CACHE_DIR=if(Test-Path $warm){$warm}else{Join-Path $build 'zig-global'}
$env:ZIG_LOCAL_CACHE_DIR=Join-Path $build 'zig-local'
$target=Join-Path $build 'usb-beacon-tests.exe'
& $compiler c++ -std=c++17 -Wall -Wextra (Join-Path $PSScriptRoot 'usb_beacon_tests.cpp') -o $target
if($LASTEXITCODE -ne 0){throw 'USB beacon test compilation failed'}
& $target
if($LASTEXITCODE -ne 0){throw 'USB beacon tests failed'}
