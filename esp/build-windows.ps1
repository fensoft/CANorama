param([switch]$Test,[string]$Compiler='',[string]$BuildDirectory='')
$ErrorActionPreference='Stop'
$project=$PSScriptRoot
$workspace=Split-Path $project -Parent
$build=if($BuildDirectory){[IO.Path]::GetFullPath($BuildDirectory)}else{Join-Path $project 'build-native'}
New-Item -ItemType Directory -Force $build | Out-Null
if(!$Compiler){
  $zig=Get-ChildItem (Join-Path $workspace 'tools/zig') -Filter zig.exe -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
  if($zig){$Compiler=$zig.FullName}else{$Compiler='g++'}
}
$isZig=(Split-Path $Compiler -Leaf) -eq 'zig.exe'
if($isZig){$env:ZIG_GLOBAL_CACHE_DIR=Join-Path $build 'zig-global';$env:ZIG_LOCAL_CACHE_DIR=Join-Path $build 'zig-local'}
$base=@('-std=c++17','-O1','-g','-Wall','-Wextra','-DMINIZ_NO_ARCHIVE_APIS','-DMINIZ_NO_DEFLATE_APIS','-DMINIZ_NO_ZLIB_COMPATIBLE_NAMES','-DMINIZ_NO_STDIO',"-I$project/core","-I$project/third_party/cjson","-I$project/third_party/miniz")
$sources=@(Get-ChildItem "$project/core" -Filter *.cpp | ForEach-Object FullName)
$cSources=@("$project/third_party/cjson/cJSON.c","$project/third_party/miniz/miniz.c","$project/third_party/miniz/miniz_tinfl.c")
$objects=@()
foreach($source in $cSources){
  $obj=Join-Path $build ((Split-Path $source -Leaf)+'.o');$objects+=$obj
  $cargs=@('-O1','-DMINIZ_NO_ARCHIVE_APIS','-DMINIZ_NO_DEFLATE_APIS','-DMINIZ_NO_ZLIB_COMPATIBLE_NAMES','-DMINIZ_NO_STDIO','-c',$source,'-o',$obj)
  if($isZig){& $Compiler cc @cargs}else{& $Compiler @cargs}
  if($LASTEXITCODE -ne 0){throw "C compilation failed: $source"}
}
$target=if($Test){'core-tests.exe'}else{'can-bridge.exe'}
$entry=if($Test){"$project/tests/core_tests.cpp"}else{"$project/native/main.cpp"}
$cxxargs=$base+$sources+$entry+$objects+@('-o',(Join-Path $build $target),'-lws2_32')
if($isZig){& $Compiler c++ @cxxargs}else{& $Compiler @cxxargs}
if($LASTEXITCODE -ne 0){throw 'C++ compilation failed'}
Write-Output "Built $build/$target"
if($Test){
  # Tests persist replay state: use a fresh directory outside synced build folders.
  $testDirectory=Join-Path ([IO.Path]::GetTempPath()) ('can-core-tests-'+[guid]::NewGuid().ToString('N'))
  New-Item -ItemType Directory $testDirectory | Out-Null
  Push-Location $testDirectory
  try {& (Join-Path $build $target);if($LASTEXITCODE -ne 0){throw 'Core tests failed'}} finally {Pop-Location}
}
