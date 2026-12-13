param([ValidateSet('c5-v0.1','c5-v1.x')][string]$Profile='c5-v0.1', [string]$SdkPath='', [string]$BuildDirectory='', [string]$ShortDrive='R:', [switch]$AppOnly, [switch]$KeepDependencyFiles, [ValidatePattern('^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$')][string]$Version='')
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
if(!$SdkPath){$SdkPath=Join-Path $workspace $(if($Profile -eq 'c5-v0.1'){'tools/esp-idf-c5-v01'}else{'tools/esp-idf'})}
if(!(Test-Path "$SdkPath/tools/idf.py")){throw 'SDK ESP32-C5 v0.1 absent : restaurer le snapshot d930a386 (voir README), ou fournir -SdkPath.'}
$legacySdk=(Get-Content "$SdkPath/components/esp_hw_support/port/esp32c5/Kconfig.hw_support" -Raw) -match 'config ESP32C5_REV_MIN_1\s'
if($legacySdk -ne ($Profile -eq 'c5-v0.1')){throw 'SDK silicon revision support does not match -Profile; never lower SDK revision checks.'}
if($legacySdk){
  # Online 5.5 constraints now target v1.x esptool. This isolated environment
  # uses requirements-idf-v01.txt, not those changed online constraints.
  $env:IDF_PYTHON_CHECK_CONSTRAINTS='0'
  # Never inherit a modern exported IDF environment for this silicon profile.
  $env:IDF_TOOLS_PATH=Join-Path $workspace 'tools/espressif-c5-v01'
  $env:IDF_PYTHON_ENV_PATH=Join-Path $env:IDF_TOOLS_PATH 'python_env/idf5.5_py3.10_env'
}else{
  $env:IDF_TOOLS_PATH=Join-Path $workspace 'tools/espressif'
  $env:IDF_PYTHON_ENV_PATH=Join-Path $env:IDF_TOOLS_PATH 'python_env/idf5.5_py3.10_env'
  Remove-Item Env:IDF_PYTHON_CHECK_CONSTRAINTS -ErrorAction SilentlyContinue
}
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
if(!$BuildDirectory){$BuildDirectory=Join-Path $project $(if($legacySdk){'build-idf-v01'}else{'build-idf-v1'})}
$env:CCACHE_DIR=Join-Path $BuildDirectory 'ccache'
$profileDefaults=Join-Path $project ('sdkconfig.'+$Profile)
$defaults=(Join-Path $project 'sdkconfig.defaults')+';'+$profileDefaults
Push-Location $project
$idfAction=if($AppOnly){'app'}else{'build'}
$versionArgs=if($Version){@('-D',('PROJECT_VER='+$Version))}else{@()}
$profileArgs=@('-D',('RT3_C5_LEGACY_PROFILE='+$(if($legacySdk){'ON'}else{'OFF'})))
try {
  if($KeepDependencyFiles){
    & $python "$SdkPath/tools/idf.py" -B $BuildDirectory -D "SDKCONFIG_DEFAULTS=$defaults" @versionArgs @profileArgs reconfigure
    if($LASTEXITCODE -ne 0){throw 'ESP configuration failed'}
    $ninjaAction=if($AppOnly){'app'}else{'all'}
    & ninja -C $BuildDirectory -d keepdepfile $ninjaAction
  }else{& $python "$SdkPath/tools/idf.py" -B $BuildDirectory -D "SDKCONFIG_DEFAULTS=$defaults" @versionArgs @profileArgs $idfAction}
  if($LASTEXITCODE -ne 0){throw 'ESP build failed'}
  if($AppOnly){
    # Validate the permanent loader for both silicon SDKs too, but never put it
    # into application update bundles or produce a LittleFS image in this mode.
    & $python "$SdkPath/tools/idf.py" -B $BuildDirectory bootloader
    if($LASTEXITCODE -ne 0){throw 'Permanent recovery loader build failed'}
  }
  & $python "$project/tests/check_storage_stack.py" --build-dir $BuildDirectory
  if($LASTEXITCODE -ne 0){throw 'ESP storage stack budget failed'}
  & $python "$project/tests/check_miniz_symbols.py" --elf "$BuildDirectory/RT3_CAN_bridge.elf"
  if($LASTEXITCODE -ne 0){throw 'Bundled miniz linked against an incompatible ROM ABI'}
  if($legacySdk){
    $twaiObjdump=(Get-Command riscv32-esp-elf-objdump.exe -ErrorAction Stop).Source
    & $python "$project/compat/c5-v01/esp_driver_twai/tests/check_iram.py" "$BuildDirectory/RT3_CAN_bridge.elf" $twaiObjdump
    if($LASTEXITCODE -ne 0){throw 'Legacy TWAI ISR is not cache-safe in the actual ELF'}
  }
} finally {Pop-Location}
