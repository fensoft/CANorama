param([Parameter(Mandatory=$true)][string]$JdkPath,[Parameter(Mandatory=$true)][string]$JsonJar)
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$build=Join-Path $project ('build/fav-'+[guid]::NewGuid().ToString('N').Substring(0,8))
New-Item -ItemType Directory -Force $build | Out-Null
if((Get-FileHash -LiteralPath $JsonJar -Algorithm SHA256).Hash -ne '3CF6CD6892E32E2B4C1C39E0F52F5248A2F5B37646FDFBB79A66B46B618414ED'){throw 'Use unmodified org.json json-20240303.jar from Maven Central'}
$sources=@('VoiceCommands','SyncAddress','FavoriteAddressesClient','FavoriteAddressesCache','FavoriteAddressesOutbox') | ForEach-Object {Join-Path $project ('src/com/fensoft/c4/'+$_+'.java')}
& "$JdkPath/bin/javac.exe" -encoding UTF-8 -source 8 -target 8 -cp $JsonJar -d $build $sources "$PSScriptRoot/com/fensoft/c4/FavoriteAddressesTest.java"
if($LASTEXITCODE -ne 0){throw 'Favorite addresses test compilation failed'}
& "$JdkPath/bin/java.exe" -cp ($build+';'+$JsonJar) com.fensoft.c4.FavoriteAddressesTest
if($LASTEXITCODE -ne 0){throw 'Favorite addresses tests failed'}
