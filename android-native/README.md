# Standalone Android mobile edition

This directory builds an offline, landscape Android game with touch controls. It is a standalone mobile adaptation of the survival-game concept; it does not export the Unity scenes or Unity asset-store models. The implementation uses an Android WebView with locally bundled Three.js and procedural low-poly 3D scenery. It makes no network requests and declares no Internet permission.

## Build locally

Requirements: JDK 17 and Android SDK platform/build tools 35.

```sh
cd android-native
./gradlew :app:assembleDebug
```

The installable debug-signed APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

The GitHub Actions workflow `.github/workflows/android-native-build.yml` builds and verifies the APK, uploads a 30-day workflow artifact, and attaches a named APK to a GitHub Release. It can be triggered manually or runs when this directory changes on the mobile-port branch.

## Mobile controls and gameplay

- Landscape, full-screen presentation.
- Left virtual stick for movement; drag the open right side to turn the camera.
- Gather wood, stone, and berries; drink at the pond; eat supplies.
- Fight wolves, craft a stone axe, build a healing campfire and a shelter.
- Hunger, thirst, health, and a day/night cycle; wolves become more aggressive after dark.
- Progress is saved locally on the device.

Three.js is bundled from npm package `three@0.149.0`; its MIT license is included in `THREE-LICENSE.txt`.
