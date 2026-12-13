@echo off
setlocal EnableDelayedExpansion
cd /d "%~dp0"
set "PROJECT=%~dp0"
set "LOG=%~dp0build_bootstrap.log"
echo [%date% %time%] === 3D Survival Game APK builder start === > "%LOG%"

rem ============================================================================
rem  3D Survival Game (Geriye Donus) - Android APK builder for WINDOWS
rem  AVTONOMNYY: esli Unity ne ustanovlena - skachaet i tiho postavit Unity
rem  2020.3.35f1 + Android Build Support v ASCII-put C:\Unity\2020.3.35f1,
rem  aktivruet licenziyu i sobirot APK.
rem  Nuzhen besplatnyy Unity ID (email/parol) - sprosim pri pervom zapuske
rem  libo polozhi ih v unity_account.txt (stroka 1 = email, stroka 2 = parol).
rem  VAZHNO: proekt dolzhen lezhat v puti BEZ kirillici (napr. C:\survival\).
rem  Logi: build_bootstrap.log i build_android.log.
rem ============================================================================

echo.
echo  ============================================================
echo   3D Survival Game - Android builder
echo   (log: build_bootstrap.log  /  build_android.log)
echo  ============================================================
echo.

rem Preduprezhdenie pro kirillicu v puti proekta
echo %PROJECT% | findstr /R "[^ -~]" >nul 2>nul
if %errorlevel%==0 (
    echo  [VAZHNO] Proekt v puti s kirillicey: %PROJECT%
    echo  Unity mozhet ne otkryt takoy proekt. Rekomenduetsya peredvinut
    echo  papku proekta v put BEZ kirillici, naprimer C:\survival\ , i zapustit
    echo  build_android.bat ottuda.
    echo.
    echo  Nazhmi lyubuyu klavishu, chtoby prodolzhit (ili Ctrl+C dlya vihoda)...
    pause >nul
) else (
    echo  Nazhmi lyubuyu klavishu, chtoby nachat sborke...
    pause >nul
)

set "UNITY="
rem ASCII-put ustanovki (ne zavisit ot kirillici v profile polzovatelya)
set "INSTALL=C:\Unity\2020.3.35f1"

call :log "PROJECT = %PROJECT%"
call :log "INSTALL = %INSTALL%"

rem 1) Esli nash Unity uzhe stoit v nashem ASCII-puti - ispolzuem ego
if exist "%INSTALL%\Editor\Unity.exe" (
    set "UNITY=%INSTALL%\Editor\Unity.exe"
    call :log "ispolzuem ustanovlennuyu Unity: %INSTALL%"
    goto :haveunity
)

rem 2) Inache poprobuyem nayti suschestvuyuschuyu Unity (tolko kak pereopredelenie)
if not defined UNITY (
    for %%p in (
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
if not defined UNITY (
    for %%i in (Unity.exe) do ( if exist "%%~$PATH:i" ( set "UNITY=%%~$PATH:i" & call :log "found in PATH" ) )
)

rem 3) Esli vse esche net - skachivaem i stavim sami v ASCII-put
if not defined UNITY (
    call :log "Unity ne naydena - kachayu installyatory..."
    set "TMPD=%PROJECT%_unity_tmp"
    if not exist "!TMPD!" mkdir "!TMPD!"

    call :log "download editor..."
    call :download "https://download.unity3d.com/download_unity/18e4db7a9996/Windows64EditorInstaller/UnitySetup64-2020.3.35f1.exe" "!TMPD!\UnitySetup64.exe"
    if not exist "!TMPD!\UnitySetup64.exe" ( call :log "ERROR: editor not downloaded" & goto :fail )

    call :log "install editor v %INSTALL% (podozhdi, ~3 GB)..."
    "!TMPD!\UnitySetup64.exe" /S /D=!INSTALL!
    call :waitfile "!INSTALL!\Editor\Unity.exe" 600

    call :log "download android module..."
    call :download "https://download.unity3d.com/download_unity/18e4db7a9996/TargetSupportInstaller/UnitySetup-Android-Support-for-Editor-2020.3.35f1.exe" "!TMPD!\AndroidSupport.exe"
    if not exist "!TMPD!\AndroidSupport.exe" ( call :log "ERROR: android not downloaded" & goto :fail )

    call :log "install android module..."
    "!TMPD!\AndroidSupport.exe" /S /D=!INSTALL!

    if exist "!INSTALL!\Editor\Unity.exe" (
        set "UNITY=!INSTALL!\Editor\Unity.exe"
        call :log "Unity ustanovlena: !UNITY!"
    ) else (
        call :log "ERROR: Unity ne ustanovilas avtomaticheski."
        call :log "Skachay vruchnuyu UnitySetup64-2020.3.35f1.exe i Android Support i zapusti ih s /S /D=C:\Unity\2020.3.35f1"
        call :log "Editor: https://download.unity3d.com/download_unity/18e4db7a9996/Windows64EditorInstaller/UnitySetup64-2020.3.35f1.exe"
        call :log "Android: https://download.unity3d.com/download_unity/18e4db7a9996/TargetSupportInstaller/UnitySetup-Android-Support-for-Editor-2020.3.35f1.exe"
        goto :fail
    )
)

rem 4) Posledniy shans - dialog vybora (ochischaem put ot kashek i CR)
if not defined UNITY (
    call :log "otkryvayu dialog vybora Unity.exe..."
    powershell -NoProfile -Command "Add-Type -AssemblyName System.Windows.Forms; $f=New-Object System.Windows.Forms.OpenFileDialog; $f.Filter='Unity Editor|Unity.exe'; $f.Title='Select Unity.exe'; if($f.ShowDialog() -eq [System.Windows.Forms.DialogResult]::OK){ $f.FileName }" > "%TEMP%\unity_picker.txt" 2>nul
    if exist "%TEMP%\unity_picker.txt" (
        set /p UNITY=<"%TEMP%\unity_picker.txt"
        set "UNITY=!UNITY:"=!"
        if not exist "!UNITY!" set "UNITY="
    )
)

:haveunity
if not defined UNITY goto :fail
if not exist "!UNITY!" (
    call :log "UNITY ukazivaet ne na fayl: !UNITY!"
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
    echo Chastye prichiny: Android-modul ne doustanovilsya, licenziya ne aktivna, net interneta,
    echo libo proekt v puti s kirillicey (peremesti v C:\survival\).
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
