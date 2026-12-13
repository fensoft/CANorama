param([ValidateSet('c5-v0.1','c5-v1.x')][string]$Profile='c5-v0.1', [string]$Python='')
$ErrorActionPreference='Stop'
if(!$Python){$Python=(Get-Command python -ErrorAction Stop).Source}
$pythonVersion=& $Python -c "import sys; print('%d.%d' % sys.version_info[:2])"
if($LASTEXITCODE -ne 0 -or $pythonVersion.Trim() -ne '3.10'){throw 'These isolated environments require base Python 3.10.'}
$workspace=Split-Path $PSScriptRoot -Parent
$env:PIP_CACHE_DIR=Join-Path $workspace 'tools/pip-cache'
$env:PIP_NO_CACHE_DIR='1';$env:PIP_DISABLE_PIP_VERSION_CHECK='1';$env:PIP_NO_INPUT='1'
if($Profile -eq 'c5-v0.1'){
  & "$PSScriptRoot/setup-sdk-v01.ps1" -Python $Python
  if($LASTEXITCODE -ne 0){throw 'Legacy SDK setup failed'}
  return
}
$sdk=Join-Path $workspace 'tools/esp-idf'
$toolRoot=Join-Path $workspace 'tools/espressif'
$revision='30aaf64524299d3bde422ca9a2848090d1bc5d0f' # Official ESP-IDF v5.5.2.
function Check-Exit([string]$message){if($LASTEXITCODE -ne 0){throw $message}}
# Keep all caches local; never modify a vendor SDK or global Git configuration.
$env:PIP_CACHE_DIR=Join-Path $workspace 'tools/pip-cache'
$env:PIP_NO_CACHE_DIR='1';$env:PIP_DISABLE_PIP_VERSION_CHECK='1';$env:PIP_NO_INPUT='1'
if(!(Test-Path "$sdk/.git")){
  git init $sdk;Check-Exit 'SDK git init failed'
  git -C $sdk remote add origin https://github.com/espressif/esp-idf.git;Check-Exit 'SDK remote failed'
  git -C $sdk -c http.sslBackend=openssl fetch --depth 1 origin $revision;Check-Exit 'SDK fetch failed'
  git -C $sdk checkout --detach FETCH_HEAD;Check-Exit 'SDK checkout failed'
}
$actual=(& git -C $sdk rev-parse HEAD).Trim()
if($actual -ne $revision){throw "Existing SDK is not pinned v5.5.2: $actual. No automatic checkout."}
git -C $sdk -c http.sslBackend=openssl submodule update --init --recursive --depth 1 --jobs 8
Check-Exit 'SDK submodules failed'
$env:IDF_PATH=$sdk;$env:IDF_TOOLS_PATH=$toolRoot
Remove-Item Env:IDF_PYTHON_CHECK_CONSTRAINTS -ErrorAction SilentlyContinue
Remove-Item Env:IDF_PYTHON_ENV_PATH -ErrorAction SilentlyContinue
Remove-Item Env:PIP_CONSTRAINT -ErrorAction SilentlyContinue
& $Python "$sdk/tools/idf_tools.py" install --targets esp32c5
Check-Exit 'SDK tools installation failed'
& $Python "$sdk/tools/idf_tools.py" install-python-env
Check-Exit 'SDK Python installation failed'
Write-Output "SDK ESP32-C5 v1.x ready: $sdk ($revision)"
