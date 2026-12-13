# Android port of a PC source game

The selected game is **Mindustry**, a complete PC tower-defense/RTS written in Java. This Android build is produced from Mindustry's own Android module, not from a replacement demo or a prebuilt third-party APK.

- Upstream source: <https://github.com/Anuken/Mindustry>
- Source tag: `v160.8`
- Source commit: `19a0f40d44514f4802a8b79770456e7e32e34da0`
- License: GPL-3.0 (the upstream license and full source remain at the linked repository)
- Matching Arc dependency: commit `7445105cd2683daf5b9ac7033ebb07265d3e814d`, checked out next to Mindustry as `../Arc`
- Android build: `./gradlew :tools:pack -Pbuildversion=160.8`, then `./gradlew android:assembleDebug -Pbuildversion=160.8` (do not pass `-PnoLocalArc`)
- CI minimum Android version: API 24 / Android 7.0, so D8 keeps Arc's default interface methods intact.

The GitHub Actions workflow `Build Mindustry Android Port` checks out that upstream tag and its exact Arc dependency commit (`7445105cd2683daf5b9ac7033ebb07265d3e814d`) as a local composite build, avoiding JitPack binary mismatches. It uses a compatible Gradle version and Maven Central mirror, runs `:tools:pack` to generate both required sprite atlases, and builds the installable debug APK. The CI build raises minSdk to 24 to avoid the Android Gradle toolchain desugaring Arc's default interface methods into abstract methods; this directly addresses the `AbstractMethodError` seen on launch. Debug minification is disabled to avoid an upstream R8 failure; the game sources and gameplay are not replaced. The workflow verifies the package ID, minSdk, signature, and both atlas assets before publishing the APK at `android-port/Mindustry-Android-v160.8.apk`.
