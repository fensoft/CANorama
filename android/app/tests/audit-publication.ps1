param([string[]]$ForbiddenLiteral=@())
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
$run=Join-Path $project ('build/publication-audit-'+[guid]::NewGuid().ToString('N'))
$gitDir=Join-Path $run 'index.git'
New-Item -ItemType Directory -Force $run | Out-Null
& git init --quiet --bare $gitDir
if($LASTEXITCODE -ne 0){throw 'Publication index initialization failed'}
$gitArgs=@("--git-dir=$gitDir","--work-tree=$workspace",'-c','core.quotepath=false')
$paths=@(& git @gitArgs ls-files --others --exclude-standard)
if($LASTEXITCODE -ne 0){throw 'Cannot enumerate publication inputs'}
$rules=@{
    PrivateKey='-----BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY-----'
    GitHubToken='(?:gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,})'
    ApiKey='sk-(?:proj-)?[A-Za-z0-9_-]{30,}'
    Jwt='eyJ[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{10,}'
    UserHome='[A-Za-z]:[\\/]Users[\\/](?!Public\b|Default\b)[A-Za-z0-9_.-]+[\\/]'
    PersonalEmail='[A-Za-z0-9._%+-]+@(?:gmail|hotmail|outlook|yahoo)\.[A-Za-z]+'
}
$findings=@();$inspected=0;$binaries=0
foreach($path in $paths){
    $full=Join-Path $workspace $path
    if(!(Test-Path -LiteralPath $full -PathType Leaf)){throw "Unreviewed directory or nested repository: $path"}
    if($path -match '\.(?:keystore|jks|p12|pfx|pem|key|db|sqlite|sqlite3|apk|aab|exe|bin|log)$'){$findings+=[pscustomobject]@{File=$path;Rule='SensitiveOrGeneratedFile'};continue}
    if([IO.Path]::GetExtension($path) -in @('.png','.jar','.zip','.pdf')){$binaries++;continue}
    $text=[IO.File]::ReadAllText($full);$inspected++
    foreach($name in $rules.Keys){
        # A public upstream copyright contact is retained with the miniz license.
        if($name -eq 'PersonalEmail' -and $path -eq 'esp/third_party/miniz/miniz.h'){continue}
        if($text -match $rules[$name]){$findings+=[pscustomobject]@{File=$path;Rule=$name}}
    }
    foreach($literal in $ForbiddenLiteral){if($literal -and $text.IndexOf($literal,[StringComparison]::OrdinalIgnoreCase) -ge 0){$findings+=[pscustomobject]@{File=$path;Rule='OwnerProvidedLiteral'}}}
}
# Stage in a disposable Git index only, without creating a repository at workspace root.
# This also confirms that no directory is silently stored as a nested gitlink.
& git @gitArgs -c core.safecrlf=false add -- . 2> (Join-Path $run 'git-add.log')
if($LASTEXITCODE -ne 0){throw 'Publication staging failed'}
$staged=@(& git @gitArgs ls-files)
if($LASTEXITCODE -ne 0 -or $staged.Count -ne $paths.Count){throw 'Unexpected staged publication inventory'}
$gitlinks=@(& git @gitArgs ls-files --stage | Where-Object {$_ -match '^160000 '})
if($gitlinks.Count){throw 'Nested repository found in publication inventory'}
[IO.File]::WriteAllLines((Join-Path $run 'publication-files.txt'),$staged,(New-Object Text.UTF8Encoding($false)))
$result=[pscustomobject]@{Files=$staged.Count;TextFiles=$inspected;BinaryFiles=$binaries;Findings=$findings;Scope='Current publication inputs; no remote Git history or exhaustive binary inspection'}
$result | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $run 'scan.json') -Encoding UTF8
if($findings.Count){$findings | Format-Table -AutoSize;throw 'Publication scan found items to review; matched values are never printed'}
Write-Output "PASS publication inventory: $($staged.Count) files ($inspected text, $binaries binary), no high-confidence matches"
Write-Output "Inventory: $run"
