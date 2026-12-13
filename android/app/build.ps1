param(
    [switch]$BuildOnly,
    [switch]$Release,
    [string]$JdkPath=$env:JAVA_HOME,
    [string]$AndroidJar,
    [string]$BuildToolsPath,
    [string]$AdbPath,
    [string]$BuildDirectory,
    [string]$FirmwareBundleDirectory
)
$ErrorActionPreference='Stop'
$project=$PSScriptRoot
. (Join-Path $project 'release-metadata.ps1')
$releaseVersion=Get-CanoramaReleaseVersion (Join-Path $project 'AndroidManifest.xml')
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$build=if($BuildDirectory){[IO.Path]::GetFullPath($BuildDirectory)}else{Join-Path $project 'build'}
. (Join-Path $project 'build-paths.ps1')
Assert-CanoramaAssetPaths $build (Join-Path $project 'assets') $FirmwareBundleDirectory
if(!$Release -and $FirmwareBundleDirectory){throw 'Development firmware: do not supply -FirmwareBundleDirectory; dev retrieves firmware from GitHub.'}
if($Release -and !$FirmwareBundleDirectory){throw 'Release firmware: a complete verified two-profile -FirmwareBundleDirectory is required before signing.'}
if($FirmwareBundleDirectory){
    $FirmwareBundleDirectory=(Resolve-Path -LiteralPath $FirmwareBundleDirectory).Path
    $firmwareValidator=Join-Path $workspace 'esp/package-firmware.py'
    $firmwarePython=Join-Path $workspace 'tools/espressif-c5-v01/python_env/idf5.5_py3.10_env/Scripts/python.exe'
    if(!(Test-Path -LiteralPath $firmwarePython)){$firmwarePython=(Get-Command python -ErrorAction Stop).Source}
    & $firmwarePython $firmwareValidator --verify-bundle $FirmwareBundleDirectory --expected-version $releaseVersion.VersionName
    if($LASTEXITCODE -ne 0){throw 'Firmware bundle validation failed before compilation/signing.'}
}
if($Release){
    . (Join-Path $project 'release-signing.ps1')
    $signing=Get-CanoramaSigningConfiguration
}
$sdk=if($env:ANDROID_SDK_ROOT){$env:ANDROID_SDK_ROOT}else{$env:ANDROID_HOME}
if(!$JdkPath){$JdkPath=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory -ErrorAction SilentlyContinue | Select-Object -First 1).FullName}
if(!$AndroidJar){$AndroidJar=if($sdk){Join-Path $sdk 'platforms/android-29/android.jar'}else{Join-Path $workspace 'tools/android-platform/android-10/android.jar'}}
if(!$BuildToolsPath){$BuildToolsPath=if($sdk){Join-Path $sdk 'build-tools/35.0.0'}else{Join-Path $workspace 'tools/android-build-tools/android-15'}}
if(!$AdbPath){$AdbPath=if($sdk){Join-Path $sdk 'platform-tools/adb.exe'}else{Join-Path $workspace 'tools/platform-tools/adb.exe'}}
if(!$JdkPath -or !(Test-Path -LiteralPath (Join-Path $JdkPath 'bin/javac.exe'))){throw 'JDK missing: set JAVA_HOME or pass -JdkPath (JDK 17).'}
if(!(Test-Path -LiteralPath $AndroidJar)){throw 'Android API 29 missing: install platforms;android-29 or pass -AndroidJar.'}
foreach($tool in @('aapt.exe','d8.bat','zipalign.exe','apksigner.bat','core-lambda-stubs.jar')){if(!(Test-Path -LiteralPath (Join-Path $BuildToolsPath $tool))){throw "Android build-tools 35.0.0 missing $tool; pass -BuildToolsPath or set ANDROID_SDK_ROOT."}}
$jdk=(Resolve-Path -LiteralPath $JdkPath).Path
$platform=(Resolve-Path -LiteralPath $AndroidJar).Path
$buildTools=(Resolve-Path -LiteralPath $BuildToolsPath).Path
$env:JAVA_HOME=$jdk
$env:Path=(Join-Path $jdk 'bin')+';'+$env:Path
if($Release){
    Test-CanoramaSigningConfiguration $signing "$jdk/bin/keytool.exe"
}
New-Item -ItemType Directory -Force "$build\classes", "$build\dex" | Out-Null
# Stage assets independently of tracked sources. A fresh directory prevents stale
# development firmware surviving when a later debug build omits its bundle.
$assetStage=Join-Path $build 'assets'
if(Test-Path -LiteralPath $assetStage){
    Assert-CanoramaAssetPaths $build (Join-Path $project 'assets') $FirmwareBundleDirectory
    Remove-Item -LiteralPath $assetStage -Recurse -Force
}
New-Item -ItemType Directory -Force $assetStage | Out-Null
Get-ChildItem -LiteralPath (Join-Path $project 'assets') -Force | Where-Object Name -NE 'firmware' | Copy-Item -Destination $assetStage -Recurse -Force
if($FirmwareBundleDirectory){
    Copy-Item -LiteralPath $FirmwareBundleDirectory -Destination (Join-Path $assetStage 'firmware') -Recurse
    & $firmwarePython $firmwareValidator --verify-bundle (Join-Path $assetStage 'firmware') --expected-version $releaseVersion.VersionName
    if($LASTEXITCODE -ne 0){throw 'Staged firmware bundle validation failed.'}
}else{Write-Output 'Development build: no embedded ESP firmware; retrieve the matching version from GitHub.'}
$yamlLibrary=Join-Path $project 'libs/snakeyaml-2.7.jar'
$lambdaStubs=Join-Path $buildTools 'core-lambda-stubs.jar'

$sources=@(Get-ChildItem "$project/src/com/fensoft/c4" -Filter *.java | ForEach-Object {$_.FullName})
& "$jdk\bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -cp $yamlLibrary -bootclasspath ($platform+";"+$lambdaStubs) -d "$build\classes" $sources
if($LASTEXITCODE -ne 0){throw 'javac failed'}
$classFiles = @(Get-ChildItem "$build\classes" -Filter *.class -Recurse | ForEach-Object { $_.FullName })
$d8Args=Join-Path $build 'd8-inputs.txt'
$d8Inputs=@('--min-api','23','--lib',$platform,'--output',"$build/dex") + @($classFiles) + @($yamlLibrary)
[IO.File]::WriteAllLines($d8Args,[string[]]$d8Inputs,(New-Object Text.UTF8Encoding($false)))
& "$buildTools\d8.bat" "@$d8Args"
if($LASTEXITCODE -ne 0){throw 'd8 failed'}
# Keep the retired web simulator and design reference in source, out of the APK.
# Preserve aapt's default exclusions as well as licenses/provenance used by the app.
$assetExclusions='!.svn:!.git:!.ds_store:!*.scc:.*:<dir>_*:!CVS:!thumbs.db:!picasa.ini:!*~:!app.js:!index.html:!style.css:!legacy-i18n*:!car-reference.png'
& "$buildTools\aapt.exe" package -f --ignore-assets $assetExclusions -M "$project\AndroidManifest.xml" -S "$project\res" -A $assetStage -I $platform -F "$build\unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'aapt failed'}
Push-Location "$build\dex"
try { & "$buildTools\aapt.exe" add "$build\unsigned.apk" classes.dex; if($LASTEXITCODE -ne 0){throw 'aapt add failed'} } finally { Pop-Location }
& "$buildTools\zipalign.exe" -f 4 "$build\unsigned.apk" "$build\aligned.apk"
if($LASTEXITCODE -ne 0){throw 'zipalign failed'}
if($Release){
    $apk=Join-Path $build ('canorama-'+$releaseVersion.VersionName+'.apk')
    Invoke-CanoramaSigningEnvironment $signing {
        & "$buildTools/apksigner.bat" sign --ks $signing.Key --ks-key-alias $signing.Alias --ks-pass env:CANORAMA_SIGN_STORE_PASSWORD --key-pass env:CANORAMA_SIGN_KEY_PASSWORD --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --out $apk "$build/aligned.apk"
        if($LASTEXITCODE -ne 0){throw 'Release sign failed'}
    }
} else {
    $apk=Join-Path $build 'c4-vts-simulation.apk'
    $key=Join-Path $build 'debug.keystore'
    if(!(Test-Path $key)){ & "$jdk/bin/keytool.exe" -genkeypair -keystore $key -storepass android -keypass android -alias simulator -dname 'CN=Vehicle Simulator' -keyalg RSA -validity 10000; if($LASTEXITCODE -ne 0){throw 'key generation failed'} }
    & "$buildTools/apksigner.bat" sign --ks $key --ks-pass pass:android --key-pass pass:android --out $apk "$build/aligned.apk"
    if($LASTEXITCODE -ne 0){throw 'sign failed'}
}
& "$buildTools/apksigner.bat" verify --verbose --print-certs $apk
if($LASTEXITCODE -ne 0){throw 'verify failed'}
if($FirmwareBundleDirectory){
    & $firmwarePython $firmwareValidator --verify-apk $apk --bundle-dir $FirmwareBundleDirectory --expected-version $releaseVersion.VersionName
    if($LASTEXITCODE -ne 0){throw 'Signed APK firmware assets differ from the verified bundle.'}
}
if($Release){
    Write-CanoramaReleaseMetadata -ManifestPath (Join-Path $project 'AndroidManifest.xml') -ApkPath $apk
}
Write-Output "Built $apk"
# Releases are always build-only, including when -BuildOnly was omitted.
if($Release -or $BuildOnly){return}


# Déploiement par défaut dans l'émulateur Android demandé.
$adb=$AdbPath
if(!(Test-Path -LiteralPath $adb)){throw 'adb missing: install platform-tools or pass -AdbPath.'}
$device=if ($env:C4_DEVICE) { $env:C4_DEVICE } else { 'emulator-5554' }
if ($device -ne 'emulator-5554') { & $adb connect $device }
if($LASTEXITCODE -ne 0){throw 'ADB connection failed'}
& $adb -s $device install -r $apk
if($LASTEXITCODE -ne 0){throw 'APK installation failed'}
Write-Output "Installed on $device"
& $adb -s $device shell am force-stop com.fensoft.c4
if($LASTEXITCODE -ne 0){throw 'App stop failed'}
& $adb -s $device shell am start -n com.fensoft.c4/.MainActivity
if($LASTEXITCODE -ne 0){throw 'App launch failed'}
