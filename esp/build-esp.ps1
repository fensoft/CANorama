param([string]$SdkPath='', [string]$BuildDirectory='', [string]$ShortDrive='R:', [switch]$AppOnly, [switch]$KeepDependencyFiles)
$ErrorActionPreference='Stop'
$project=$PSScriptRoot
$workspace=Split-Path $project -Parent
# Image builders spawn pip too. Keep caches writable in restricted environments.
$env:PIP_CACHE_DIR=Join-Path $project 'build-pip-cache'
$env:PIP_NO_CACHE_DIR='1'
$env:PIP_DISABLE_PIP_VERSION_CHECK='1'
$env:PIP_NO_INPUT='1'
$env:PIP_DEFAULT_TIMEOUT='20'
$env:PIP_RETRIES='1'
if(!$SdkPath){$SdkPath=Join-Path $workspace 'tools/esp-idf-c5-v01'}
if(!(Test-Path "$SdkPath/tools/idf.py")){throw 'SDK ESP32-C5 v0.1 absent : restaurer le snapshot d930a386 (voir README), ou fournir -SdkPath.'}
$legacySdk=(Get-Content "$SdkPath/components/esp_hw_support/port/esp32c5/Kconfig.hw_support" -Raw) -match 'config ESP32C5_REV_MIN_1\s'
if($legacySdk){
  # Online 5.5 constraints now target v1.x esptool. This isolated environment
  # uses requirements-idf-v01.txt, not those changed online constraints.
  $env:IDF_PYTHON_CHECK_CONSTRAINTS='0'
  # Never inherit a modern exported IDF environment for this silicon profile.
  $env:IDF_TOOLS_PATH=Join-Path $workspace 'tools/espressif-c5-v01'
  $env:IDF_PYTHON_ENV_PATH=Join-Path $env:IDF_TOOLS_PATH 'python_env/idf5.5_py3.10_env'
}elseif(!$env:IDF_TOOLS_PATH -and (Test-Path (Join-Path $workspace 'tools/espressif'))){$env:IDF_TOOLS_PATH=Join-Path $workspace 'tools/espressif'}
$env:IDF_PATH=$SdkPath
$python=$env:IDF_PYTHON_ENV_PATH
if($python){$python=Join-Path $python 'Scripts/python.exe'}else{
  $toolRoot=if($env:IDF_TOOLS_PATH){$env:IDF_TOOLS_PATH}else{Join-Path $env:USERPROFILE '.espressif'}
  $candidate=Get-ChildItem (Join-Path $toolRoot 'python_env') -Directory -Filter 'idf5.5*' -ErrorAction SilentlyContinue | Select-Object -First 1
  if($candidate){$python=Join-Path $candidate.FullName 'Scripts/python.exe'}else{$python='python'}
}
$exports=& $python "$SdkPath/tools/idf_tools.py" export --format key-value
if($LASTEXITCODE -ne 0){throw 'Outils ESP-IDF manquants; exécuter install.ps1 esp32c5 dans le SDK.'}
foreach($line in $exports){if($line -match '^([A-Z_0-9]+)=(.*)$'){
  $exportName=$matches[1];$exportValue=$matches[2]
  if($exportName -eq 'PATH'){$exportValue=$exportValue.Replace('%PATH%',$env:PATH).Replace('$PATH',$env:PATH)}
  [Environment]::SetEnvironmentVariable($exportName,$exportValue,'Process')
}}
# GCC's own relative multilib paths can exceed MAX_PATH in a Dropbox checkout.
# Export from the installed SDK identity first, then shorten its paths for GCC.
if($env:OS -eq 'Windows_NT' -and $SdkPath.StartsWith($workspace,[StringComparison]::OrdinalIgnoreCase) -and $SdkPath.Length -gt 40){
  if($ShortDrive -notmatch '^[A-Za-z]:$'){throw '-ShortDrive doit être une lettre, par exemple R:'}
  $substExe=Join-Path $env:SystemRoot 'System32/subst.exe'
  $mapping=@(& $substExe) | Where-Object { $_.StartsWith($ShortDrive+'\:',[StringComparison]::OrdinalIgnoreCase) } | Select-Object -First 1
  if($mapping){
    $target=($mapping -split '=>',2)[1].Trim().TrimEnd('\','/')
    if(!$target.Equals($workspace.TrimEnd('\','/'),[StringComparison]::OrdinalIgnoreCase)){throw "$ShortDrive est déjà utilisé. Choisir -ShortDrive S:"}
  }elseif(Test-Path ($ShortDrive+'/')){throw "$ShortDrive est déjà utilisé. Choisir -ShortDrive S:"}else{
    & $substExe $ShortDrive $workspace
    if($LASTEXITCODE -ne 0){throw 'Impossible de raccourcir les chemins du SDK avec subst'}
  }
  $shortRoot=$ShortDrive+'/'
  foreach($name in @('PATH','IDF_PATH','IDF_TOOLS_PATH','IDF_PYTHON_ENV_PATH','ESP_ROM_ELF_DIR','OPENOCD_SCRIPTS')){
    $value=[Environment]::GetEnvironmentVariable($name,'Process')
    if($value){$value=$value.Replace($workspace+'\',$shortRoot).Replace($workspace+'/',$shortRoot);[Environment]::SetEnvironmentVariable($name,$value,'Process')}
  }
  $SdkPath=$shortRoot+$SdkPath.Substring($workspace.Length).TrimStart('\','/')
  $python=$python.Replace($workspace+'\',$shortRoot).Replace($workspace+'/',$shortRoot)
  $env:IDF_PATH=$SdkPath
  Write-Host "SDK via $ShortDrive pour les chemins GCC longs (mapping local réutilisable)."
}
if(!$BuildDirectory){$BuildDirectory=Join-Path $project $(if($legacySdk){'build-idf-v01'}else{'build-idf'})}
Push-Location $project
$idfAction=if($AppOnly){'app'}else{'build'}
try {
  if($KeepDependencyFiles){
    & $python "$SdkPath/tools/idf.py" -B $BuildDirectory reconfigure
    if($LASTEXITCODE -ne 0){throw 'ESP configuration failed'}
    $ninjaAction=if($AppOnly){'app'}else{'all'}
    & ninja -C $BuildDirectory -d keepdepfile $ninjaAction
  }else{& $python "$SdkPath/tools/idf.py" -B $BuildDirectory $idfAction}
  if($LASTEXITCODE -ne 0){throw 'ESP build failed'}
} finally {Pop-Location}
