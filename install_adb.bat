@echo off
setlocal
set SDK=%LOCALAPPDATA%\Android\Sdk\platform-tools
set PATH=%SDK%;%PATH%
set APK=%USERPROFILE%\Desktop\MuffleScada.apk
echo APK: %APK%
adb start-server
adb devices
echo.
adb uninstall com.muffle.scada
adb install -r "%APK%"
echo.
echo If failed, the line above shows the REAL error code.
pause
