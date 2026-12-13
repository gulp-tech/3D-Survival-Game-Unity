@echo off
setlocal EnableDelayedExpansion
:: ============================================================================
::  3D Survival Game (Geriye Dönüş) - Android APK builder for WINDOWS
::  ----------------------------------------------------------------------------
::  1. Install Unity 2020.3.35f1 + "Android Build Support" via Unity Hub.
::  2. Put this .bat at the ROOT of the project (next to the .git folder).
::  3. Double-click it. It auto-detects Unity, builds, and writes the APK.
::  Result: <project>\Build\Android\3D-Survival-Game.apk
::  Log:    <project>\build_android.log
:: ============================================================================

set "PROJECT=%~dp0"
set "UNITY_EXE="

:: 1) Unity Hub default install path (prefer exact version 2020.3.35f1)
set "HUB=%ProgramFiles%\Unity\Hub\Editor"
if exist "%HUB%" (
    if exist "%HUB%\2020.3.35f1\Editor\Unity.exe" (
        set "UNITY_EXE=%HUB%\2020.3.35f1\Editor\Unity.exe"
    ) else (
        for /f "delims=" %%v in ('dir /b "%HUB%" 2^>nul') do (
            if exist "%HUB%\%%v\Editor\Unity.exe" set "UNITY_EXE=%HUB%\%%v\Editor\Unity.exe"
        )
    )
)

:: 2) Fallback: registry installs
if not defined UNITY_EXE (
    for /f "tokens=2*" %%a in ('reg query "HKLM\SOFTWARE\Unity Technologies\Unity Editor\Installs" /s /v "" 2^>nul ^| findstr /i "REG_SZ"') do (
        if exist "%%b" set "UNITY_EXE=%%b"
    )
)
if not defined UNITY_EXE (
    for /f "tokens=2*" %%a in ('reg query "HKCU\Software\Unity Technologies\Unity Editor\Installs" /s /v "" 2^>nul ^| findstr /i "REG_SZ"') do (
        if exist "%%b" set "UNITY_EXE=%%b"
    )
)

if not defined UNITY_EXE (
    echo.
    echo [ERROR] Unity Editor not found on this machine.
    echo Install Unity 2020.3.35f1 with "Android Build Support" (Unity Hub),
    echo then run this script again from the project root.
    echo.
    pause
    exit /b 1
)

echo Using Unity: %UNITY_EXE%
echo Project:     %PROJECT%
echo.

"%UNITY_EXE%" -batchmode -quit -nographics ^
    -projectPath "%PROJECT%" ^
    -executeMethod SurvivalBuild.BuildAndroid ^
    -logFile "%PROJECT%build_android.log" ^
    -buildTarget Android

set "RC=%errorlevel%"
echo.
if %RC% neq 0 (
    echo [ERROR] Build failed (code %RC%). See build_android.log for details.
    echo APK not produced.
) else (
    echo [OK] Build finished.
    echo APK: %PROJECT%Build\Android\3D-Survival-Game.apk
)
echo.
pause
