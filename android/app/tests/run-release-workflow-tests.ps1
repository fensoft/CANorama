param([string]$JdkPath=$env:JAVA_HOME)
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
if(!$JdkPath){$JdkPath=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName}
$workflow=Join-Path $workspace '.github/workflows/release.yml'
& (Join-Path $JdkPath 'bin/java.exe') --class-path (Join-Path $project 'libs/snakeyaml-2.7.jar') (Join-Path $PSScriptRoot 'ReleaseWorkflowTest.java') $workflow
if($LASTEXITCODE -ne 0){throw 'Release workflow contract failed'}
# Parse every literal run block with the same PowerShell parser used by CI.
$yaml=Get-Content -LiteralPath $workflow -Raw
if($yaml -notmatch '(?m)^    branches: \[main\]\r?$'){throw 'Main branch pushes must run hosted validation'}
if($yaml -notmatch '(?m)^  release:\r?\n    if: startsWith\(github\.ref, ''refs/tags/v''\)\r?$'){throw 'Release job must be inaccessible from branches'}
if($yaml -notmatch [regex]::Escape('if($env:GITHUB_REF_TYPE -eq ''tag'' -and $env:GITHUB_REF_NAME -cne (''v''+$version.VersionName))')){throw 'Validation must allow branch refs and enforce matching tag versions'}
$blocks=[regex]::Matches($yaml,'(?m)^        run: \|\r?\n((?:          .*\r?\n|\r?\n)+)')
if($blocks.Count -lt 8){throw 'Workflow run blocks were not found'}
foreach($block in $blocks){
    $script=[regex]::Replace($block.Groups[1].Value,'(?m)^          ','')
    $tokens=$null; $parseErrors=$null
    [Management.Automation.Language.Parser]::ParseInput($script,[ref]$tokens,[ref]$parseErrors) | Out-Null
    if($parseErrors.Count){throw ($parseErrors | Out-String)}
}
Write-Output "PASS $($blocks.Count) workflow PowerShell blocks parse"
