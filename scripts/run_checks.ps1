param(
    [string[]]$Tasks = @(':engine:test'),
    [string]$Label = 'checks'
)
$ErrorActionPreference = 'Stop'
if ($Label -notmatch '^[a-zA-Z0-9_-]{1,80}$') { throw 'Use a short log label.' }
if ($Tasks | Where-Object { $_ -match '(?i)(password|api.?key|secret|token)=' }) { throw 'Pass secrets through private configuration, never build arguments.' }
$projectRoot = Split-Path $PSScriptRoot -Parent
$folder = Join-Path $projectRoot 'logs/phase-six'
New-Item -ItemType Directory -Path $folder -Force | Out-Null
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss-fff'
$log = Join-Path $folder "$stamp-$Label.log"
Push-Location $projectRoot
try {
    & .\gradlew.bat @Tasks --console=plain *> $log
    $code = $LASTEXITCODE
    Write-Output "Log: $log"
    Get-Content -LiteralPath $log -Tail 10
    if ($code -ne 0) { throw "Checks failed (exit $code); inspect the dedicated log." }
} finally { Pop-Location }
