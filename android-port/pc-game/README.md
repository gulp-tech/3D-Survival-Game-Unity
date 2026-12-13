# Android port of a PC source game

The selected game is **Mindustry**, a complete PC tower-defense/RTS written in Java. This Android build is produced from Mindustry's own Android module, not from a replacement demo or a prebuilt third-party APK.

- Upstream source: <https://github.com/Anuken/Mindustry>
- Source tag: `v160.8`
- Source commit: `19a0f40d44514f4802a8b79770456e7e32e34da0`
- License: GPL-3.0 (the upstream license and full source remain at the linked repository)
- Matching Arc dependency: commit `7445105cd2683daf5b9ac7033ebb07265d3e814d`, checked out next to Mindustry as `../Arc`
- Android build: `./gradlew :tools:pack -Pbuildversion=160.8`, then `./gradlew android:assembleDebug -Pbuildversion=160.8` (do not pass `-PnoLocalArc`)

The GitHub Actions workflow `Build Mindustry Android Port` checks out that upstream tag and its exact Arc dependency commit (`7445105cd2683daf5b9ac7033ebb07265d3e814d`) as a local composite build, avoiding a runtime mismatch between JitPack's Arc binaries. It uses a compatible Gradle version and Maven Central mirror, explicitly runs `:tools:pack` to generate both required sprite atlases, then builds and validates the installable debug APK. Debug minification is disabled in the temporary CI checkout to avoid an upstream Android Gradle Plugin/R8 failure; the game sources and gameplay are not replaced. The workflow checks that both atlases are present in the APK, publishes an artifact, and saves it at `android-port/Mindustry-Android-v160.8.apk` on this branch.
