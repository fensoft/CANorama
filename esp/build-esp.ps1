param([string]$SdkPath='', [string]$BuildDirectory='', [string]$ShortDrive='R:', [switch]$AppOnly)
$ErrorActionPreference='Stop'
$project=$PSScriptRoot
$workspace=Split-Path $project -Parent
if(!$SdkPath){if($env:IDF_PATH){$SdkPath=$env:IDF_PATH}else{$SdkPath=Join-Path $workspace 'tools/esp-idf'}}
if(!(Test-Path "$SdkPath/tools/idf.py")){throw 'ESP-IDF >=5.5.2 requis. Définir IDF_PATH ou utiliser -SdkPath.'}
if(!$env:IDF_TOOLS_PATH -and (Test-Path (Join-Path $workspace 'tools/espressif'))){$env:IDF_TOOLS_PATH=Join-Path $workspace 'tools/espressif'}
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
if(!$BuildDirectory){$BuildDirectory=Join-Path $project 'build-idf'}
Push-Location $project
$idfAction=if($AppOnly){'app'}else{'build'}
try {& $python "$SdkPath/tools/idf.py" -B $BuildDirectory $idfAction;if($LASTEXITCODE -ne 0){throw 'ESP build failed'}} finally {Pop-Location}
