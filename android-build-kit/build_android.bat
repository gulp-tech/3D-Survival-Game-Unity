@echo off
setlocal EnableDelayedExpansion
:: ============================================================================
::  3D Survival Game (Geriye Dönüş) - Android APK builder for WINDOWS
::  ----------------------------------------------------------------------------
::  1. Install Unity 2020.3.35f1 + "Android Build Support" via Unity Hub (once).
::  2. Put this .bat at the ROOT of the project (next to the .git folder).
::  3. Double-click it. It finds Unity automatically; if not, a dialog lets
::     you pick Unity.exe manually (path is saved to unity_path.txt).
::  Result: <project>\Build\Android\3D-Survival-Game.apk
::  Log:    <project>\build_android.log
:: ============================================================================

set "PROJECT=%~dp0"
set "UNITY_EXE="

:: 0) Manual override (created by the picker, or write it yourself)
if exist "%PROJECT%unity_path.txt" (
    set /p UNITY_EXE=<"%PROJECT%unity_path.txt"
    if not exist "!UNITY_EXE!" set "UNITY_EXE="
)

:: 1) Unity Hub default install path (prefer exact 2020.3.35f1)
if not defined UNITY_EXE (
    set "HUB=%ProgramFiles%\Unity\Hub\Editor"
    if exist "!HUB!" (
        if exist "!HUB!\2020.3.35f1\Editor\Unity.exe" (
            set "UNITY_EXE=!HUB!\2020.3.35f1\Editor\Unity.exe"
        ) else (
            for /d %%v in ("!HUB!\*") do (
                if exist "%%v\Editor\Unity.exe" (
                    if not defined FOUND set "UNITY_EXE=%%v\Editor\Unity.exe"
                )
            )
        )
    )
)

:: 2) Standalone installs
if not defined UNITY_EXE (
    for %%p in (
        "C:\Program Files\Unity\Editor\Unity.exe"
        "C:\Unity\Editor\Unity.exe"
        "%ProgramFiles(x86)%\Unity\Editor\Unity.exe"
    ) do (
        if exist "%%~p" set "UNITY_EXE=%%~p"
    )
)

:: 3) On PATH
if not defined UNITY_EXE (
    for %%i in (Unity.exe) do (
        if exist "%%~$PATH:i" set "UNITY_EXE=%%~$PATH:i"
    )
)

:: 4) Registry (Unity Hub writes install paths here)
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

:: 5) Last resort: ask the user to pick Unity.exe
if not defined UNITY_EXE (
    echo Unity not found automatically. A file dialog will open - select Unity.exe.
    powershell -NoProfile -Command "Add-Type -AssemblyName System.Windows.Forms; $f=New-Object System.Windows.Forms.OpenFileDialog; $f.Filter='Unity Editor|Unity.exe'; $f.Title='Select Unity.exe'; if($f.ShowDialog() -eq [System.Windows.Forms.DialogResult]::OK){ $f.FileName }" > "%TEMP%\unity_picker.txt" 2>nul
    if exist "%TEMP%\unity_picker.txt" (
        set /p UNITY_EXE=<"%TEMP%\unity_picker.txt"
        if not exist "!UNITY_EXE!" set "UNITY_EXE="
    )
)

if not defined UNITY_EXE (
    echo.
    echo [ERROR] Unity Editor not found.
    echo Install Unity 2020.3.35f1 with "Android Build Support" (Unity Hub),
    echo then run this script again from the project root.
    echo (Or edit unity_path.txt to point at your Unity.exe.)
    echo.
    pause
    exit /b 1
)

:: Save the resolved path for next time
echo !UNITY_EXE!>"%PROJECT%unity_path.txt"

echo Using Unity: !UNITY_EXE!
echo Project:     %PROJECT%
echo.

"!UNITY_EXE!" -batchmode -quit -nographics ^
    -projectPath "%PROJECT%" ^
    -executeMethod SurvivalBuild.BuildAndroid ^
    -logFile "%PROJECT%build_android.log" ^
    -buildTarget Android

set "RC=%errorlevel%"
echo.
if %RC% neq 0 (
    echo [ERROR] Build failed (code %RC%). See build_android.log for details.
    echo Common cause: "Android Build Support" module not installed in Unity Hub.
) else (
    echo [OK] Build finished.
    echo APK: %PROJECT%Build\Android\3D-Survival-Game.apk
)
echo.
pause
