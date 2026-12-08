# HealthHub Crystal — Desktop Command Center Launcher
Write-Host "========================================================" -ForegroundColor Cyan
Write-Host "  HEALTHHUB CRYSTAL — DESKTOP COMMAND CENTER" -ForegroundColor Yellow
Write-Host "  Cross-Platform Telemetry & Medical Hub (Mobile + PC)" -ForegroundColor Green
Write-Host "========================================================" -ForegroundColor Cyan

$exePath = Join-Path $PSScriptRoot "desktop\release\win-unpacked\HealthHub Crystal.exe"
if (Test-Path $exePath) {
    Start-Process -FilePath $exePath -WorkingDirectory (Split-Path $exePath)
    Write-Host "[OK] Launched HealthHub Crystal.exe" -ForegroundColor Green
    exit 0
}

$desktopDir = Join-Path $PSScriptRoot "desktop"
Set-Location $desktopDir
Write-Host "[INFO] Packaged EXE not found; launching Electron dev mode from desktop/..." -ForegroundColor Yellow
npm run desktop:dev
