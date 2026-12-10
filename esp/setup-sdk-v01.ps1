param([string]$Python='')
$ErrorActionPreference='Stop'
$workspace=Split-Path $PSScriptRoot -Parent
$sdk=Join-Path $workspace 'tools/esp-idf-c5-v01'
$toolRoot=Join-Path $workspace 'tools/espressif-c5-v01'
$revision='d930a386dae78cfab75f313af3df67921e748fc4'
if(!$Python){$Python=Join-Path $env:LOCALAPPDATA 'Programs/Python/Python310/python.exe'}
if(!(Test-Path -LiteralPath $Python)){throw 'Python 3.10 requis : fournir -Python avec le chemin du Python de base (hors venv).'}
function Check-Exit([string]$message){if($LASTEXITCODE -ne 0){throw $message}}
if(!(Test-Path "$sdk/.git")){
  git init $sdk;Check-Exit 'SDK git init failed'
  git -C $sdk remote add origin https://github.com/espressif/esp-idf.git;Check-Exit 'SDK remote failed'
  git -C $sdk -c http.sslBackend=openssl fetch --depth 1 origin $revision;Check-Exit 'SDK fetch failed'
  git -C $sdk checkout --detach FETCH_HEAD;Check-Exit 'SDK checkout failed'
}
$actual=(& git -C $sdk rev-parse HEAD).Trim()
if($actual -ne $revision){throw "Le SDK existant ne correspond pas au snapshot v0.1 attendu : $actual. Aucun checkout automatique."}
git -C $sdk -c http.sslBackend=openssl submodule update --init --recursive --depth 1 --jobs 8
Check-Exit 'SDK submodules failed'
$env:IDF_PATH=$sdk;$env:IDF_TOOLS_PATH=$toolRoot
$env:IDF_PYTHON_CHECK_CONSTRAINTS='0'
& $Python "$sdk/tools/idf_tools.py" install --targets esp32c5
Check-Exit 'SDK tools installation failed'
$venv=Join-Path $toolRoot 'python_env/idf5.5_py3.10_env'
$venvPython=Join-Path $venv 'Scripts/python.exe'
if(!(Test-Path $venvPython)){& $Python -m venv $venv;Check-Exit 'Python environment creation failed'}
[IO.File]::WriteAllText((Join-Path $venv 'idf_version.txt'),'5.5')
$env:PIP_CONSTRAINT=Join-Path $PSScriptRoot 'requirements-idf-v01.txt'
$env:PIP_INDEX_URL='https://pypi.org/simple'
$env:PIP_DEFAULT_TIMEOUT='20';$env:PIP_RETRIES='1'
$env:PIP_NO_INPUT='1';$env:PIP_DISABLE_PIP_VERSION_CHECK='1'
$env:PIP_NO_CACHE_DIR='1'
& $venvPython -m pip --isolated --disable-pip-version-check install --index-url https://pypi.org/simple --no-cache-dir --only-binary=:all: --no-input --timeout 20 --retries 0 wheel
Check-Exit 'Python wheel installation failed'
& $venvPython -m pip --isolated --disable-pip-version-check install --index-url https://pypi.org/simple --prefer-binary --no-build-isolation --no-cache-dir --no-input --timeout 20 --retries 0 -r "$sdk/tools/requirements/requirements.core.txt" -c "$PSScriptRoot/requirements-idf-v01.txt"
Check-Exit 'SDK Python installation failed'
Write-Output "SDK ESP32-C5 v0.1 pret : $sdk ($revision)"
