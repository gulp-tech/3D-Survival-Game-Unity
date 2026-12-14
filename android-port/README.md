# Aster-9: Frontier — Android build

The Android APK is generated from upstream Mindustry v160.8 and carries Aster-9 branding, a custom space menu, an online create/join flow, mobile quality-of-life updates, and an optional experimental first-person astronaut mode. Mindustry's original top-down strategy gameplay is still the core of the game and remains the default view.

## Online play and hosting

From the main menu choose **Сетевая игра / Online**. To host, choose **Создать сервер**, select a map, then **Создать сервер на этой карте**. The host dialog lets you name the server, choose a port, enter the public address and copy an `aster9://` invite. To join, use the public server browser or add the host's `IP:port` under **Найти / добавить сервер**. Opening an invite link on Android starts the installed game and prompts to connect.

A host on another home network must have a publicly reachable IP/domain and forward the chosen game port (default **6567**, **TCP and UDP**) to the Android device. Local Wi-Fi discovery does not cross the Internet. Some mobile carriers and ISPs use CGNAT or block inbound traffic; for those networks direct hosting will fail and a public VPS/relay is needed. The repository does not yet include or operate a hosted relay or dynamic global lobby directory; public custom sessions are shared by address/invite. Never expose a server on an untrusted network without considering access and moderation.

## GitHub Actions build

Run the **Aster-9: Frontier Android APK** workflow from this branch (or push a change to `android-port/pc-game/`). It checks out Mindustry v160.8 and the matching Arc source commit, applies `pc-game/apply-phone-features.py`, prepares the Android Gradle build, packs and checks the custom sprites, builds and verifies the debug APK, then uploads the `Aster-9-Frontier-Android-v160.8` artifact and publishes the APK plus SHA-256 file on this branch.

The workflow verifies the Android package ID, minimum SDK, APK signature, both sprite atlases, the Aster-9 menu art, five astronaut skins, hands texture, and FPS/online classes in DEX. Build logs are retained on the branch if compilation fails. The Android build uses JDK 17 and Android SDK platform/build-tools 36.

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

## Optional first-person mode

Enable **Settings → Game → First-person astronaut mode**. On desktop, **F3** toggles the view; on Android, the overlay provides movement, look, fire, and mine controls. The selector offers exactly five astronaut suit colors and is disabled while connected to multiplayer. When enabled, the selected color maps to Mindustry's existing player color sent during connection; no custom network protocol or remote texture transfer is added.

The renderer and input implementation are experimental and still need in-game validation on desktop and Android. Source, custom menu art, and textures are maintained in `pc-game/`.
