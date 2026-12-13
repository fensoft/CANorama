param([Parameter(Mandatory=$true)][string]$FirmwareBundleDirectory)
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$buildScript=Join-Path $project 'build.ps1'
$fixture=Join-Path ([IO.Path]::GetTempPath()) ('canorama-firmware-build-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force $fixture | Out-Null
Copy-Item -LiteralPath (Resolve-Path -LiteralPath $FirmwareBundleDirectory).Path -Destination (Join-Path $fixture 'firmware') -Recurse
$bundle=Join-Path $fixture 'firmware'
$manifest=Join-Path $bundle 'index.json'
$original=Get-Content -LiteralPath $manifest -Raw
function Assert-Rejected([string]$label,[switch]$DebugBuild){
    $message=''
    try {
        if($DebugBuild){& $buildScript -BuildOnly -JdkPath 'missing-jdk' -FirmwareBundleDirectory $bundle}
        else{& $buildScript -Release -BuildOnly -JdkPath 'missing-jdk' -FirmwareBundleDirectory $bundle}
    } catch {$message=$_.Exception.Message}
    if(!$message -or $message -match 'JDK missing|Release signing:'){throw "Invalid firmware was not rejected before toolchain/signing: $label ($message)"}
    Write-Output "PASS invalid bundle rejected before signing/toolchain: $label"
}
# Missing modern profile must never fall back to a legacy-only APK.
$modern=Join-Path $bundle 'c5-v1.x.bin'
Move-Item -LiteralPath $modern -Destination ($modern+'.saved')
Assert-Rejected 'missing modern image'
Move-Item -LiteralPath ($modern+'.saved') -Destination $modern
$index=$original | ConvertFrom-Json
$index.profiles[0].image_sha256='0'*64
$index | ConvertTo-Json -Depth 10 | Set-Content -LiteralPath $manifest
Assert-Rejected 'image digest mismatch'
Assert-Rejected 'debug rejects any supplied bundle' -DebugBuild
[IO.File]::WriteAllText($manifest,$original,(New-Object Text.UTF8Encoding($false)))
$index=$original | ConvertFrom-Json
$index.profiles | ForEach-Object {$_.version='999.0.0'}
$index | ConvertTo-Json -Depth 10 | Set-Content -LiteralPath $manifest
Assert-Rejected 'firmware and Android versions differ'
[IO.File]::WriteAllText($manifest,$original,(New-Object Text.UTF8Encoding($false)))
Write-Output 'PASS firmware build preflight negative matrix (no signing or compilation)'
# Each expected validator rejection leaves a nonzero native status behind.
# GitHub's pwsh wrapper exits with LASTEXITCODE, even when every assertion passed.
# Reset it only after the complete negative matrix has succeeded; thrown failures
# above still terminate the script and must never be converted into success.
$global:LASTEXITCODE=0
