@echo off
setlocal EnableExtensions

rem ============================================================
rem  First Cracks - Build debug APK
rem  Usage: build_app.bat [--no-pause]
rem ============================================================

cd /d "%~dp0"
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

echo.
echo Building debug APK...
call gradlew.bat :app:clean :app:assembleDebug --no-build-cache --console=plain
if errorlevel 1 (
    echo.
    echo [ERROR] Build failed. Check the Gradle output above.
    goto :fail
)

echo.
echo [SUCCESS] APK: app\build\outputs\apk\debug\app-debug.apk
goto :done

:fail
set "RC=1"

:done
if /i not "%~1"=="--no-pause" pause
endlocal & exit /b %RC%
