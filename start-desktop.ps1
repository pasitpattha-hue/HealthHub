# ⚡ HealthHub — Desktop Command Center Launcher
Write-Host "========================================================" -ForegroundColor Cyan
Write-Host "  ⚡ HEALTHHUB — DESKTOP COMMAND CENTER" -ForegroundColor Yellow
Write-Host "  Cross-Platform Database Sync (Mobile + PC)" -ForegroundColor Green
Write-Host "========================================================" -ForegroundColor Cyan

$webDir = Join-Path $PSScriptRoot "web"
Set-Location $webDir

Start-Process "http://localhost:3000"
Write-Host "[OK] Server starting on http://localhost:3000 (Press Ctrl+C to stop)" -ForegroundColor Green
python -m http.server 3000
