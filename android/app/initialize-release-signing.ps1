param(
    [string]$SigningDirectory=(Join-Path ([Environment]::GetFolderPath('LocalApplicationData')) 'CANorama/signing'),
    [string]$JdkPath=$env:JAVA_HOME
)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'release-signing.ps1')
if(!$JdkPath){$workspace=Split-Path (Split-Path $PSScriptRoot -Parent) -Parent; $JdkPath=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName}
$keytool=Join-Path $JdkPath 'bin/keytool.exe'
if(!(Test-Path -LiteralPath $keytool)){throw 'JDK missing: pass -JdkPath or set JAVA_HOME.'}
$key=Join-Path $SigningDirectory 'canorama-release.p12'
$passwordFile=Join-Path $SigningDirectory 'password.dpapi'
if((Test-Path -LiteralPath $key) -or (Test-Path -LiteralPath $passwordFile)){throw 'Signing material already exists; refusing to overwrite. Use the existing identity or restore explicitly.'}
New-Item -ItemType Directory -Force -Path $SigningDirectory | Out-Null
Protect-CanoramaSigningDirectory $SigningDirectory
$bytes=New-Object byte[] 48
$rng=[Security.Cryptography.RandomNumberGenerator]::Create()
try {$rng.GetBytes($bytes)} finally {$rng.Dispose()}
$password=ConvertTo-SecureString ([Convert]::ToBase64String($bytes)) -AsPlainText -Force
[Array]::Clear($bytes,0,$bytes.Length)
# Persist recovery credentials before invoking keytool; never overwrite on retry after a partial failure.
[IO.File]::WriteAllText($passwordFile,($password | ConvertFrom-SecureString),(New-Object Text.UTF8Encoding($false)))
$config=[pscustomobject]@{Password=$password; KeyPassword=$password}
Invoke-CanoramaSigningEnvironment $config {
    & $keytool -genkeypair -storetype PKCS12 -keystore $key -storepass:env CANORAMA_SIGN_STORE_PASSWORD -keypass:env CANORAMA_SIGN_KEY_PASSWORD -alias canorama -dname 'CN=CANorama' -keyalg RSA -keysize 3072 -validity 10000
    if($LASTEXITCODE -ne 0){throw 'Release key generation failed; signing directory retained for diagnosis. No file was overwritten.'}
}
Write-Output "Created durable release identity: $key"
Write-Output "Encrypted password: $passwordFile (Windows DPAPI, current account)."
Write-Output 'Back up the keystore and recovery password securely outside this PC before distributing releases. DPAPI alone is not a portable backup.'
