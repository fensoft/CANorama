param([switch]$Integration,[string]$FirmwareBundleDirectory)
$ErrorActionPreference='Stop'
$buildScript=Join-Path $PSScriptRoot 'build.ps1'
. (Join-Path $PSScriptRoot 'release-metadata.ps1')
$version=Get-CanoramaReleaseVersion (Join-Path $PSScriptRoot 'AndroidManifest.xml')
$apkName='canorama-'+$version.VersionName+'.apk'
$previous=$env:CANORAMA_KEYSTORE
try {
    $message=''
    try { & $buildScript -Release -BuildOnly -JdkPath 'missing-jdk' } catch { $message=$_.Exception.Message }
    if($message -notmatch 'Release firmware:'){throw "FAIL release must reject absent firmware before signing configuration; got: $message"}
    Write-Output 'PASS release rejects absent firmware before signing configuration'
    $env:CANORAMA_KEYSTORE=Join-Path $PSScriptRoot 'build/missing-release-test.p12'
    if($FirmwareBundleDirectory){
        $message=''
        try { & $buildScript -Release -BuildOnly -JdkPath 'missing-jdk' -FirmwareBundleDirectory $FirmwareBundleDirectory } catch { $message=$_.Exception.Message }
        if($message -notmatch 'Release signing: keystore missing'){throw "FAIL release must reject missing signing configuration before toolchain/compilation; got: $message"}
        Write-Output 'PASS release rejects missing signing configuration before compilation'
    }
    $message=''
    try { & $buildScript -BuildOnly -JdkPath 'missing-jdk' } catch { $message=$_.Exception.Message }
    if($message -notmatch 'JDK missing'){throw "FAIL debug must retain toolchain validation; got: $message"}
    Write-Output 'PASS debug retains existing toolchain validation'
} finally { $env:CANORAMA_KEYSTORE=$previous }
if($Integration){
    if(!$FirmwareBundleDirectory){throw 'Signing integration requires an explicit verified -FirmwareBundleDirectory.'}
    $canonical=Join-Path $PSScriptRoot ('build/'+$apkName)
    $canonicalHash=if(Test-Path -LiteralPath $canonical){(Get-FileHash -LiteralPath $canonical).Hash}else{''}
    $workspace=Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
    $jdk=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName
    $fixture=Join-Path $PSScriptRoot ('build/signing-fixture-'+[guid]::NewGuid().ToString('N'))
    $artifacts=Join-Path $fixture 'artifacts'
    & (Join-Path $PSScriptRoot 'initialize-release-signing.ps1') -SigningDirectory $fixture -JdkPath $jdk
    $key=Join-Path $fixture 'canorama-release.p12'
    $before=(Get-FileHash $key -Algorithm SHA256).Hash
    $refused=$false
    try { & (Join-Path $PSScriptRoot 'initialize-release-signing.ps1') -SigningDirectory $fixture -JdkPath $jdk } catch { $refused=$_.Exception.Message -match 'refusing to overwrite' }
    if(!$refused -or (Get-FileHash $key -Algorithm SHA256).Hash -ne $before){throw 'FAIL initializer must preserve an existing identity'}
    Write-Output 'PASS initializer refuses to overwrite an existing identity'
    $original=@{}
    foreach($name in @('CANORAMA_KEYSTORE','CANORAMA_PASSWORD_FILE','CANORAMA_STORE_PASSWORD','CANORAMA_KEY_PASSWORD','CANORAMA_KEY_ALIAS')){$original[$name]=[Environment]::GetEnvironmentVariable($name,'Process')}
    try {
        $env:CANORAMA_KEYSTORE=$key
        $env:CANORAMA_PASSWORD_FILE=Join-Path $fixture 'password.dpapi'
        $env:CANORAMA_STORE_PASSWORD=$null; $env:CANORAMA_KEY_PASSWORD=$null; $env:CANORAMA_KEY_ALIAS=$null
        . (Join-Path $PSScriptRoot 'release-signing.ps1')
        $config=Get-CanoramaSigningConfiguration
        if($config.Password -isnot [Security.SecureString]){throw 'FAIL DPAPI must return a SecureString'}
        $acl=Get-Acl -LiteralPath $fixture
        $allowed=@([Security.Principal.WindowsIdentity]::GetCurrent().User.Value,'S-1-5-18')
        if(!$acl.AreAccessRulesProtected){throw 'FAIL signing directory must disable ACL inheritance'}
        foreach($rule in $acl.Access){if($rule.IdentityReference.Translate([Security.Principal.SecurityIdentifier]).Value -notin $allowed){throw 'FAIL signing directory ACL includes an unrelated identity'}}
        Write-Output 'PASS fixture credentials decrypt with DPAPI and ACL restricts access to current user and SYSTEM'
        $env:CANORAMA_KEY_PASSWORD='intentionally-wrong-fixture-password'
        $message=''
        try { & $buildScript -Release -BuildOnly -JdkPath $jdk -FirmwareBundleDirectory $FirmwareBundleDirectory } catch { $message=$_.Exception.Message }
        if($message -notmatch 'Release signing: keystore password, private key or alias invalid'){throw "FAIL wrong key password must fail signing preflight; got: $message"}
        $env:CANORAMA_KEY_PASSWORD=$null
        Write-Output 'PASS invalid private-key password rejected before compilation'
        # Deliberately omit -BuildOnly; invalid adb proves that release never deploys.
        & $buildScript -Release -JdkPath $jdk -AdbPath 'missing-adb-must-never-be-used' -BuildDirectory $artifacts -FirmwareBundleDirectory $FirmwareBundleDirectory
        $apk=Join-Path $artifacts $apkName
        $expected=(Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()+'  '+$apkName
        if((Get-Content -LiteralPath ($apk+'.sha256') -Raw).Trim() -ne $expected){throw 'FAIL release checksum mismatch'}
        & $buildScript -BuildOnly -JdkPath $jdk -BuildDirectory $artifacts
        $tools=Join-Path $workspace 'tools/android-build-tools/android-15'
        $releaseReport=(& "$tools/apksigner.bat" verify --verbose --print-certs $apk) -join "`n"
        if($LASTEXITCODE -ne 0){throw 'FAIL fixture release verification'}
        foreach($version in @(1,2,3)){if($releaseReport -notmatch "Verified using v$version scheme .*: true"){throw "FAIL missing signature v$version"}}
        $debugReport=(& "$tools/apksigner.bat" verify --verbose --print-certs (Join-Path $artifacts 'c4-vts-simulation.apk')) -join "`n"
        if($LASTEXITCODE -ne 0){throw 'FAIL debug verification'}
        $releaseFingerprint=[regex]::Match($releaseReport,'certificate SHA-256 digest: (\w+)').Groups[1].Value
        $debugFingerprint=[regex]::Match($debugReport,'certificate SHA-256 digest: (\w+)').Groups[1].Value
        if(!$releaseFingerprint -or !$debugFingerprint -or $releaseFingerprint -eq $debugFingerprint){throw 'FAIL release must use a distinct signing identity'}
        $badging=(& "$tools/aapt.exe" dump badging $apk) -join "`n"
        $expectedVersion="versionCode='$($version.VersionCode)' versionName='$($version.VersionName)'"
        if($LASTEXITCODE -ne 0 -or !$badging.Contains($expectedVersion)){throw 'FAIL release version metadata'}
        $metadata=Get-Content (Join-Path $artifacts 'update.json') -Raw | ConvertFrom-Json
        if($metadata.sha256 -cne (Get-FileHash $apk -Algorithm SHA256).Hash.ToLowerInvariant() -or $metadata.sizeBytes -ne (Get-Item $apk).Length){throw 'FAIL signed APK update metadata'}
        Write-Output "PASS release v1/v2/v3, SHA256, update.json, distinct debug identity, version $($version.VersionName) ($($version.VersionCode)), and no automatic deployment"
        Write-Output "FIXTURE ONLY: test APKs are isolated under $artifacts and are never distribution artifacts."
    } finally {
        foreach($name in $original.Keys){[Environment]::SetEnvironmentVariable($name,$original[$name],'Process')}
        $after=if(Test-Path -LiteralPath $canonical){(Get-FileHash -LiteralPath $canonical).Hash}else{''}
        if($after -ne $canonicalHash){throw 'FAIL signing integration must never overwrite the canonical release APK'}
    }
}
