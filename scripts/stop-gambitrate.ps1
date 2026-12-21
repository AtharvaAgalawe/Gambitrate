$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot

function Find-Tailscale {
    $candidates = @(
        (Join-Path $env:ProgramFiles 'Tailscale\tailscale.exe'),
        (Join-Path ${env:ProgramFiles(x86)} 'Tailscale\tailscale.exe')
    )
    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path $candidate)) { return $candidate }
    }
    $command = Get-Command tailscale -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    return $null
}

$tailscale = Find-Tailscale
if ($tailscale) {
    & $tailscale funnel reset
    if ($LASTEXITCODE -eq 0) {
        Write-Host 'Tailscale Funnel disabled; the public link is off.'
    } else {
        Write-Host 'Tailscale Funnel was not reset (it may already be off).' -ForegroundColor Yellow
    }
}

docker compose down
if ($LASTEXITCODE -ne 0) {
    Write-Host 'docker compose down failed.' -ForegroundColor Red
    exit 1
}

Write-Host 'GambitRate stopped. Synced data remains in the postgres-data volume.' -ForegroundColor Green
