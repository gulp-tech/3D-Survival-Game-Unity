# Mindustry Android build

This repository builds upstream Mindustry v160.8 for Android and adds phone-oriented improvements plus an experimental first-person astronaut mode. It is unrelated to the removed Unity survival prototype. Mindustry's original top-down view remains the default and can be restored at any time.

## Supported build: GitHub Actions

Run the **Mindustry Android APK** workflow from this branch (or push a change to `android-port/pc-game/`). It checks out Mindustry v160.8 and the matching Arc source commit, applies the patch in `pc-game/apply-phone-features.py`, prepares the Android Gradle build, packs the game sprites, builds and verifies the debug APK, then uploads the `Mindustry-Android-v160.8` artifact and publishes the APK plus SHA-256 file on this branch.

The workflow verifies the Android package ID, minimum SDK, APK signature, both sprite atlases, the five astronaut skins and hands texture, and the FPS/Arc class definitions in DEX. Build logs are retained on the branch if compilation fails. The Android build uses JDK 17 and Android SDK platform/build-tools 36.

## Local build (advanced)

Requirements: Git, Python 3, JDK 17, Android SDK platform 36/build-tools 36.0.0; set `ANDROID_HOME` or `ANDROID_SDK_ROOT`. The Android workflow is the canonical recipe because it also pins the matching Arc checkout and applies the Gradle/SDK compatibility adjustments needed by this upstream tag.

From this repository's root, prepare sibling source checkouts as the workflow does:

```sh
git clone --depth 1 --branch v160.8 https://github.com/Anuken/Mindustry.git Mindustry-v160.8
git clone https://github.com/Anuken/Arc.git Arc
git -C Arc fetch --depth=1 origin 7445105cd2683daf5b9ac7033ebb07265d3e814d
git -C Arc checkout --detach 7445105cd2683daf5b9ac7033ebb07265d3e814d
python3 android-port/pc-game/apply-phone-features.py Mindustry-v160.8
```

Then reproduce the **Prepare upstream sources for the Android build** and **Use a Gradle version supported by Mindustry's Android plugin** steps in `.github/workflows/mindustry-android.yml`, and run:

```sh
cd Mindustry-v160.8
./gradlew --no-daemon --max-workers=2 :tools:pack -Pbuildversion=160.8
./gradlew --no-daemon --max-workers=2 android:assembleDebug -Pbuildversion=160.8
```

The workflow locates the resulting APK under `android/build/outputs/apk/debug/`; its exact filename depends on the Gradle variant.

## Optional first-person mode

Enable **Settings → Game → First-person astronaut mode**. On desktop, **F3** toggles the view; on a phone, the overlay provides movement, look, fire, and mine controls. The selector offers exactly five astronaut suit colors and is disabled while connected to multiplayer. When first-person mode is enabled, the selected color is mapped to Mindustry's existing player color sent during connection. No custom network protocol or remote texture transfer is added.

The renderer and input implementation are experimental and need in-game validation on both desktop and Android. If the mode is not enabled, the original Mindustry renderer and controls remain in use. Source and textures are maintained in `pc-game/`.
