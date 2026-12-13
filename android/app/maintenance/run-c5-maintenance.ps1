param([Parameter(Mandatory=$true)][string]$Device,[ValidateSet('probe','inspect','flash','verify','health','cache','recovery-check','rom-sync','kernel-lease','owned-probe','recovery-flash','beacon-check')][string]$Mode='probe',[string]$BundleDirectory,[string]$TargetVersion='1.2.0',[string]$ExpectedId,[string]$ExpectedVersion,[string]$ExpectedElf,[string]$ExpectedPartition,[int]$ExpectedRevision,[switch]$ReplaceDevelopmentFirmware,[switch]$NoReset,[switch]$HostReady,[switch]$IdleLines,[switch]$AwaitBoot,[switch]$AwaitReplug,[switch]$ClearPipes,[switch]$DtrReady,[string]$AppBuildDirectory,[switch]$UseInstalledTool)
$ErrorActionPreference='Stop'
$Mode=$Mode.ToLowerInvariant()
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$platform=Join-Path $workspace 'tools/android-platform/android-10/android.jar'
$bt=Join-Path $workspace 'tools/android-build-tools/android-15'
$adb=Join-Path $workspace 'tools/platform-tools/adb.exe'
$env:JAVA_HOME=$jdk;$env:PATH="$jdk/bin;"+$env:PATH
$appBuild=if($AppBuildDirectory){(Resolve-Path -LiteralPath $AppBuildDirectory).Path}else{Join-Path $project 'build/can-subpages'}
$build=Join-Path $project 'build/c5-maintenance'
New-Item -ItemType Directory -Force "$build/classes","$build/dex" | Out-Null
$manifest='<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.fensoft.c4.maintenance"><uses-sdk android:minSdkVersion="23" android:targetSdkVersion="28"/><instrumentation android:name="com.fensoft.c4.C5MaintenanceInstrumentation" android:targetPackage="com.fensoft.c4"/><application android:label="C5 operator maintenance"/></manifest>'
[IO.File]::WriteAllText("$build/AndroidManifest.xml",$manifest)
if(!$UseInstalledTool){
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath ($platform+';'+(Join-Path $bt 'core-lambda-stubs.jar')) -cp "$appBuild/classes" -d "$build/classes" "$PSScriptRoot/C5MaintenanceInstrumentation.java"
if($LASTEXITCODE -ne 0){throw 'Maintenance tool compile failed'}
$classes=@(Get-ChildItem "$build/classes" -Recurse -Filter *.class | ForEach-Object FullName)
& "$bt/d8.bat" --min-api 23 --lib $platform --classpath "$appBuild/classes" --output "$build/dex" @classes
if($LASTEXITCODE -ne 0){throw 'Maintenance dex failed'}
& "$bt/aapt.exe" package -f -M "$build/AndroidManifest.xml" -I $platform -F "$build/unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Maintenance package failed'}
Push-Location "$build/dex";try{& "$bt/aapt.exe" add "$build/unsigned.apk" classes.dex;if($LASTEXITCODE -ne 0){throw 'Maintenance dex insert failed'}}finally{Pop-Location}
& "$bt/apksigner.bat" sign --ks "$project/build/debug.keystore" --ks-pass pass:android --key-pass pass:android --out "$build/c5-maintenance.apk" "$build/unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Maintenance sign failed'}
& $adb -s $Device install --no-incremental -r "$build/c5-maintenance.apk"
if($LASTEXITCODE -ne 0){throw 'Maintenance install failed'}
}
$arguments=@('-s',$Device,'shell','am','instrument','-w','-e','mode',$Mode,'-e','noReset',([string][bool]$NoReset).ToLowerInvariant(),'-e','hostReady',([string][bool]$HostReady).ToLowerInvariant(),'-e','idleLines',([string][bool]$IdleLines).ToLowerInvariant(),'-e','awaitBoot',([string][bool]$AwaitBoot).ToLowerInvariant(),'-e','awaitReplug',([string][bool]$AwaitReplug).ToLowerInvariant(),'-e','clearPipes',([string][bool]$ClearPipes).ToLowerInvariant(),'-e','dtrReady',([string][bool]$DtrReady).ToLowerInvariant())
if($Mode -eq 'health'){$arguments+=@('-e','targetVersion',$TargetVersion)}
if($Mode -in @('flash','verify','cache','recovery-check','recovery-flash')){
 if(!$BundleDirectory){throw 'Local bundle directory required'}
 if($Mode -ne 'cache' -and ($ExpectedId -notmatch '^[0-9a-f]{12}$' -or $ExpectedElf -notmatch '^[0-9a-f]{64}$' -or $ExpectedPartition -notmatch '^[0-9a-f]{64}$' -or $ExpectedVersion -notmatch '^[0-9A-Za-z._-]{1,31}$' -or $ExpectedRevision -notin @(1,100,102))){throw 'Flash requires complete pinned ROM inspection and local bundle.'}
 $python=Join-Path $workspace 'tools/espressif-c5-v01/python_env/idf5.5_py3.10_env/Scripts/python.exe'
 & $python (Join-Path $workspace 'esp/package-firmware.py') --verify-bundle $BundleDirectory --expected-version $TargetVersion
 if($LASTEXITCODE -ne 0){throw 'Local bundle verification failed'}
 $index=Join-Path $BundleDirectory 'index.json';$digest=(Get-FileHash -LiteralPath $index -Algorithm SHA256).Hash.ToLowerInvariant()
 & $adb -s $Device shell mkdir -p /sdcard/Android/data/com.fensoft.c4/files/c5-local-bundle
 foreach($name in @('index.json','c5-v0.1.bin','c5-v1.x.bin')){& $adb -s $Device push (Join-Path $BundleDirectory $name) ('/sdcard/Android/data/com.fensoft.c4/files/c5-local-bundle/'+$name);if($LASTEXITCODE -ne 0){throw 'Local firmware transfer failed'}}
 $arguments+=@('-e','operator','local-build','-e','targetVersion',$TargetVersion,'-e','bundleSha',$digest)
 if($Mode -ne 'cache'){$arguments+=@('-e','expectedId',$ExpectedId,'-e','expectedVersion',$ExpectedVersion,'-e','expectedElf',$ExpectedElf,'-e','expectedPartition',$ExpectedPartition,'-e','expectedRevision',([string]$ExpectedRevision),'-e','replaceDevelopment',([string][bool]$ReplaceDevelopmentFirmware).ToLowerInvariant())}
}
$arguments+='com.fensoft.c4.maintenance/com.fensoft.c4.C5MaintenanceInstrumentation'
& $adb @arguments | Tee-Object -Variable report
& $adb -s $Device pull /sdcard/Android/data/com.fensoft.c4/files/c5-maintenance-result.json "$build/$Mode-result.json"
if(($report -join "`n") -notmatch ('PASS C5 maintenance '+$Mode)){throw 'Maintenance did not complete successfully'}
