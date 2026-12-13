$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$script=Join-Path $project 'build.ps1'
$fixture=Join-Path ([IO.Path]::GetTempPath()) ('canorama-build-paths-'+[guid]::NewGuid().ToString('N'))
$nested=Join-Path $fixture 'output/assets/firmware'
New-Item -ItemType Directory -Force $nested | Out-Null
$sentinel=Join-Path $nested 'sentinel.txt'
[IO.File]::WriteAllText($sentinel,'preserve')
function Assert-Unsafe([string]$label,[string]$directory,[string]$bundle=''){
    $message=''
    try {& $script -BuildOnly -JdkPath 'missing-jdk' -BuildDirectory $directory -FirmwareBundleDirectory $bundle} catch {$message=$_.Exception.Message}
    if($message -notmatch '^Build assets path:'){throw "FAIL unsafe path must fail before toolchain, signing or deletion: $label ($message)"}
    if((Get-Content -LiteralPath $sentinel -Raw) -cne 'preserve'){throw 'FAIL path guard modified source data'}
    Write-Output "PASS build path rejected before deletion: $label"
}
Assert-Unsafe 'equal to source assets' $project
Assert-Unsafe 'nested below source assets' (Join-Path $project 'assets')
Assert-Unsafe 'normalized source alias' (Join-Path $project 'assets/../')
Assert-Unsafe 'firmware source inside staging' (Join-Path $fixture 'output') $nested
# A directory junction must not alias an otherwise innocuous build path.
$target=Join-Path $fixture 'target'
$alias=Join-Path $fixture 'alias'
New-Item -ItemType Directory -Force $target | Out-Null
New-Item -ItemType Junction -Path $alias -Target $target | Out-Null
Assert-Unsafe 'junction build parent' (Join-Path $alias 'build')
. (Join-Path $project 'build-paths.ps1')
$message=''
try {Assert-CanoramaAssetPaths (Join-Path $fixture 'output') (Join-Path $fixture 'output/assets/nested-source') ''} catch {$message=$_.Exception.Message}
if($message -notmatch '^Build assets path:'){throw 'FAIL staging ancestor of source assets was not rejected'}
Write-Output 'PASS build path rejected before deletion: staging ancestor of source assets'
Write-Output 'PASS all build path guards; source and fixture data preserved'
