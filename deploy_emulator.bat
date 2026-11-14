@echo off
setlocal EnableExtensions

rem ============================================================
rem  RoastGuide - Build + install + launch on Android emulator
rem  Usage: deploy_emulator.bat [--no-pause]
rem ============================================================

cd /d "%~dp0"

set "APP_ID=com.example.roastguide"
set "APP_ACTIVITY=.MainActivity"
set "APK=app\build\outputs\apk\debug\app-debug.apk"
set "RC=0"

rem ---------- Locate a JDK 17+ ----------
if not defined JAVA_HOME set "JAVA_HOME=C:\Program Files\Microsoft\jdk-17.0.19.10-hotspot"
if not exist "%JAVA_HOME%\bin\java.exe" set "JAVA_HOME=C:\Program Files (x86)\Android\openjdk\jdk-17.0.8.101-hotspot"
if not exist "%JAVA_HOME%\bin\java.exe" set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
if not exist "%JAVA_HOME%\bin\java.exe" (
    where java >nul 2>&1
    if errorlevel 1 (
        echo [ERROR] JDK 17+ not found. Install a JDK or set JAVA_HOME.
        goto :fail
    )
    set "JAVA_HOME="
    echo [WARN] JAVA_HOME not found; using the java on PATH.
) else (
    echo Using JAVA_HOME=%JAVA_HOME%
)

rem ---------- Locate ADB ----------
set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not exist "%ADB%" if defined ANDROID_SDK_ROOT set "ADB=%ANDROID_SDK_ROOT%\platform-tools\adb.exe"
if not exist "%ADB%" if defined ANDROID_HOME set "ADB=%ANDROID_HOME%\platform-tools\adb.exe"
if not exist "%ADB%" for /f "delims=" %%A in ('where adb 2^>nul') do set "ADB=%%A"
if not exist "%ADB%" (
    echo [ERROR] adb.exe not found. Install Android SDK platform-tools or set ANDROID_SDK_ROOT.
    goto :fail
)
echo Using ADB=%ADB%

rem ---------- Build the debug APK ----------
echo.
echo Building debug APK...
call gradlew.bat :app:assembleDebug --console=plain
if errorlevel 1 (
    echo.
    echo [ERROR] Gradle build failed - aborting deployment.
    goto :fail
)
if not exist "%APK%" (
    echo [ERROR] APK not found at %APK%
    goto :fail
)

rem ---------- Wait for emulator ----------
echo.
echo Waiting for emulator/device (adb -e)...
"%ADB%" -e wait-for-device
if errorlevel 1 (
    echo [ERROR] No emulator detected. Start one first (e.g. start_emulator.bat).
    goto :fail
)

echo Connected devices:
"%ADB%" devices

rem ---------- Install ----------
echo.
echo Installing %APK% to emulator...
"%ADB%" -e install -r "%APK%"
if errorlevel 1 (
    echo.
    echo [ERROR] Install failed.
    echo If the error is INSTALL_FAILED_UPDATE_INCOMPATIBLE, uninstall first:
    echo    "%ADB%" -e uninstall %APP_ID%
    goto :fail
)

rem ---------- Launch ----------
echo.
echo Launching RoastGuide...
"%ADB%" -e shell am start -n %APP_ID%/%APP_ACTIVITY% >nul
if errorlevel 1 (
    echo [WARN] Installed successfully, but auto-launch failed. Open the app manually on the emulator.
)

echo.
echo [SUCCESS] RoastGuide deployed to the emulator.
goto :done

:fail
echo.
echo Deployment aborted.
set "RC=1"

:done
if /i not "%~1"=="--no-pause" pause
endlocal & exit /b %RC%
