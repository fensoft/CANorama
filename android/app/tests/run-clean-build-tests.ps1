param(
    [Parameter(Mandatory=$true)][string]$JdkPath,
    [Parameter(Mandatory=$true)][string]$AndroidJar,
    [Parameter(Mandatory=$true)][string]$BuildToolsPath
)
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$run=Join-Path $project ('build/clean-build-'+[guid]::NewGuid().ToString('N'))
$origin=Join-Path $run 'source'
# Exercise ordinary Windows folder names with spaces and non-ASCII characters.
$clone=Join-Path $run ("clone space-"+[char]0xE9)
$app=Join-Path $origin 'android/app'
New-Item -ItemType Directory -Force $app | Out-Null
# Snapshot only checked-in Android inputs. No build products, keys or SDKs.
foreach($item in Get-ChildItem -LiteralPath $project -Force){
    if($item.Name -in @('build','.git')){continue}
    Copy-Item -LiteralPath $item.FullName -Destination $app -Recurse
}
Copy-Item -LiteralPath (Join-Path $workspace '.gitignore') -Destination $origin
Copy-Item -LiteralPath (Join-Path $workspace '.gitattributes') -Destination $origin
Copy-Item -LiteralPath (Join-Path $workspace 'LICENSE') -Destination $origin
& git -C $origin init --quiet
if($LASTEXITCODE -ne 0){throw 'Fixture repository initialization failed'}
& git -C $origin add -- .
if($LASTEXITCODE -ne 0){throw 'Fixture staging failed'}
& git -C $origin -c user.name='CANorama build test' -c user.email='build@example.invalid' -c commit.gpgsign=false commit --quiet -m 'Clean source fixture'
if($LASTEXITCODE -ne 0){throw 'Fixture commit failed'}
& git clone --quiet --no-hardlinks $origin $clone
if($LASTEXITCODE -ne 0){throw 'Clean clone failed'}
if(Test-Path (Join-Path $clone 'android/app/build')){throw 'Clone unexpectedly contains build artifacts'}
$cloneApp=Join-Path $clone 'android/app'
$provenance=Get-Content -LiteralPath (Join-Path $cloneApp 'assets/psa-re-provenance.json') -Raw | ConvertFrom-Json
$pinned=@{
    'assets/psa-re.zip'=$provenance.sha256
    'assets/dbc/comfort-embedded.dbc'=$provenance.embedded_dbc_sha256
    'libs/snakeyaml-2.7.jar'=$provenance.yaml_library.sha256
}
foreach($relative in $pinned.Keys){if((Get-FileHash -LiteralPath (Join-Path $cloneApp $relative) -Algorithm SHA256).Hash -ne $pinned[$relative]){throw "Pinned input changed in Git clone: $relative"}}
$script=Join-Path $clone 'android/app/build.ps1'
& $script -BuildOnly -JdkPath $JdkPath -AndroidJar $AndroidJar -BuildToolsPath $BuildToolsPath
if($LASTEXITCODE -ne 0){throw 'Clean source build failed'}
$apk=Join-Path $clone 'android/app/build/c4-vts-simulation.apk'
if(!(Test-Path $apk)){throw 'Clean build did not produce an APK'}
# Legacy aapt dump mishandles absolute Unicode arguments on Windows. The same
# APK can be inspected by its relative name from its actual output directory.
Push-Location -LiteralPath (Split-Path $apk -Parent)
try {$badging=& (Join-Path $BuildToolsPath 'aapt.exe') dump badging (Split-Path $apk -Leaf)}finally{Pop-Location}
if($LASTEXITCODE -ne 0){throw 'Clean APK inspection failed'}
. (Join-Path $cloneApp 'release-metadata.ps1')
$version=Get-CanoramaReleaseVersion (Join-Path $cloneApp 'AndroidManifest.xml')
$expectedVersion="versionCode='$($version.VersionCode)' versionName='$($version.VersionName)'"
if(!(($badging -join "`n").Contains($expectedVersion))){throw 'Unexpected version in clean APK'}
if(!($badging -match "application-label:'CANorama'")){throw 'Unexpected clean APK identity'}
Write-Output "PASS clean Git clone builds CANorama $($version.VersionName) ($($version.VersionCode)) with external toolchains"
Write-Output "Clean clone: $clone"
