param([string]$SdkPath, [string]$JdkPath, [string]$GradlePath, [switch]$BuildOnly)
$ErrorActionPreference='Stop'
$workspace=Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
if(!$SdkPath){$SdkPath=Join-Path $workspace 'tools/android-poc-sdk'}
if(!$JdkPath){$JdkPath=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName}
if(!$GradlePath){$GradlePath=Join-Path $workspace 'tools/gradle-8.9/bin/gradle.bat'}
$env:JAVA_HOME=$JdkPath
$env:ANDROID_HOME=$SdkPath
$env:ANDROID_USER_HOME=Join-Path $workspace 'tools/android-poc-user'
# Gradle's atomic cache renames fail inside some Dropbox-synchronised directories.
$env:GRADLE_USER_HOME=Join-Path ([IO.Path]::GetTempPath()) 'canorama-poc-gradle'
$env:Path=(Join-Path $JdkPath 'bin')+';'+$env:Path
New-Item -ItemType Directory -Force (Join-Path $PSScriptRoot 'build') | Out-Null
$key=Join-Path $PSScriptRoot 'build/debug.keystore'
if(!(Test-Path -LiteralPath $key)){
    & "$JdkPath/bin/keytool.exe" -genkeypair -keystore $key -storepass android -keypass android -alias poc -dname 'CN=CANorama Primitives POC' -keyalg RSA -validity 10000
    if($LASTEXITCODE -ne 0){throw 'keytool failed'}
}
& $GradlePath -p $PSScriptRoot --project-cache-dir (Join-Path $env:GRADLE_USER_HOME 'project') --no-daemon --console=plain :helper:assembleDebug
if($LASTEXITCODE -ne 0){throw 'Gradle failed'}
Write-Output "APK: $PSScriptRoot/helper/build/outputs/apk/debug/helper-debug.apk"
