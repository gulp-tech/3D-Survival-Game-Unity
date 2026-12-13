@echo off
setlocal EnableDelayedExpansion
cd /d "%~dp0"
set "PROJECT=%~dp0"
set "LOG=%~dp0build_bootstrap.log"
echo [%date% %time%] === 3D Survival Game APK builder start === > "%LOG%"

rem ============================================================================
rem  3D Survival Game (Geriye Donus) - Android APK builder for WINDOWS
rem  SBORKA (bez avto-zagruzki Unity): nahodit uzhe ustanovlennuyu Unity
rem  (2020.3.35f1 ILI 6000.7.0f1 / Unity 6.7) + Android Build Support i sobiraet APK.
rem  Licenziya aktivruetsya odin raz vruchnuyu (vhod v Unity, 2FA), batch
rem  prosto sobiraet. Email/parol iz unity_account.txt ne obyazatelni pri
rem  uzhe aktivirovannoy licenzii.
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
    echo  Unity ne otkroet takoy proekt. Peemesti papku proekta v put BEZ
    echo  kirillici, naprimer C:\survival\ , i zapusti build_android.bat ottuda.
    echo.
    echo  Nazhmi lyubuyu klavishu dlya vihoda...
    pause >nul
    exit /b 1
) else (
    echo  Nazhmi lyubuyu klavishu, chtoby nachat sborke...
    pause >nul
)

set "UNITY="

rem Poisk uzhe ustanovlennoy Unity (Unity Hub / standartnie puti / PATH)
for %%p in (
    "C:\Program Files\Unity\Hub\Editor\6000.7.0f1\Editor\Unity.exe"
    "C:\Program Files\Unity\Hub\Editor\2020.3.35f1\Editor\Unity.exe"
    "C:\Unity\Hub\Editor\6000.7.0f1\Editor\Unity.exe"
    "C:\Unity\Hub\Editor\2020.3.35f1\Editor\Unity.exe"
    "%ProgramFiles%\Unity\Hub\Editor\6000.7.0f1\Editor\Unity.exe"
    "%ProgramFiles%\Unity\Hub\Editor\2020.3.35f1\Editor\Unity.exe"
    "C:\Program Files\Unity\Editor\Unity.exe"
    "C:\Unity\Editor\Unity.exe"
) do (
    if exist "%%~p" (
        set "UNITY=%%~p"
        call :log "found Unity: %%~p"
    )
)
if not defined UNITY (
    for /d %%v in ("%ProgramFiles%\Unity\Hub\Editor\*") do (
        if exist "%%v\Editor\Unity.exe" (
            set "UNITY=%%v\Editor\Unity.exe"
            call :log "found Hub Unity: %%v"
        )
    )
)
if not defined UNITY (
    for %%i in (Unity.exe) do ( if exist "%%~$PATH:i" ( set "UNITY=%%~$PATH:i" & call :log "found in PATH" ) )
)

if not defined UNITY (
    call :log "Unity ne naydena"
    echo.
    echo  [ERROR] Unity 2020.3.35f1 ne naydena na etom PK.
    echo  Ustanovi ee cherez Unity Hub:
    echo    1. https://unity.com/download  (Unity Hub)
    echo    2. Installs - Install Editor - 2020.3.35f1
    echo    3. Otmet funkciyu "Android Build Support" (SDK/NDK/JDK podtyanutsya sami)
    echo    4. Zapusti etot bat snova.
    echo.
    echo  Ili skachay installyatory vruchnuyu:
    echo    Editor : https://download.unity3d.com/download_unity/18e4db7a9996/Windows64EditorInstaller/UnitySetup64-2020.3.35f1.exe
    echo    Android: https://download.unity3d.com/download_unity/18e4db7a9996/TargetSupportInstaller/UnitySetup-Android-Support-for-Editor-2020.3.35f1.exe
    echo.
    echo  Nazhmi lyubuyu klavishu dlya vihoda...
    pause >nul
    exit /b 1
)

echo !UNITY!>"%PROJECT%unity_path.txt"
call :log "Using Unity: !UNITY!"

rem Aktivaciya licenzii (besplatnyy Unity ID)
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
    call :log "WARN: avto-aktivaciya ne proshla (kod %errorlevel%). Otkroy Unity odin raz i voydi v aktkayunt, zatem peresapusti bat."
) else (
    call :log "OK: licenziya aktivirovana"
)
echo.

rem Sborka APK
call :log "SBORKA APK..."
"!UNITY!" -batchmode -quit -nographics -projectPath "%PROJECT%" -executeMethod SurvivalBuild.BuildAndroid -logFile "%PROJECT%build_android.log" -buildTarget Android >> "%LOG%" 2>&1

set "RC=%errorlevel%"
call :log "build exit code = %RC%"
echo.
if %RC% neq 0 (
    echo [ERROR] Sborga upala (kod %RC%). Smotri build_android.log i build_bootstrap.log.
    echo Chastye prichiny: Android-modul ne ustanovlen, licenziya ne aktivna, net interneta,
    echo libo proekt v puti s kirillicey (peremesti v C:\survival\).
) else (
    echo [OK] Gotovo! APK: %PROJECT%Build\Android\3D-Survival-Game.apk
)
echo.
echo [done] podrobni v build_bootstrap.log
echo Nazhmi lyubuyu klavishu, chtoby zakryt...
pause >nul
exit /b

rem ---------- podprogrammy ----------
:log
echo %*
echo %*>>"%LOG%"
goto :eof
