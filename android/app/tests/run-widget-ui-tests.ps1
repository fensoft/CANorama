param([string]$Device='emulator-5554')
$ErrorActionPreference='Stop'
# The global five-style chooser was replaced by independently configured grid widgets.
& (Join-Path $PSScriptRoot 'run-dashboard-ui-tests.ps1') -Device $Device