$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
. (Join-Path $project 'release-metadata.ps1')
$fixture=Join-Path ([IO.Path]::GetTempPath()) ('canorama-metadata-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $fixture | Out-Null
try {
    $manifest=Join-Path $fixture 'AndroidManifest.xml'
    [IO.File]::WriteAllText($manifest,'<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.fensoft.c4" android:versionCode="19" android:versionName="2.3.4"><uses-sdk android:minSdkVersion="23"/></manifest>')
    $version=Get-CanoramaReleaseVersion $manifest
    if($version.VersionName -cne '2.3.4' -or $version.VersionCode -ne 19){throw 'FAIL manifest version must be dynamic'}
    $apk=Join-Path $fixture 'canorama-2.3.4.apk'
    [IO.File]::WriteAllBytes($apk,[byte[]]@(1,2,3,4,255))
    Write-CanoramaReleaseMetadata -ManifestPath $manifest -ApkPath $apk
    $metadata=Get-Content (Join-Path $fixture 'update.json') -Raw | ConvertFrom-Json
    $expected='versionName,versionCode,packageName,minSdk,apkUrl,sha256,sizeBytes,releaseUrl'
    if(($metadata.PSObject.Properties.Name -join ',') -cne $expected){throw 'FAIL metadata schema'}
    # Windows PowerShell reads small JSON integers as Int32; PowerShell 7 uses Int64.
    foreach($field in @('versionCode','minSdk','sizeBytes')){if($metadata.$field -isnot [int] -and $metadata.$field -isnot [long]){throw "FAIL JSON integer field: $field"}}
    if($metadata.versionCode -ne 19 -or $metadata.versionName -cne '2.3.4' -or $metadata.minSdk -ne 23 -or $metadata.packageName -cne 'com.fensoft.c4'){throw 'FAIL typed manifest metadata'}
    if($metadata.apkUrl -cne 'https://github.com/fensoft/CANorama/releases/download/v2.3.4/canorama-2.3.4.apk' -or $metadata.releaseUrl -cne 'https://github.com/fensoft/CANorama/releases/tag/v2.3.4'){throw 'FAIL release URLs'}
    $hash=(Get-FileHash $apk -Algorithm SHA256).Hash.ToLowerInvariant()
    if($metadata.sha256 -cne $hash -or $metadata.sha256 -cnotmatch '^[a-f0-9]{64}$' -or $metadata.sizeBytes -ne 5){throw 'FAIL exact artifact digest/length'}
    if((Get-Content ($apk+'.sha256') -Raw) -cne ($hash+'  canorama-2.3.4.apk'+"`n")){throw 'FAIL checksum format'}
    $rejected=$false
    try {Write-CanoramaReleaseMetadata -ManifestPath $manifest -ApkPath (Join-Path $fixture 'other.apk')}catch{$rejected=$true}
    if(!$rejected){throw 'FAIL incorrect APK basename accepted'}
    [IO.File]::WriteAllText($manifest,([IO.File]::ReadAllText($manifest).Replace('2.3.4','../escape')))
    $rejected=$false
    try {Get-CanoramaReleaseVersion $manifest | Out-Null}catch{$rejected=$true}
    if(!$rejected){throw 'FAIL unsafe version accepted'}
    Write-Output 'PASS dynamic release version, exact signed artifact metadata, URLs, checksum, and invalid input rejection'
} finally {
    $resolved=[IO.Path]::GetFullPath($fixture)
    $tempRoot=[IO.Path]::GetFullPath([IO.Path]::GetTempPath()).TrimEnd('\')+'\'
    if(!$resolved.StartsWith($tempRoot,[StringComparison]::OrdinalIgnoreCase) -or [IO.Path]::GetFileName($resolved) -notmatch '^canorama-metadata-[a-f0-9]{32}$'){throw 'Unsafe fixture cleanup path'}
    Remove-Item -LiteralPath $fixture -Recurse -Force
}
