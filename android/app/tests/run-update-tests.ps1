param([string]$JdkPath=$env:JAVA_HOME)
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$jdk=if($JdkPath){$JdkPath}else{(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName}
$build=Join-Path $project 'build/update-tests'
New-Item -ItemType Directory -Force $build | Out-Null
$policy=Join-Path $project 'src/com/fensoft/c4/UpdatePolicy.java'
if(!(Test-Path $policy)){throw 'RED: Updater policy is missing'}
& "$jdk/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -d $build $policy "$project/src/com/fensoft/c4/ApkUpdateEngine.java" "$project/src/com/fensoft/c4/ApkUpdateForeground.java" "$PSScriptRoot/com/fensoft/c4/ApkUpdateForegroundTest.java" "$project/src/com/fensoft/c4/ApkUpdateHttp.java" "$PSScriptRoot/com/fensoft/c4/ApkUpdateHttpTest.java" "$PSScriptRoot/com/fensoft/c4/UpdatePolicyTest.java" "$PSScriptRoot/com/fensoft/c4/ApkUpdateEngineTest.java"
if($LASTEXITCODE -ne 0){throw 'Update policy test compilation failed'}
& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.UpdatePolicyTest
if($LASTEXITCODE -ne 0){throw 'Update policy tests failed'}

& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.ApkUpdateEngineTest
if($LASTEXITCODE -ne 0){throw 'APK lifecycle tests failed'}

& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.ApkUpdateHttpTest
if($LASTEXITCODE -ne 0){throw 'APK HTTP tests failed'}

& "$jdk/bin/java.exe" -cp $build com.fensoft.c4.ApkUpdateForegroundTest
if($LASTEXITCODE -ne 0){throw 'APK foreground lifecycle tests failed'}
