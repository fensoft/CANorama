$ErrorActionPreference='Stop'
$workspace=Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$compiler=(Get-ChildItem (Join-Path $workspace 'tools/zig') -Filter zig.exe -Recurse | Select-Object -First 1).FullName
$build=Join-Path ([IO.Path]::GetTempPath()) 'can-twai-tx-result-tests'
New-Item -ItemType Directory -Force $build | Out-Null
$warm=Join-Path $workspace 'esp/build-native/zig-global'
$env:ZIG_GLOBAL_CACHE_DIR=if(Test-Path $warm){$warm}else{Join-Path $build 'zig-global'}
$env:ZIG_LOCAL_CACHE_DIR=Join-Path $build 'zig-local'
$target=Join-Path $build 'twai-tx-result-tests.exe'
& $compiler cc -std=c11 -Wall -Wextra -Werror (Join-Path $PSScriptRoot 'twai_tx_result_tests.c') -o $target
if($LASTEXITCODE -ne 0){throw 'TWAI TX result test compilation failed'}
& $target
if($LASTEXITCODE -ne 0){throw 'TWAI TX result tests failed'}
