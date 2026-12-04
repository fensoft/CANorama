$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$build=Join-Path $project ('build/github-secret-input-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force $build | Out-Null
$exe=Join-Path $build 'stdin-fixture.exe'
$source=@'
using System;
public static class InputFixture {
    public static int Main(string[] args) {
        if (args.Length != 5 || args[0] != "secret" || args[1] != "set" || args[2] != "TEST_SECRET" || args[3] != "--repo" || args[4] != "fensoft/CANorama") return 2;
        return Console.In.ReadToEnd() == "fixture-no-newline" ? 0 : 3;
    }
}
'@
Add-Type -TypeDefinition $source -OutputAssembly $exe -OutputType ConsoleApplication
. (Join-Path $project 'github-secrets.ps1')
Set-CanoramaGitHubSecret -GhPath $exe -Repository 'fensoft/CANorama' -Name TEST_SECRET -Value 'fixture-no-newline'
Write-Output 'PASS GitHub secret transport uses exact stdin with no newline and no value in argv (local fixture, no network)'
