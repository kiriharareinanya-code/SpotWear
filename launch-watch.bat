@echo off
setlocal
set "SDK=%LOCALAPPDATA%\Android\Sdk"
echo Stopping any hidden background emulator instance...
"%SDK%\platform-tools\adb.exe" emu kill >nul 2>&1
taskkill /F /IM qemu-system-x86_64.exe >nul 2>&1
timeout /t 2 /nobreak >nul
echo Starting SpotWear_Watch_Wear3 (Wear OS 3, 454x454 Round)...
start "" "%SDK%\emulator\emulator.exe" -avd SpotWear_Watch_Wear3 -gpu auto -no-boot-anim
echo Waiting for device boot...
"%SDK%\platform-tools\adb.exe" wait-for-device
:waitboot
for /f "delims=" %%i in ('"%SDK%\platform-tools\adb.exe" shell getprop sys.boot_completed 2^>nul') do set "BOOT=%%i"
if not "%BOOT%"=="1" (
    timeout /t 2 /nobreak >nul
    goto waitboot
)
"%SDK%\platform-tools\adb.exe" shell am start -n com.spotwear.app/.MainActivity
echo SpotWear is now running on your screen!
pause
