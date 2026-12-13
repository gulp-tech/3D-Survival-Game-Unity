# Android port

This is a source-derived Android port of the Unity survival project. The Android app packages the WebGL client in a landscape, full-screen Capacitor shell; the scene, prefab placements, models, textures, items, recipes, and structures are exported from the Unity project during the build. All game files are bundled locally, so gameplay does not require a server or an internet connection.

## Build an installable debug APK

Requirements: Node.js 22+, Python 3, JDK 21, Android SDK platform/build-tools 35.

```sh
cd android-port/web
npm ci
npm run android:apk
```

The APK is written to `android-port/web/android/app/build/outputs/apk/debug/app-debug.apk`.

The GitHub Actions workflow `Build Source-Derived Android APK` builds the same APK, publishes a workflow artifact, and saves a copy at `android-port/3D-Survival-Game-Android.apk` on this branch. The Unity Editor and Unity license are not needed for this source-derived build.

The APK is a debug build signed with Gradle's default debug key, intended for sideloading/testing. It is not the original Unity-generated APK and is not suitable for Play Store publishing without a separately signed release build.
