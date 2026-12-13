@echo off
setlocal EnableDelayedExpansion
cd /d "%~dp0"
set "PROJECT=%~dp0"
set "LOG=%~dp0build_bootstrap.log"
echo [%date% %time%] === 3D Survival Game APK builder start === > "%LOG%"

rem ============================================================================
rem  3D Survival Game (Geriye Donus) - Android APK builder for WINDOWS
rem  AVTONOMNYY: esli Unity ne naydena - skachaet i tiho postavit Unity
rem  2020.3.35f1 + Android Build Support, aktivruet licenziyu i sobirot APK.
rem  Nuzhen besplatnyy Unity ID (email/parol) - sprosim pri pervom zapuske
rem  libo polozhi ih v unity_account.txt (stroka 1 = email, stroka 2 = parol).
rem  Logi pishutsya v build_bootstrap.log i build_android.log.
rem ============================================================================

echo.
echo  ============================================================
echo   3D Survival Game - Android builder
echo   (log: build_bootstrap.log  /  build_android.log)
echo  ============================================================
echo.
echo  Nazhmi lyubuyu klavishu, chtoby nachat sborke...
pause >nul

set "UNITY="
set "INSTALL=%LOCALAPPDATA%\Unity\2020.3.35f1"
set "EDITOR_URL=https://download.unity3d.com/download_unity/18e4db7a9996/Windows64EditorInstaller/UnitySetup64-2020.3.35f1.exe"
set "ANDROID_URL=https://download.unity3d.com/download_unity/18e4db7a9996/TargetSupportInstaller/UnitySetup-Android-Support-for-Editor-2020.3.35f1.exe"

call :log "PROJECT = %PROJECT%"
call :log "INSTALL = %INSTALL%"

rem 0) Ruchnoy pereopredelenie puti
if exist "%PROJECT%unity_path.txt" (
    set /p UNITY=<"%PROJECT%unity_path.txt"
    if not exist "!UNITY!" set "UNITY="
    call :log "unity_path.txt -> !UNITY!"
)

rem 1) Poisk uzhe ustanovlennoy Unity
if not defined UNITY (
    for %%p in (
        "%INSTALL%\Editor\Unity.exe"
        "C:\Program Files\Unity\Hub\Editor\2020.3.35f1\Editor\Unity.exe"
        "C:\Unity\Hub\Editor\2020.3.35f1\Editor\Unity.exe"
        "%ProgramFiles%\Unity\Hub\Editor\2020.3.35f1\Editor\Unity.exe"
        "C:\Program Files\Unity\Editor\Unity.exe"
        "C:\Unity\Editor\Unity.exe"
    ) do (
        if exist "%%~p" (
            set "UNITY=%%~p"
            call :log "found Unity: %%~p"
        )
    )
)

rem 2) Lyubaya versiya v Unity Hub + PATH
if not defined UNITY (
    set "HUB=%ProgramFiles%\Unity\Hub\Editor"
    if exist "!HUB!" (
        for /d %%v in ("!HUB!\*") do (
            if exist "%%v\Editor\Unity.exe" (
                if not defined FOUND ( set "UNITY=%%v\Editor\Unity.exe" & call :log "found Hub Unity: %%v" )
            )
        )
    )
)
if not defined UNITY (
    for %%i in (Unity.exe) do ( if exist "%%~$PATH:i" ( set "UNITY=%%~$PATH:i" & call :log "found in PATH" ) )
)

rem 3) NE NAYDENO -> skachivaem i stavim sami
if not defined UNITY (
    call :log "Unity ne naydena - kachayu installyatory..."
    set "TMPD=%PROJECT%_unity_tmp"
    if not exist "!TMPD!" mkdir "!TMPD!"

    call :log "download editor..."
    call :download "!EDITOR_URL!" "!TMPD!\UnitySetup64.exe"
    if not exist "!TMPD!\UnitySetup64.exe" ( call :log "ERROR: editor not downloaded" & goto :fail )

    call :log "install editor (podozhdi, ~3 GB)..."
    "!TMPD!\UnitySetup64.exe" /S /D=!INSTALL!
    call :waitfile "!INSTALL!\Editor\Unity.exe" 600

    call :log "download android module..."
    call :download "!ANDROID_URL!" "!TMPD!\AndroidSupport.exe"
    if not exist "!TMPD!\AndroidSupport.exe" ( call :log "ERROR: android not downloaded" & goto :fail )

    call :log "install android module..."
    "!TMPD!\AndroidSupport.exe" /S /D=!INSTALL!

    if exist "!INSTALL!\Editor\Unity.exe" (
        set "UNITY=!INSTALL!\Editor\Unity.exe"
        call :log "Unity ustanovlena: !UNITY!"
    )
)

rem 4) Vse esche net -> dialog vybora fayla
if not defined UNITY (
    call :log "otkryvayu dialog vybora Unity.exe..."
    powershell -NoProfile -Command "Add-Type -AssemblyName System.Windows.Forms; $f=New-Object System.Windows.Forms.OpenFileDialog; $f.Filter='Unity Editor|Unity.exe'; $f.Title='Select Unity.exe'; if($f.ShowDialog() -eq [System.Windows.Forms.DialogResult]::OK){ $f.FileName }" > "%TEMP%\unity_picker.txt" 2>nul
    if exist "%TEMP%\unity_picker.txt" (
        set /p UNITY=<"%TEMP%\unity_picker.txt"
        if not exist "!UNITY!" set "UNITY="
    )
)

if not defined UNITY (
    call :log "FATAL: Unity ne naydena"
    goto :fail
)

echo !UNITY!>"%PROJECT%unity_path.txt"
call :log "Using Unity: !UNITY!"

rem 5) Aktivaciya licenzii (besplatnyy Unity ID)
set "UEMAIL="
set "UPASS="
if exist "%PROJECT%unity_account.txt" (
    for /f "usebackq tokens=*" %%a in ("%PROJECT%unity_account.txt") do (
        if not defined UEMAIL (set "UEMAIL=%%a") else if not defined UPASS (set "UPASS=%%a")
    )
    call :log "prochital unity_account.txt"
) else (
    set /p UEMAIL=Unity email (Unity ID): 
    set /p UPASS=Unity password: 
)
call :log "aktivaciya licenzii..."
"!UNITY!" -batchmode -nographics -username "!UEMAIL!" -password "!UPASS!" -quit >> "%LOG%" 2>&1
if %errorlevel% neq 0 (
    call :log "WARN: avto-aktivaciya ne proshla (kod %errorlevel%). Vozmozhno, nuzhen ruchnoy vhod v Unity odin raz."
) else (
    call :log "OK: licenziya aktivirovana"
)
echo.

rem 6) Sborka APK
call :log "SBORKA APK..."
"!UNITY!" -batchmode -quit -nographics -projectPath "%PROJECT%" -executeMethod SurvivalBuild.BuildAndroid -logFile "%PROJECT%build_android.log" -buildTarget Android >> "%LOG%" 2>&1

set "RC=%errorlevel%"
call :log "build exit code = %RC%"
echo.
if %RC% neq 0 (
    echo [ERROR] Sborga upala (kod %RC%). Smotri build_android.log i build_bootstrap.log.
    echo Chastye prichiny: Android-modul ne doustanovilsya, licenziya ne aktivna, net interneta.
) else (
    echo [OK] Gotovo! APK: %PROJECT%Build\Android\3D-Survival-Game.apk
)
echo.
goto :end

:fail
echo.
echo [ERROR] Ne udalos najti/skachat Unity.
echo Prover internet, antivirus (on mozhet blokirovat skachivanie .exe) i prava papki.
echo Log: build_bootstrap.log
goto :end

:end
echo [done] podrobni v build_bootstrap.log
echo Nazhmi lyubuyu klavishu, chtoby zakryt...
pause >nul
exit /b

rem ---------- podprogrammy ----------
:log
echo %*
echo %*>>"%LOG%"
goto :eof

:download
set "URL=%~1"
set "OUT=%~2"
where curl >nul 2>nul
if %errorlevel%==0 (
    call :log "  curl %URL%"
    curl -L -o "%OUT%" "%URL%"
) else (
    call :log "  powershell Invoke-WebRequest %URL%"
    powershell -NoProfile -Command "Invoke-WebRequest -Uri '%URL%' -OutFile '%OUT%'"
)
goto :eof

:waitfile
set "TGT=%~1"
set "LIM=%~2"
set "W=0"
:wf
if exist "%TGT%" goto :wfdone
timeout /t 5 >nul
set /a W+=5
if %W% lss %LIM% goto :wf
:wfdone
goto :eof
