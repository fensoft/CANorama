param([Parameter(Mandatory=$true)][string]$JdkPath)
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$build=Join-Path $project ('build/voice-tests-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force $build | Out-Null
$sources=@('VoiceCommands','VoiceLanguages','VoiceTranslations','VoiceInputGate','VoiceSession','VoiceInformation','VoiceDestinations') | ForEach-Object {Join-Path $project ("src/com/fensoft/c4/"+$_+'.java')}
& "$JdkPath/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -d $build $sources "$PSScriptRoot/VoiceCommandsTest.java" "$PSScriptRoot/VoiceDestinationsTest.java" "$PSScriptRoot/VoiceLanguagesTest.java"
if($LASTEXITCODE -ne 0){throw 'Voice tests compilation failed'}
& "$JdkPath/bin/java.exe" -cp $build com.fensoft.c4.VoiceCommandsTest
if($LASTEXITCODE -ne 0){throw 'Voice tests failed'}
& "$JdkPath/bin/java.exe" -cp $build com.fensoft.c4.VoiceDestinationsTest
if($LASTEXITCODE -ne 0){throw 'Voice destination tests failed'}
& "$JdkPath/bin/java.exe" -cp $build com.fensoft.c4.VoiceLanguagesTest
if($LASTEXITCODE -ne 0){throw 'Voice language tests failed'}
