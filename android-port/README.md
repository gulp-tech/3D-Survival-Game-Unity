# Aster-9: Frontier — Android build

The Android preview APK is generated from upstream Mindustry v160.8 and carries Aster-9 branding, a custom space menu, an online create/join flow, mobile quality-of-life updates, and first-person astronaut gameplay. The FPS patch uses Mindustry's native movement mode, separate touch/desktop pitch conventions, independent fire/mine/build inputs, and CPU-projected 3D ore crystals, extruded structures, and procedural player/robot models. It uses the side-by-side package ID `com.gulptech.aster9frontier.preview`, so the preview can be installed without replacing an earlier Aster-9 install. It supports Android 7 (API 24) and newer on ARM64, ARMv7, x86, and x86-64 phones; its native libraries and APK entries are checked for 16 KiB page alignment. In-game camera and controls are always first-person; there is no top-down gameplay toggle or fallback. Menus remain conventional 2D UI. A successful build does not replace a real-device touch and performance test.

## Online play and hosting

From the main menu choose **Сетевая игра / Online**. To host, choose **Создать сервер**, select a map, then **Создать сервер на этой карте**. The host dialog lets you name the server, choose a port, enter the public address and copy an `aster9://` invite. To join, use the public server browser or add the host's `IP:port` under **Найти / добавить сервер**. Opening an invite link on Android starts the installed game and prompts to connect.

A host on another home network must have a publicly reachable IP/domain and forward the chosen game port (default **6567**, **TCP and UDP**) to the Android device. Local Wi-Fi discovery does not cross the Internet. Some mobile carriers and ISPs use CGNAT or block inbound traffic; for those networks direct hosting will fail and a public VPS/relay is needed. The repository does not yet include or operate a hosted relay or dynamic global lobby directory; public custom sessions are shared by address/invite. Never expose a server on an untrusted network without considering access and moderation.

## GitHub Actions build

Run the **Aster-9: Frontier Preview Android APK** workflow from this branch (or push a change to `android-port/pc-game/`). It checks out Mindustry v160.8 and the matching Arc source commit, validates the selected animation assets, tests transparent-edge cleanup, applies `pc-game/apply-phone-features.py`, prepares the Android Gradle build, packs and checks the custom sprites, builds and verifies the preview APK, and uploads the `Aster-9-Frontier-Preview-Android-v160.8` artifact with its SHA-256 file (30-day retention). Each successful build publishes a direct-download APK and checksum on a uniquely tagged GitHub Release. The preview uses the committed, openly shared `android-port/aster9-preview.p12` debug keystore so later preview builds can update it in place; it is not a production/Play Store signing key. APKs below 100,000,000 bytes are also published on this branch; larger APKs stay out of Git because GitHub rejects repository files at or above its per-file size limit.

The workflow verifies the Android package ID, min/target SDK, APK v2/v3 signatures, all four common Android ABIs (arm64-v8a, armeabi-v7a, x86, and x86_64), 16 KiB ZIP and ELF load-segment alignment, both sprite atlases, the Aster-9 menu art, five astronaut skins, the FPS hands/online-player animations and muzzle flashes, and FPS/online classes in DEX. Build logs are retained on the branch if compilation fails. The Android build uses JDK 17 and Android SDK platform/build-tools 36.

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

Then reproduce the **Prepare upstream sources for the Android build** and **Use a Gradle version supported by Mindustry's Android plugin** steps in `.github/workflows/mindustry-android.yml`, and run the Gradle commands below. The raw `assembleDebug` output still needs the workflow's final APK-processing step (16 KiB `zipalign`, re-signing, and verification) before it is suitable for modern devices.

```sh
cd Mindustry-v160.8
./gradlew --no-daemon --max-workers=2 :tools:pack -Pbuildversion=160.8
./gradlew --no-daemon --max-workers=2 android:assembleDebug -Pbuildversion=160.8
```

## First-person gameplay

The FPS renderer is mandatory for gameplay. Android provides a dynamic left-side movement stick, touch look, **RUN**, **MINE**, and **FIRE** buttons; dragging the stick up moves forward and down moves backward, while swiping up on the right raises the view. Desktop uses WASD, mouse look, left-click fire, right-click mine, and the configured Boost key. The stick includes a responsive curve and frame-rate-independent smoothing. There is no F3 toggle, optional FPS setting, or top-down gameplay fallback. A short respawn overlay is used instead of reverting the camera. Menus remain 2D.

Five astronaut suit colors are available before hosting or joining. The selected color uses Mindustry's existing player-color field; no custom network protocol or remote texture transfer is added. World astronauts/robots and the first-person suit, articulated arms, gloves, rifle, and muzzle flash are generated from shaded geometry; gameplay does not depend on the legacy hand/player sprite frames. The source/legacy art is still validated by the existing asset pipeline, and the current environment has no Android runtime for an on-device launch test.

Source, legacy animation art, custom menu art, and textures are maintained in `pc-game/`.
