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
$blocks=[regex]::Matches($yaml,'(?m)^        run: \|\r?\n((?:          .*\r?\n|\r?\n)+)')
if($blocks.Count -lt 8){throw 'Workflow run blocks were not found'}
foreach($block in $blocks){
    $script=[regex]::Replace($block.Groups[1].Value,'(?m)^          ','')
    $tokens=$null; $parseErrors=$null
    [Management.Automation.Language.Parser]::ParseInput($script,[ref]$tokens,[ref]$parseErrors) | Out-Null
    if($parseErrors.Count){throw ($parseErrors | Out-String)}
}
Write-Output "PASS $($blocks.Count) workflow PowerShell blocks parse"
