param([int]$WebPort=8888,[int]$TcpPort=29500,[string]$DataDirectory=(Join-Path $PSScriptRoot 'can-data'))
$ErrorActionPreference='Stop'
$exe=Join-Path $PSScriptRoot 'build-native/can-bridge.exe'
if(!(Test-Path $exe)){& "$PSScriptRoot/build-windows.ps1";if($LASTEXITCODE -ne 0){throw 'Build failed'}}
Write-Host "Web : http://localhost:$WebPort/ ; Android TCP : IP-de-ce-PC:$TcpPort"
& $exe --web $WebPort --tcp $TcpPort --data $DataDirectory
