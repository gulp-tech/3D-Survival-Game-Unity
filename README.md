# Mindustry Android source build

This repository now contains an Android build pipeline for upstream Mindustry v160.8, with mobile quality-of-life fixes and an experimental optional first-person astronaut mode. The original Unity survival project and its Android web/Capacitor port have been removed; the historical repository name is unchanged.

Mindustry remains the default game. The FPS mode is opt-in in **Settings → Game**, can be switched off at any time, and is implemented as a client-side camera/render/input layer over the existing game world. It adds five suit palettes, touch movement/look/fire/mine controls, and a desktop F3 toggle. The mode has not yet been validated in a running game; use the normal Mindustry view if you encounter problems.

- **Android build and test notes:** [`android-port/README.md`](android-port/README.md)
- **Patch sources and assets:** [`android-port/pc-game/README.md`](android-port/pc-game/README.md)
- **Upstream Mindustry:** [`Anuken/Mindustry` v160.8](https://github.com/Anuken/Mindustry/tree/v160.8)
- **Automated build:** [`.github/workflows/mindustry-android.yml`](.github/workflows/mindustry-android.yml)

The build is based on Mindustry v160.8 commit `19a0f40d44514f4802a8b79770456e7e32e34da0` and matching Arc source commit `7445105cd2683daf5b9ac7033ebb07265d3e814d`. The source additions and build artifacts are distributed under GPL-3.0; see [`LICENSE`](LICENSE) and [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) for the bundled third-party license notices.
