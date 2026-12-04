# Native stdin transport. Values are never put in process arguments or printed.
function Set-CanoramaGitHubSecret {
    param(
        [Parameter(Mandatory=$true)][string]$GhPath,
        [Parameter(Mandatory=$true)][ValidatePattern('^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$')][string]$Repository,
        [Parameter(Mandatory=$true)][ValidatePattern('^[A-Z_][A-Z0-9_]+$')][string]$Name,
        [Parameter(Mandatory=$true)][string]$Value
    )
    $process=New-Object Diagnostics.Process
    $process.StartInfo.FileName=$GhPath
    $process.StartInfo.Arguments="secret set $Name --repo $Repository"
    $process.StartInfo.UseShellExecute=$false
    $process.StartInfo.CreateNoWindow=$true
    $process.StartInfo.RedirectStandardInput=$true
    $process.StartInfo.RedirectStandardOutput=$true
    $process.StartInfo.RedirectStandardError=$true
    try{
        if(!$process.Start()){throw 'Cannot start GitHub CLI'}
        $stdout=$process.StandardOutput.ReadToEndAsync();$stderr=$process.StandardError.ReadToEndAsync()
        $process.StandardInput.Write($Value);$process.StandardInput.Close()
        $process.WaitForExit()
        $null=$stdout.Result;$null=$stderr.Result
        if($process.ExitCode -ne 0){throw "GitHub secret update failed for $Name (exit $($process.ExitCode)); secret and raw CLI output withheld."}
    }finally{$process.Dispose()}
}
