@echo off
setlocal
cd /d "%~dp0"
set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not exist "%ADB%" set "ADB=adb"
"%ADB%" get-state | findstr /X "device" >nul || goto failed
"%ADB%" reverse --list | findstr /C:"tcp:18443 tcp:18443" >nul
if errorlevel 1 "%ADB%" reverse --no-rebind tcp:18443 tcp:18443
if errorlevel 1 goto failed
".venv\Scripts\python.exe" usb_staging.py --check >nul 2>&1
if not errorlevel 1 (
    echo The staging server is already running. USB linked.
    pause
    exit /b 0
)
echo Starting 3yadty staging. Keep this window open while testing.
".venv\Scripts\python.exe" usb_staging.py
if errorlevel 1 goto failed
exit /b 0
:failed
echo Check that only one Android device is connected, USB debugging is authorized and port 18443 is available.
pause
exit /b 1
