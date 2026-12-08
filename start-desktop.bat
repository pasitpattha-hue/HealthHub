@echo off
if exist "%~dp0desktop\release\win-unpacked\HealthHub Crystal.exe" (
    start "" "%~dp0desktop\release\win-unpacked\HealthHub Crystal.exe"
    exit /b 0
)
start "" wscript //nologo "%~dp0start-desktop.vbs" %*
exit /b 0
