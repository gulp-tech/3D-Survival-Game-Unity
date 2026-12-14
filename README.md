# Aster-9: Frontier

A rebranded Android sci-fi expedition game built from upstream Mindustry v160.8. It keeps Mindustry's proven map, construction, resource, campaign and defense gameplay, then adds an Aster-9 space identity, optional experimental first-person controls, and a simpler online entry flow. The upstream game remains clearly credited; see [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) and [`LICENSE`](LICENSE).

## Play

- **Android APK:** [`android-port/Mindustry-Android-v160.8.apk`](android-port/Mindustry-Android-v160.8.apk) · [SHA-256](android-port/Mindustry-Android-v160.8.apk.sha256)
- **Online:** main menu → **Сетевая игра / Online**. Browse public community servers or create a server: choose **Создать сервер**, select a map, then **Создать сервер на этой карте**. Set the server name and port in the host dialog. A friend can join with your address from **Найти / добавить сервер**, or open the copied `aster9://` invite link on Android.
- **First-person mode:** optional in **Настройки → Игра**; on desktop press **F3**. The original top-down view remains the default. It has five astronaut suit palettes and touch/keyboard controls.

## Hosting from another home

The game server runs on the host device. For an Internet connection, the host network must accept inbound traffic on the chosen game port (default **6567**, both **TCP and UDP**) and forward it to the Android device. Share the host's public IP/domain, not its local `192.168.x.x` address. If the provider uses CGNAT or blocks inbound traffic, direct hosting will not work; use a public VPS/relay instead. This repository does not currently operate a central matchmaking, relay, account, or persistent-world service, so server discovery outside the built-in Mindustry community list is by invite/address.

## Build and source

- [Android build notes](android-port/README.md)
- [Source patcher and assets](android-port/pc-game/README.md)
- [CI workflow](.github/workflows/mindustry-android.yml)
- [Upstream Mindustry v160.8](https://github.com/Anuken/Mindustry/tree/v160.8)

The custom Android build is generated from Mindustry v160.8 commit `19a0f40d44514f4802a8b79770456e7e32e34da0` and Arc commit `7445105cd2683daf5b9ac7033ebb07265d3e814d`. The first-person renderer and controller are experimental and still need device-level gameplay testing. The original Unity prototype and old web port were removed; the historical GitHub repository name is unchanged.
