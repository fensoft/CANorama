# Dot-source this file. Secrets are kept encrypted at rest and passed to Java via environment only.
function Get-CanoramaSigningConfiguration {
    $directory=Join-Path ([Environment]::GetFolderPath('LocalApplicationData')) 'CANorama/signing'
    $key=if($env:CANORAMA_KEYSTORE){$env:CANORAMA_KEYSTORE}else{Join-Path $directory 'canorama-release.p12'}
    if(!(Test-Path -LiteralPath $key -PathType Leaf)){throw 'Release signing: keystore missing. Run initialize-release-signing.ps1 or set CANORAMA_KEYSTORE.'}
    $passwordFile=if($env:CANORAMA_PASSWORD_FILE){$env:CANORAMA_PASSWORD_FILE}else{Join-Path $directory 'password.dpapi'}
    try {
        $password=if($env:CANORAMA_STORE_PASSWORD){ConvertTo-SecureString $env:CANORAMA_STORE_PASSWORD -AsPlainText -Force}else{Get-Content -LiteralPath $passwordFile -Raw | ConvertTo-SecureString}
        $keyPassword=if($env:CANORAMA_KEY_PASSWORD){ConvertTo-SecureString $env:CANORAMA_KEY_PASSWORD -AsPlainText -Force}else{$password}
    } catch {throw 'Release signing: cannot read password. Set CANORAMA_STORE_PASSWORD or restore a password.dpapi encrypted for this Windows account.'}
    $alias=if($env:CANORAMA_KEY_ALIAS){$env:CANORAMA_KEY_ALIAS}else{'canorama'}
    [pscustomobject]@{Key=(Resolve-Path -LiteralPath $key).Path; Alias=$alias; Password=$password; KeyPassword=$keyPassword}
}
function Invoke-CanoramaSigningEnvironment {
    param($Configuration,[scriptblock]$Action)
    $oldStore=$env:CANORAMA_SIGN_STORE_PASSWORD; $oldKey=$env:CANORAMA_SIGN_KEY_PASSWORD
    $storePointer=[IntPtr]::Zero; $keyPointer=[IntPtr]::Zero
    try {
        $storePointer=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($Configuration.Password)
        $keyPointer=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($Configuration.KeyPassword)
        $env:CANORAMA_SIGN_STORE_PASSWORD=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($storePointer)
        $env:CANORAMA_SIGN_KEY_PASSWORD=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($keyPointer)
        & $Action
    } finally {
        $env:CANORAMA_SIGN_STORE_PASSWORD=$oldStore; $env:CANORAMA_SIGN_KEY_PASSWORD=$oldKey
        if($storePointer -ne [IntPtr]::Zero){[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($storePointer)}
        if($keyPointer -ne [IntPtr]::Zero){[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($keyPointer)}
    }
}
function Test-CanoramaSigningConfiguration {
    param($Configuration,[string]$Keytool)
    Invoke-CanoramaSigningEnvironment $Configuration {
        $previousErrorPreference=$ErrorActionPreference
        $ErrorActionPreference='Continue'
        try { $keyInfo=& $Keytool '-J-Duser.language=en' '-J-Duser.country=US' -list -v -keystore $Configuration.Key -storepass:env CANORAMA_SIGN_STORE_PASSWORD 2>&1 }
        finally { $ErrorActionPreference=$previousErrorPreference }
        if($LASTEXITCODE -ne 0 -or ($keyInfo -join "`n") -notmatch 'PrivateKeyEntry'){throw 'Release signing: keystore password, private key or alias invalid.'}
        # keytool silently ignores a distinct PKCS12 key password; reject it explicitly.
        if(($keyInfo -join "`n") -match 'Keystore type: PKCS12' -and $env:CANORAMA_SIGN_STORE_PASSWORD -cne $env:CANORAMA_SIGN_KEY_PASSWORD){throw 'Release signing: keystore password, private key or alias invalid.'}
        # A certificate request exercises private-key decryption without changing the keystore.
        $ErrorActionPreference='Continue'
        try { $request=& $Keytool -certreq -keystore $Configuration.Key -storepass:env CANORAMA_SIGN_STORE_PASSWORD -keypass:env CANORAMA_SIGN_KEY_PASSWORD -alias $Configuration.Alias 2>&1 }
        finally { $ErrorActionPreference=$previousErrorPreference }
        if($LASTEXITCODE -ne 0){throw 'Release signing: keystore password, private key or alias invalid.'}
    }
}
function Protect-CanoramaSigningDirectory {
    param([string]$Path)
    $identity=[Security.Principal.WindowsIdentity]::GetCurrent().User
    $acl=New-Object Security.AccessControl.DirectorySecurity
    $acl.SetAccessRuleProtection($true,$false)
    foreach($sid in @($identity,(New-Object Security.Principal.SecurityIdentifier('S-1-5-18')))){
        $rule=New-Object Security.AccessControl.FileSystemAccessRule($sid,'FullControl','ContainerInherit,ObjectInherit','None','Allow')
        $acl.AddAccessRule($rule)
    }
    $acl.SetOwner($identity)
    Set-Acl -LiteralPath $Path -AclObject $acl
}
