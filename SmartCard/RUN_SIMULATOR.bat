@echo off
setlocal
title Smart Card - JCIDE Native Simulator
pushd "%~dp0"
if errorlevel 1 exit /b 1

echo ==================================================
echo     SMART CARD - KHOI DONG JCIDE NATIVE SIMULATOR
echo ==================================================
echo Simulator se tu ket noi voi dien thoai dang cam USB.
echo.

powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\start-javacard-bridge.ps1" -AutoConnect
set "simulatorExitCode=%ERRORLEVEL%"
echo.
if "%simulatorExitCode%"=="0" (
    echo [OK] Simulator da san sang.
    echo Ban co the dong cua so BAT nay. Giu JCIDE dang mo.
    echo App Android gui APDU den the native dang chay trong JCIDE.
) else (
    echo [LOI] Chua hoan tat. Xem thong bao loi o phia tren.
)
popd
echo.
pause
exit /b %simulatorExitCode%
