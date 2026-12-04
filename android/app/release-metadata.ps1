# Pure release metadata helpers: no signing configuration or credentials are read.
function Get-CanoramaReleaseVersion {
    param([Parameter(Mandatory=$true)][string]$ManifestPath)
    [xml]$manifest=Get-Content -LiteralPath $ManifestPath -Raw
    $ns='http://schemas.android.com/apk/res/android'
    $name=$manifest.manifest.GetAttribute('versionName',$ns)
    $codeText=$manifest.manifest.GetAttribute('versionCode',$ns)
    $minText=$manifest.manifest.'uses-sdk'.GetAttribute('minSdkVersion',$ns)
    $code=0
    if($name -cnotmatch '^\d+\.\d+\.\d+$' -or ![int]::TryParse($codeText,[ref]$code) -or $code -le 0){throw 'Invalid release manifest version.'}
    if($manifest.manifest.GetAttribute('package') -cne 'com.fensoft.c4' -or $minText -cne '23'){throw 'Unexpected release package or minimum SDK.'}
    [pscustomobject]@{VersionName=$name; VersionCode=$code; PackageName='com.fensoft.c4'; MinSdk=23}
}
function Write-CanoramaReleaseMetadata {
    param([Parameter(Mandatory=$true)][string]$ManifestPath,[Parameter(Mandatory=$true)][string]$ApkPath)
    $version=Get-CanoramaReleaseVersion $ManifestPath
    $filename='canorama-'+$version.VersionName+'.apk'
    if([IO.Path]::GetFileName($ApkPath) -cne $filename){throw 'Release APK name does not match manifest version.'}
    $apk=Get-Item -LiteralPath $ApkPath -ErrorAction Stop
    if($apk.Length -le 0){throw 'Release APK is empty.'}
    $hash=(Get-FileHash -LiteralPath $apk.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    $release='https://github.com/fensoft/CANorama/releases'
    $metadata=[ordered]@{
        versionName=$version.VersionName
        versionCode=$version.VersionCode
        packageName=$version.PackageName
        minSdk=$version.MinSdk
        apkUrl="$release/download/v$($version.VersionName)/$filename"
        sha256=$hash
        sizeBytes=$apk.Length
        releaseUrl="$release/tag/v$($version.VersionName)"
    }
    $utf8=New-Object Text.UTF8Encoding($false)
    [IO.File]::WriteAllText(($apk.FullName+'.sha256'),($hash+'  '+$filename+"`n"),$utf8)
    [IO.File]::WriteAllText((Join-Path $apk.DirectoryName 'update.json'),(($metadata | ConvertTo-Json)+"`n"),$utf8)
}
