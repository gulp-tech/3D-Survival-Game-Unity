@echo off
setlocal EnableDelayedExpansion
:: ============================================================================
::  3D Survival Game (Geriye Dönüş) - Android APK builder for WINDOWS
::  ----------------------------------------------------------------------------
::  ПОЛНОСТЬЮ АВТОНОМНЫЙ: если Unity не установлена, батник сам скачает
::  Unity 2020.3.35f1 + Android Build Support (SDK/NDK/JDK в комплекте) и
::  тихо их поставит, активирует лицензию и соберёт APK.
::
::  Что нужно от тебя (один раз):
::   - Бесплатный Unity ID (https://id.unity.com). Его email/пароль батник
::     спросит при первом запуске (или положи в unity_account.txt:
::     строка 1 = email, строка 2 = пароль).
::   - Интернет (скачается ~3 ГБ Unity).
::
::  Результат: <проект>\Build\Android\3D-Survival-Game.apk
::  Лог:       <проект>\build_android.log
:: ============================================================================

set "PROJECT=%~dp0"
set "UNITY="
:: Куда ставим Unity (всегда доступно на запись без админа)
set "INSTALL=%LOCALAPPDATA%\Unity\2020.3.35f1"
:: Прямые ссылки на инсталляторы (hash версии 18e4db7a9996)
set "EDITOR_URL=https://download.unity3d.com/download_unity/18e4db7a9996/Windows64EditorInstaller/UnitySetup64-2020.3.35f1.exe"
set "ANDROID_URL=https://download.unity3d.com/download_unity/18e4db7a9996/TargetSupportInstaller/UnitySetup-Android-Support-for-Editor-2020.3.35f1.exe"

:: 0) Ручной переопределение пути
if exist "%PROJECT%unity_path.txt" (
    set /p UNITY=<"%PROJECT%unity_path.txt"
    if not exist "!UNITY!" set "UNITY="
)

:: 1) Поиск уже установленной Unity
if not defined UNITY (
    for %%p in (
        "%INSTALL%\Editor\Unity.exe"
        "C:\Program Files\Unity\Hub\Editor\2020.3.35f1\Editor\Unity.exe"
        "C:\Unity\Hub\Editor\2020.3.35f1\Editor\Unity.exe"
        "%ProgramFiles%\Unity\Hub\Editor\2020.3.35f1\Editor\Unity.exe"
        "C:\Program Files\Unity\Editor\Unity.exe"
        "C:\Unity\Editor\Unity.exe"
    ) do (
        if exist "%%~p" set "UNITY=%%~p"
    )
)

:: 2) Unity Hub (любая версия) / PATH / реестр
if not defined UNITY (
    set "HUB=%ProgramFiles%\Unity\Hub\Editor"
    if exist "!HUB!" (
        for /d %%v in ("!HUB!\*") do (
            if exist "%%v\Editor\Unity.exe" (
                if not defined FOUND set "UNITY=%%v\Editor\Unity.exe"
            )
        )
    )
)
if not defined UNITY (
    for %%i in (Unity.exe) do ( if exist "%%~$PATH:i" set "UNITY=%%~$PATH:i" )
)
if not defined UNITY (
    for /f "tokens=2*" %%a in ('reg query "HKLM\SOFTWARE\Unity Technologies\Unity Editor\Installs" /s /v "" 2^>nul ^| findstr /i "REG_SZ"') do (
        if exist "%%b" set "UNITY=%%b"
    )
)
if not defined UNITY (
    for /f "tokens=2*" %%a in ('reg query "HKCU\Software\Unity Technologies\Unity Editor\Installs" /s /v "" 2^>nul ^| findstr /i "REG_SZ"') do (
        if exist "%%b" set "UNITY=%%b"
    )
)

:: 3) НЕ НАЙДЕНО -> скачиваем и ставим сами
if not defined UNITY (
    echo Unity 2020.3.35f1 не найдена - скачиваю редактор и Android-модуль...
    set "TMPD=%PROJECT%_unity_tmp"
    if not exist "!TMPD!" mkdir "!TMPD!"

    call :download "!EDITOR_URL!" "!TMPD!\UnitySetup64.exe"
    echo Устанавливаю Unity Editor (это займёт несколько минут)...
    "!TMPD!\UnitySetup64.exe" /S /D=!INSTALL!
    timeout /t 3 >nul

    call :download "!ANDROID_URL!" "!TMPD!\AndroidSupport.exe"
    echo Устанавливаю Android Build Support (SDK/NDK/JDK)...
    "!TMPD!\AndroidSupport.exe" /S /D=!INSTALL!
    timeout /t 3 >nul

    if exist "!INSTALL!\Editor\Unity.exe" set "UNITY=!INSTALL!\Editor\Unity.exe"
)

:: 4) Всё ещё нет -> диалог выбора файла
if not defined UNITY (
    echo Не удалось скачать/найти Unity. Укажи Unity.exe вручную в диалоге.
    powershell -NoProfile -Command "Add-Type -AssemblyName System.Windows.Forms; $f=New-Object System.Windows.Forms.OpenFileDialog; $f.Filter='Unity Editor|Unity.exe'; $f.Title='Select Unity.exe'; if($f.ShowDialog() -eq [System.Windows.Forms.DialogResult]::OK){ $f.FileName }" > "%TEMP%\unity_picker.txt" 2>nul
    if exist "%TEMP%\unity_picker.txt" (
        set /p UNITY=<"%TEMP%\unity_picker.txt"
        if not exist "!UNITY!" set "UNITY="
    )
)

if not defined UNITY (
    echo.
    echo [ERROR] Unity Editor не найден и не скачался.
    echo Проверь интернет и права доступа, либо установи Unity 2020.3.35f1 вручную.
    echo.
    pause
    exit /b 1
)

:: Сохраняем путь на будущее
echo !UNITY!>"%PROJECT%unity_path.txt"

echo Using Unity: !UNITY!
echo Project:     %PROJECT%
echo.

:: 5) Активация лицензии (нужен бесплатный Unity ID)
set "UEMAIL="
set "UPASS="
if exist "%PROJECT%unity_account.txt" (
    for /f "usebackq tokens=*" %%a in ("%PROJECT%unity_account.txt") do (
        if not defined UEMAIL (set "UEMAIL=%%a") else if not defined UPASS (set "UPASS=%%a")
    )
) else (
    set /p UEMAIL=Unity email (Unity ID): 
    set /p UPASS=Unity password: 
)
echo Активация Unity-лицензии...
"!UNITY!" -batchmode -nographics -username "!UEMAIL!" -password "!UPASS!" -quit
if %errorlevel% neq 0 (
    echo [WARN] Авто-активация не прошла. Запусти Unity вручную один раз (залогинься),
    echo затем перезапусти этот батник. Сборка, возможно, всё равно пройдёт.
) else (
    echo [OK] Лицензия активирована.
)
echo.

:: 6) Сборка APK
"!UNITY!" -batchmode -quit -nographics ^
    -projectPath "%PROJECT%" ^
    -executeMethod SurvivalBuild.BuildAndroid ^
    -logFile "%PROJECT%build_android.log" ^
    -buildTarget Android

set "RC=%errorlevel%"
echo.
if %RC% neq 0 (
    echo [ERROR] Сборка упала (код %RC%). Смотри build_android.log.
    echo Частые причины: модуль Android не доустановился, или лицензия не активна.
) else (
    echo [OK] Готово! APK: %PROJECT%Build\Android\3D-Survival-Game.apk
)
echo.
pause
goto :eof

:: ---------- подпрограмма скачивания ----------
:download
set "URL=%~1"
set "OUT=%~2"
where curl >nul 2>nul
if %errorlevel%==0 (
    curl -L -o "%OUT%" "%URL%"
) else (
    powershell -NoProfile -Command "Invoke-WebRequest -Uri '%URL%' -OutFile '%OUT%'"
)
exit /b
