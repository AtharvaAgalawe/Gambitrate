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

docker info 2>$null | Out-Null
if ($LASTEXITCODE -ne 0) {
    $desktop = Join-Path $env:ProgramFiles 'Docker\Docker\Docker Desktop.exe'
    if (-not (Test-Path $desktop)) {
        Write-Host 'Docker Desktop is not installed. Install it and run this again.' -ForegroundColor Red
        exit 1
    }
    Write-Host 'Starting Docker Desktop...'
    Start-Process $desktop
    $deadline = (Get-Date).AddSeconds(120)
    do {
        Start-Sleep -Seconds 3
        docker info 2>$null | Out-Null
    } while ($LASTEXITCODE -ne 0 -and (Get-Date) -lt $deadline)
    if ($LASTEXITCODE -ne 0) {
        Write-Host 'Docker engine did not come up within 120 seconds.' -ForegroundColor Red
        exit 1
    }
}

Write-Host 'Building and starting GambitRate...'
docker compose up -d --build
if ($LASTEXITCODE -ne 0) {
    Write-Host 'docker compose up failed.' -ForegroundColor Red
    exit 1
}

$tailscale = Find-Tailscale
if (-not $tailscale) {
    Write-Host 'Tailscale is not installed. Containers are up locally at http://localhost:8080/.' -ForegroundColor Yellow
    Write-Host 'Install it with: winget install --id Tailscale.Tailscale -e' -ForegroundColor Yellow
    Write-Host 'Sign in, then run this script again to expose the public link.' -ForegroundColor Yellow
    exit 1
}

& $tailscale funnel --bg 8080
if ($LASTEXITCODE -ne 0) {
    Write-Host 'Could not enable Tailscale Funnel.' -ForegroundColor Yellow
    Write-Host 'If Tailscale is not signed in, run: tailscale up' -ForegroundColor Yellow
    Write-Host 'If Funnel is disabled for your tailnet, enable it in the Tailscale admin console and run this again.' -ForegroundColor Yellow
    exit 1
}

$url = $null
try {
    $status = (& $tailscale status --json) -join "`n" | ConvertFrom-Json
    if ($status.Self.DNSName) { $url = 'https://' + $status.Self.DNSName.TrimEnd('.') }
} catch { }

Write-Host ''
Write-Host 'GambitRate is running.' -ForegroundColor Green
if ($url) {
    Write-Host "Dashboard: $url/"
    Write-Host "Swagger:   $url/swagger-ui.html"
    Write-Host "Health:    $url/actuator/health"
}
Write-Host 'Local:     http://localhost:8080/'
Write-Host 'Stop with: stop-gambitrate.cmd'
