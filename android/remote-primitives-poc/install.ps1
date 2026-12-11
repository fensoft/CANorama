param([Parameter(Mandatory=$true)][string]$Device)
$ErrorActionPreference='Stop'
$workspace=Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$adb=Join-Path $workspace 'tools/platform-tools/adb.exe'
$apk=Join-Path $PSScriptRoot 'helper/build/outputs/apk/debug/helper-debug.apk'
if(!(Test-Path -LiteralPath $apk)){throw 'Compiler le POC avant installation.'}
& $adb -s $Device get-state
if($LASTEXITCODE -ne 0){throw 'Appareil absent ou non autorisé.'}
& $adb -s $Device install -r $apk
if($LASTEXITCODE -ne 0){throw 'Installation échouée.'}
& $adb -s $Device shell am start -W -n com.fensoft.canoramapoc/.MainActivity
if($LASTEXITCODE -ne 0){throw 'Lancement échoué.'}
