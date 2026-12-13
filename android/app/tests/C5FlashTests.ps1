param([string]$JdkPath=$env:JAVA_HOME)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
if(!$JdkPath){$JdkPath=(Get-ChildItem (Join-Path $repo 'tools/jdk') -Directory | Select-Object -First 1).FullName}
$javac = Join-Path $JdkPath 'bin/javac.exe'
$java = Join-Path $JdkPath 'bin/java.exe'
$output = Join-Path ([System.IO.Path]::GetTempPath()) ('C5FlashTests-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $output | Out-Null
$sources = @(
    'android/app/src/com/fensoft/c4/C5FirmwareVersion.java',
    'android/app/src/com/fensoft/c4/C5RomProtocol.java',
    'android/app/src/com/fensoft/c4/C5RomFlasher.java',
    'android/app/tests/com/fensoft/c4/C5RomProtocolTest.java',
    'android/app/tests/com/fensoft/c4/C5FlashSafetyTest.java',
    'android/app/tests/com/fensoft/c4/C5FlashIntegrationTest.java'
) | ForEach-Object { Join-Path $repo $_ }
& $javac -d $output @sources
if ($LASTEXITCODE -ne 0) { throw 'C5 flash test compilation failed' }
foreach ($test in @('C5RomProtocolTest', 'C5FlashSafetyTest', 'C5FlashIntegrationTest')) {
    & $java -cp $output "com.fensoft.c4.$test"
    if ($LASTEXITCODE -ne 0) { throw "$test failed" }
}
