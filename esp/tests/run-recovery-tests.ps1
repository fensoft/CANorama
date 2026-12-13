$ErrorActionPreference='Stop'
$workspace=Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$build=Join-Path $workspace 'esp/build-recovery-tests'
New-Item -ItemType Directory -Force $build | Out-Null
$env:ZIG_GLOBAL_CACHE_DIR=Join-Path $build 'zig-global';$env:ZIG_LOCAL_CACHE_DIR=Join-Path $build 'zig-local'
$zig=(Get-ChildItem "$workspace/tools/zig" -Filter zig.exe -Recurse | Select-Object -First 1).FullName
& $zig cc -std=c11 -O1 -UNDEBUG -Wall -Wextra -Werror "$PSScriptRoot/recovery_tests.c" "$workspace/esp/recovery/recovery.c" -o "$build/recovery-tests.exe"
if($LASTEXITCODE -ne 0){throw 'Recovery compilation failed'}
& "$build/recovery-tests.exe"
if($LASTEXITCODE -ne 0){throw 'Recovery tests failed'}
