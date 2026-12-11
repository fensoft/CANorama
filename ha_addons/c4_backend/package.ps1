$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression
$packageRoot = [IO.Path]::GetFullPath($PSScriptRoot)
$outputDirectory = Join-Path $packageRoot 'dist'
New-Item -ItemType Directory -Force -Path $outputDirectory | Out-Null
$archivePath = Join-Path $outputDirectory 'c4_backend-0.11.8.zip'
$files = @('config.yaml', 'Dockerfile', '.dockerignore', 'requirements.txt', 'requirements.lock',
    'README.md', 'DOCS.md', 'CHANGELOG.md')
$files += Get-ChildItem -LiteralPath (Join-Path $packageRoot 'app') -File -Recurse |
    Where-Object { $_.Extension -in @('.py', '.html', '.js', '.css', '.json', '.txt') } |
    ForEach-Object { $_.FullName.Substring($packageRoot.Length + 1) }
$files += Get-ChildItem -LiteralPath (Join-Path $packageRoot 'integration') -File -Recurse |
    Where-Object { $_.Extension -in @('.py', '.json') } |
    ForEach-Object { $_.FullName.Substring($packageRoot.Length + 1) }
$files += Get-ChildItem -LiteralPath (Join-Path $packageRoot 'translations') -File -Recurse |
    Where-Object { $_.Extension -in @('.yaml', '.json') } |
    ForEach-Object { $_.FullName.Substring($packageRoot.Length + 1) }
$stream = [IO.File]::Open($archivePath, [IO.FileMode]::Create)
$archive = [IO.Compression.ZipArchive]::new($stream, [IO.Compression.ZipArchiveMode]::Create)
try {
    foreach ($relative in $files) {
        $source = Join-Path $packageRoot $relative
        $entry = $archive.CreateEntry(('c4_backend/' + $relative.Replace('\', '/')))
        $destination = $entry.Open()
        $inputStream = [IO.File]::OpenRead($source)
        try { $inputStream.CopyTo($destination) }
        finally { $inputStream.Dispose(); $destination.Dispose() }
    }
} finally { $archive.Dispose(); $stream.Dispose() }
Write-Output $archivePath
