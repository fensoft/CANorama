param([switch]$BuildOnly)
$ErrorActionPreference='Stop'
$project=$PSScriptRoot
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools\jdk') -Directory | Select-Object -First 1).FullName
$platform=(Get-ChildItem (Join-Path $workspace 'tools\android-platform') -Recurse -Filter android.jar | Select-Object -First 1).FullName
$buildTools=Join-Path $workspace 'tools\android-build-tools\android-15'
$env:JAVA_HOME=$jdk
$env:Path=(Join-Path $jdk 'bin')+';'+$env:Path
$build=Join-Path $project 'build'; New-Item -ItemType Directory -Force "$build\classes", "$build\dex" | Out-Null
& "$jdk\bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath ($platform+";"+(Join-Path $buildTools "core-lambda-stubs.jar")) -d "$build\classes" "$project\src\com\fensoft\vehiclesim\MainActivity.java" "$project\src\com\fensoft\vehiclesim\SecondaryStrings.java" "$project\src\com\fensoft\vehiclesim\SecondaryI18n.java" "$project\src\com\qf\vehicle\entity\RadarState.java"
if($LASTEXITCODE -ne 0){throw 'javac failed'}
$classFiles = @(Get-ChildItem "$build\classes" -Filter *.class -Recurse | ForEach-Object { $_.FullName })
& "$buildTools\d8.bat" --min-api 23 --lib $platform --output "$build\dex" $classFiles
if($LASTEXITCODE -ne 0){throw 'd8 failed'}
& "$buildTools\aapt.exe" package -f -M "$project\AndroidManifest.xml" -A "$project\assets" -I $platform -F "$build\unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'aapt failed'}
Push-Location "$build\dex"
try { & "$buildTools\aapt.exe" add "$build\unsigned.apk" classes.dex; if($LASTEXITCODE -ne 0){throw 'aapt add failed'} } finally { Pop-Location }
& "$buildTools\zipalign.exe" -f 4 "$build\unsigned.apk" "$build\aligned.apk"
if($LASTEXITCODE -ne 0){throw 'zipalign failed'}
$key=Join-Path $build 'debug.keystore'
if(!(Test-Path $key)){ & "$jdk\bin\keytool.exe" -genkeypair -keystore $key -storepass android -keypass android -alias simulator -dname 'CN=Vehicle Simulator' -keyalg RSA -validity 10000; if($LASTEXITCODE -ne 0){throw 'key generation failed'} }
& "$buildTools\apksigner.bat" sign --ks $key --ks-pass pass:android --key-pass pass:android --out "$build\vehicle-simulator.apk" "$build\aligned.apk"
if($LASTEXITCODE -ne 0){throw 'sign failed'}
& "$buildTools\apksigner.bat" verify "$build\vehicle-simulator.apk"
if($LASTEXITCODE -ne 0){throw 'verify failed'}
Write-Output "Built $build\vehicle-simulator.apk"
