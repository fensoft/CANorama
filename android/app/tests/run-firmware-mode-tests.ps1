$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$message=''
try {& (Join-Path $project 'build.ps1') -BuildOnly -JdkPath 'missing-jdk' -FirmwareBundleDirectory (Join-Path $project 'assets')} catch {$message=$_.Exception.Message}
if($message -notmatch '^Development firmware:'){throw "Development must reject embedded firmware before validation/signing/compilation: $message"}
Write-Output 'PASS dev refuses all embedded firmware, even when a bundle is explicitly supplied'
