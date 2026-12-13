# Android port of a PC source game

The selected game is **Mindustry**, a complete PC tower-defense/RTS written in Java. This Android build is produced from Mindustry's own Android module, not from a replacement demo or a prebuilt third-party APK.

- Upstream source: <https://github.com/Anuken/Mindustry>
- Source tag: `v160.8`
- Source commit: `19a0f40d44514f4802a8b79770456e7e32e34da0`
- License: GPL-3.0 (the upstream license and full source remain at the linked repository)
- Matching Arc dependency: commit `7445105cd2683daf5b9ac7033ebb07265d3e814d`, checked out next to Mindustry as `../Arc`
- Android build: `./gradlew :tools:pack -Pbuildversion=160.8`, then `./gradlew android:assembleDebug -Pbuildversion=160.8` (do not pass `-PnoLocalArc`)
- CI minimum Android version: API 24 / Android 7.0, so D8 keeps Arc's default interface methods intact.

The GitHub Actions workflow `Build Mindustry Android Port` checks out that upstream tag and its exact Arc dependency commit (`7445105cd2683daf5b9ac7033ebb07265d3e814d`) as a local composite build, avoiding JitPack binary mismatches. It uses a compatible Gradle version and Maven Central mirror, runs `:tools:pack` to generate both required sprite atlases, and builds the installable debug APK. The CI build raises minSdk to 24 to avoid the Android Gradle toolchain desugaring Arc's default interface methods into abstract methods; this addresses the earlier `AbstractMethodError`. Debug minification is disabled to avoid an upstream R8 failure; the game sources and gameplay are not replaced.

Arc's `arc-core` keeps `unsafe.jar` as `compileOnly` and folds it into its standalone JAR. With the local composite build, Android consumes the Arc project/classes variant instead, which omits those runtime helpers. The workflow therefore adds `Arc/arc-core/unsafe/unsafe.jar` to the Android runtime dependencies. This supplies `Java16Buffers` (used on Android API 35 and newer) and `UnsafeBuffers`, fixing the reported `NoClassDefFoundError` during font generation.

The build also adds a phone quick guide in Settings, exposes background pause in mobile game settings, and adds a per-save restore button for the previous autosave/overwrite backup. Restoring swaps the current save into the backup position rather than discarding it. The guide and backup messages have Russian and English text. Mindustry's UI scaling, touch hints, save export, and one-generation backup remain available as before. Before publishing the APK, CI verifies the package ID, minSdk, signature, both sprite atlases, and the Arc helper-class definitions in DEX.
