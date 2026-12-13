#!/usr/bin/env bash
# ============================================================================
#  3D Survival Game (Geriye Dönüş) - Android APK builder for macOS / Linux
#  Place this script at the ROOT of the project and run:  bash build_android.sh
#  Requires Unity 2020.3.35f1 with "Android Build Support" installed.
#  Result: <project>/Build/Android/3D-Survival-Game.apk
# ============================================================================
set -e
PROJECT="$(cd "$(dirname "$0")" && pwd)"
UNITY=""

# macOS Unity Hub
if [ -d "/Applications/Unity/Hub/Editor" ]; then
    for v in /Applications/Unity/Hub/Editor/*; do
        if [ -x "$v/Unity.app/Contents/MacOS/Unity" ]; then UNITY="$v/Unity.app/Contents/MacOS/Unity"; fi
    done
fi
# Linux Unity Hub
if [ -z "$UNITY" ] && [ -d "/opt/unity/Editor" ]; then
    UNITY="/opt/unity/Editor/Unity"
fi
if [ -z "$UNITY" ] && [ -d "$HOME/Unity/Hub/Editor" ]; then
    for v in "$HOME/Unity/Hub/Editor"/*; do
        if [ -x "$v/Editor/Unity" ]; then UNITY="$v/Editor/Unity"; fi
    done
fi

if [ -z "$UNITY" ]; then
    echo "[ERROR] Unity Editor not found. Install Unity 2020.3.35f1 + Android Build Support."
    exit 1
fi

echo "Using Unity: $UNITY"
"$UNITY" -batchmode -quit -nographics \
    -projectPath "$PROJECT" \
    -executeMethod SurvivalBuild.BuildAndroid \
    -logFile "$PROJECT/build_android.log" \
    -buildTarget Android

echo "[OK] Build finished: $PROJECT/Build/Android/3D-Survival-Game.apk"
