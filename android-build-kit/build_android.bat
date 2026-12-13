@echo off
setlocal EnableDelayedExpansion
cd /d "%~dp0"
set "PROJECT=%~dp0"
set "LOG=%~dp0build_bootstrap.log"
echo [%date% %time%] === 3D Survival Game APK builder start === > "%LOG%"

:: ============================================================================
::  3D Survival Game (Geriye Dönüş) - Android APK builder for WINDOWS
::  АВТОНОМНЫЙ: если Unity не найдена - скачает и тихо поставит Unity
::  2020.3.35f1 + Android Build Support, активирует лицензию и соберёт APK.
::  Нужен бесплатный Unity ID (email/пароль) - спросим при первом запуске
::  либо положи их в unity_account.txt (строка 1 = email, строка 2 = пароль).
::  Логи пишутся в build_bootstrap.log и build_android.log.
:: ============================================================================

echo.
echo  ============================================================
echo   3D Survival Game - Android builder
echo   (лог: build_bootstrap.log  /  build_android.log)
echo  ============================================================
echo.
echo  Нажми любую клавишу, чтобы начать сборку...
pause >nul

set "UNITY="
set "INSTALL=%LOCALAPPDATA%\Unity\2020.3.35f1"
set "EDITOR_URL=https://download.unity3d.com/download_unity/18e4db7a9996/Windows64EditorInstaller/UnitySetup64-2020.3.35f1.exe"
set "ANDROID_URL=https://download.unity3d.com/download_unity/18e4db7a9996/TargetSupportInstaller/UnitySetup-Android-Support-for-Editor-2020.3.35f1.exe"

call :log "PROJECT = %PROJECT%"
call :log "INSTALL = %INSTALL%"

:: 0) Ручной переопределение пути
if exist "%PROJECT%unity_path.txt" (
    set /p UNITY=<"%PROJECT%unity_path.txt"
    if not exist "!UNITY!" set "UNITY="
    call :log "unity_path.txt -> !UNITY!"
)

:: 1) Поиск уже установленной Unity (без реестра - он ненадёжен в batch)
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

:: 2) Любая версия в Unity Hub + PATH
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

:: 3) НЕ НАЙДЕНО -> скачиваем и ставим сами
if not defined UNITY (
    call :log "Unity не найдена - качаю инсталляторы..."
    set "TMPD=%PROJECT%_unity_tmp"
    if not exist "!TMPD!" mkdir "!TMPD!"

    call :log "download editor..."
    call :download "!EDITOR_URL!" "!TMPD!\UnitySetup64.exe"
    if not exist "!TMPD!\UnitySetup64.exe" ( call :log "ERROR: editor not downloaded" & goto :fail )

    call :log "install editor (подожди, ~3 ГБ)..."
    "!TMPD!\UnitySetup64.exe" /S /D=!INSTALL!
    call :waitfile "!INSTALL!\Editor\Unity.exe" 600

    call :log "download android module..."
    call :download "!ANDROID_URL!" "!TMPD!\AndroidSupport.exe"
    if not exist "!TMPD!\AndroidSupport.exe" ( call :log "ERROR: android not downloaded" & goto :fail )

    call :log "install android module..."
    "!TMPD!\AndroidSupport.exe" /S /D=!INSTALL!
    call :waitfile "!INSTALL!\Editor\Data\PlaybackEngines\AndroidPlayer\UnityEditor.Android.Extensions.dll" 300

    if exist "!INSTALL!\Editor\Unity.exe" (
        set "UNITY=!INSTALL!\Editor\Unity.exe"
        call :log "Unity установлена: !UNITY!"
    )
)

:: 4) Всё ещё нет -> диалог выбора файла
if not defined UNITY (
    call :log "открываю диалог выбора Unity.exe..."
    powershell -NoProfile -Command "Add-Type -AssemblyName System.Windows.Forms; $f=New-Object System.Windows.Forms.OpenFileDialog; $f.Filter='Unity Editor|Unity.exe'; $f.Title='Select Unity.exe'; if($f.ShowDialog() -eq [System.Windows.Forms.DialogResult]::OK){ $f.FileName }" > "%TEMP%\unity_picker.txt" 2>nul
    if exist "%TEMP%\unity_picker.txt" (
        set /p UNITY=<"%TEMP%\unity_picker.txt"
        if not exist "!UNITY!" set "UNITY="
    )
)

if not defined UNITY (
    call :log "FATAL: Unity не найдена"
    goto :fail
)

echo !UNITY!>"%PROJECT%unity_path.txt"
call :log "Using Unity: !UNITY!"

:: 5) Активация лицензии (бесплатный Unity ID)
set "UEMAIL="
set "UPASS="
if exist "%PROJECT%unity_account.txt" (
    for /f "usebackq tokens=*" %%a in ("%PROJECT%unity_account.txt") do (
        if not defined UEMAIL (set "UEMAIL=%%a") else if not defined UPASS (set "UPASS=%%a")
    )
    call :log "прочитал unity_account.txt"
) else (
    set /p UEMAIL=Unity email (Unity ID): 
    set /p UPASS=Unity password: 
)
call :log "активация лицензии..."
"!UNITY!" -batchmode -nographics -username "!UEMAIL!" -password "!UPASS!" -quit >> "%LOG%" 2>&1
if %errorlevel% neq 0 (
    call :log "WARN: авто-активация не прошла (код %errorlevel%). Возможно, нужен ручной вход в Unity один раз."
) else (
    call :log "OK: лицензия активирована"
)
echo.

:: 6) Сборка APK
call :log "СБОРКА APK..."
"!UNITY!" -batchmode -quit -nographics -projectPath "%PROJECT%" -executeMethod SurvivalBuild.BuildAndroid -logFile "%PROJECT%build_android.log" -buildTarget Android >> "%LOG%" 2>&1

set "RC=%errorlevel%"
call :log "build exit code = %RC%"
echo.
if %RC% neq 0 (
    echo [ERROR] Сборка упала (код %RC%). Смотри build_android.log и build_bootstrap.log.
    echo Частые причины: Android-модуль не доустановился, лицензия не активна, нет интернета.
) else (
    echo [OK] Готово! APK: %PROJECT%Build\Android\3D-Survival-Game.apk
)
echo.
goto :end

:fail
echo.
echo [ERROR] Не удалось найти/скачать Unity.
echo Проверь интернет, антивирус (он может блокировать скачивание .exe) и права папки.
echo Лог: build_bootstrap.log
goto :end

:end
echo [done] подробности в build_bootstrap.log
echo Нажми любую клавишу, чтобы закрыть...
pause >nul
exit /b

:: ---------- подпрограммы ----------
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
