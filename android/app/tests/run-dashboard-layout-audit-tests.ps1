param([string]$Device='emulator-5554',[ValidateSet('baseline','all')][string]$Mode='all',[string]$OutputDirectory='')
$ErrorActionPreference='Stop'
if($Device -notlike 'emulator-*'){throw 'This UI regression is limited to an emulator.'}
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
$platform=(Get-ChildItem (Join-Path $workspace 'tools/android-platform') -Recurse -Filter android.jar | Select-Object -First 1).FullName
$buildTools=Join-Path $workspace 'tools/android-build-tools/android-15'
$adb=Join-Path $workspace 'tools/platform-tools/adb.exe'
$env:JAVA_HOME=$jdk;$env:PATH="$jdk/bin;"+$env:PATH
$build=Join-Path $project 'build/dashboard-layout-audit-tests'
New-Item -ItemType Directory -Force "$build/classes","$build/dex" | Out-Null
$manifest=@'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.fensoft.c4.layoutaudittest"><uses-sdk android:minSdkVersion="23" android:targetSdkVersion="28"/><instrumentation android:name="com.fensoft.c4.layoutaudittest.DashboardLayoutAuditInstrumentation" android:targetPackage="com.fensoft.c4"/><application android:label="Dashboard layout audit tests"/></manifest>
'@
[IO.File]::WriteAllText("$build/AndroidManifest.xml",$manifest)
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath ($platform+';'+(Join-Path $buildTools 'core-lambda-stubs.jar')) -d "$build/classes" "$PSScriptRoot/DashboardLayoutAuditInstrumentation.java"
if($LASTEXITCODE -ne 0){throw 'Dashboard layout audit test compile failed'}
$classes=@(Get-ChildItem "$build/classes" -Filter *.class -Recurse | ForEach-Object FullName)
& "$buildTools/d8.bat" --min-api 23 --lib $platform --output "$build/dex" @classes
if($LASTEXITCODE -ne 0){throw 'Dashboard layout audit test dex failed'}
& "$buildTools/aapt.exe" package -f -M "$build/AndroidManifest.xml" -I $platform -F "$build/test-unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Dashboard layout audit test package failed'}
Push-Location "$build/dex";try{& "$buildTools/aapt.exe" add "$build/test-unsigned.apk" classes.dex;if($LASTEXITCODE -ne 0){throw 'Dashboard layout audit test dex insert failed'}}finally{Pop-Location}
& "$buildTools/apksigner.bat" sign --ks "$project/build/debug.keystore" --ks-pass pass:android --key-pass pass:android --out "$build/dashboard-layout-audit-tests.apk" "$build/test-unsigned.apk"
if($LASTEXITCODE -ne 0){throw 'Dashboard layout audit test sign failed'}
& $adb -s $Device install -r "$build/dashboard-layout-audit-tests.apk"
if($LASTEXITCODE -ne 0){throw 'Dashboard layout audit test install failed'}
$output=& $adb -s $Device shell am instrument -w -e mode $Mode com.fensoft.c4.layoutaudittest/.DashboardLayoutAuditInstrumentation
$instrumentExit=$LASTEXITCODE
$output | Write-Output
if(-not $OutputDirectory){$OutputDirectory=Join-Path $build ('reports-'+$Mode)}
New-Item -ItemType Directory -Force $OutputDirectory | Out-Null
& $adb -s $Device pull '/sdcard/Android/data/com.fensoft.c4/files/layout-audit/.' $OutputDirectory
if($LASTEXITCODE -ne 0){throw 'Dashboard layout audit report pull failed'}
if($instrumentExit -ne 0 -or !($output -match 'PASS layout audit:')){throw "Dashboard layout audit failed; inspect $OutputDirectory/report.json"}
$report=Get-Content (Join-Path $OutputDirectory 'report.json') -Raw | ConvertFrom-Json
if($report.caseCount -le 0 -or $report.caseCount -ne $report.expectedCaseCount -or $report.violationCount -ne 0 -or $report.harnessFailure){throw 'Dashboard layout audit report is incomplete or failed'}
Write-Output ("Verified {0} layout cases; reports: {1}" -f $report.caseCount,$OutputDirectory)
