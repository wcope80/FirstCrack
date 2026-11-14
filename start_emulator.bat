@echo off
setlocal EnableExtensions

rem ============================================================
rem  RoastGuide - Start Android emulator
rem  Usage: start_emulator.bat [avd_name] [--no-pause]
rem  Default AVD: medium_phone
rem ============================================================

set "AVD=medium_phone"
if not "%~1"=="" if /i not "%~1"=="--no-pause" set "AVD=%~1"

set "EMULATOR=%LOCALAPPDATA%\Android\Sdk\emulator\emulator.exe"
if not exist "%EMULATOR%" if defined ANDROID_SDK_ROOT set "EMULATOR=%ANDROID_SDK_ROOT%\emulator\emulator.exe"
if not exist "%EMULATOR%" if defined ANDROID_HOME set "EMULATOR=%ANDROID_HOME%\emulator\emulator.exe"
if not exist "%EMULATOR%" for /f "delims=" %%E in ('where emulator 2^>nul') do set "EMULATOR=%%E"
if not exist "%EMULATOR%" (
    echo [ERROR] emulator.exe not found. Install Android Emulator or set ANDROID_SDK_ROOT.
    goto :fail
)

echo Using EMULATOR=%EMULATOR%
echo Starting AVD: %AVD%
echo (Close this window or stop the emulator to end the session.)
echo.

start "" "%EMULATOR%" -avd "%AVD%"
if errorlevel 1 (
    echo [ERROR] Failed to start emulator.
    goto :fail
)

echo [SUCCESS] Emulator launch requested for "%AVD%".
goto :done

:fail
set "RC=1"

:done
if /i not "%~1"=="--no-pause" if /i not "%~2"=="--no-pause" pause
endlocal & exit /b %RC%
