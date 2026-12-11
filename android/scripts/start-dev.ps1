param(
    [Parameter(Mandatory=$true)]
    [ValidateSet('Emulator','Simulator','Both')]
    [string]$Target
)
$ErrorActionPreference='Stop'
$workspace=Split-Path (Split-Path $PSScriptRoot -Parent) -Parent

if($Target -eq 'Both'){
    # One Windows-native command also works with the Agents "Run Primary Task" runner.
    $logs=Join-Path $workspace ("tools/dev-launch/"+$PID)
    New-Item -ItemType Directory -Force $logs | Out-Null
    $children=@()
    foreach($part in @('Emulator','Simulator')){
        $arguments=@('-NoProfile','-ExecutionPolicy','Bypass','-File',('"'+$PSCommandPath+'"'),'-Target',$part)
        $children+=Start-Process -FilePath 'powershell.exe' -ArgumentList $arguments -WorkingDirectory $workspace -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $logs "$part.out.log") -RedirectStandardError (Join-Path $logs "$part.err.log")
    }
    Write-Host 'Lancement : emulateur Android + simulateur CAN.'
    Write-Host 'Atelier CAN : http://localhost:8888/'
    Write-Host "Journaux : $logs"
    foreach($child in $children){$child.WaitForExit();if($child.ExitCode -ne 0){throw "Un lanceur a echoue : consulter $logs"}}
    return
}

if($Target -eq 'Emulator'){
    $env:ANDROID_AVD_HOME=Join-Path $workspace 'tools/android-avd'
    $env:ANDROID_HOME=Join-Path $workspace 'tools/android-sdk'
    $env:ANDROID_SDK_ROOT=$env:ANDROID_HOME
    $emulator=Join-Path $env:ANDROID_HOME 'emulator/emulator.exe'
    $adb=Join-Path $workspace 'tools/platform-tools/adb.exe'
    if(!(Test-Path -LiteralPath $emulator)){throw "Emulateur introuvable : $emulator"}
    if(!(Test-Path -LiteralPath (Join-Path $env:ANDROID_AVD_HOME 'C4_Autoradio.ini'))){throw 'AVD C4_Autoradio introuvable.'}
    if(Test-Path -LiteralPath $adb){
        $devices=& $adb devices
        if($devices -match '^emulator-5554\s'){
            Write-Host 'Emulateur deja lance (emulator-5554).'
            return
        }
    }
    Write-Host 'Demarrage de C4_Autoradio (emulator-5554)...'
    & $emulator -avd C4_Autoradio -port 5554 -gpu swiftshader_indirect -no-snapshot-save -no-audio
    if($LASTEXITCODE -ne 0){throw "L'emulateur a quitte avec le code $LASTEXITCODE."}
    return
}

$existing=$null
try{$existing=Invoke-RestMethod -Uri 'http://127.0.0.1:8888/api/status' -TimeoutSec 2}catch{}
if($existing -and $existing.type -eq 'status' -and $existing.backend -eq 'simulated'){
    Write-Host 'Simulateur CAN deja lance : http://localhost:8888/ (TCP 29500).'
    return
}
$simulator=Join-Path $workspace 'esp/build-native/can-bridge.exe'
if(!(Test-Path -LiteralPath $simulator)){throw 'Simulateur absent. Compiler avec esp/build-windows.ps1.'}
Write-Host 'Atelier CAN : http://localhost:8888/ ; connexion Android TCP : 29500.'
& $simulator --web 8888 --tcp 29500 --web-root (Join-Path $workspace 'esp/web') --data (Join-Path $workspace 'esp/can-data')
if($LASTEXITCODE -ne 0){throw "Le simulateur a quitte avec le code $LASTEXITCODE."}
