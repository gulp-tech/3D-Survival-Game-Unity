# Mobile Port — 3D Survival Game (Geriye Dönüş)

This project was ported to run on **Android** and **iOS** with full touch controls,
mobile-appropriate quality settings, and a reproducible package manifest.

Unity version: **2020.3.35f1** · Render pipeline: **URP 10.8.0** · Input: **Input System 1.0.2**

---

## What was added (no scene editing required)

All mobile logic lives in `Assets/Survival 3D/Scripts/Mobile/`:

| File | Purpose |
|------|---------|
| `MobileInputManager.cs` | Central touch state hub. Virtual joystick → `MoveVector`; look area → `LookDelta`; buttons fire events. `DontDestroyOnLoad`. |
| `VirtualJoystick.cs` | Floating bottom-left joystick (drag anywhere to spawn). |
| `TouchLookArea.cs` | Right ~60% of screen = drag-to-look. |
| `MobileButton.cs` | Round, sprite-less touch button. |
| `MobileControlsUI.cs` | Builds the whole control canvas at runtime (joystick + ATK/JUMP/E/ALT/INV/ROT buttons). |
| `MobileBootstrap.cs` | `[RuntimeInitializeOnLoadMethod]` auto-installs everything on Game-scene load (and re-installs after death → menu → new game). Forces landscape + fullscreen + framerate/quality on mobile. |
| `MobilePerformance.cs` | Picks `QualitySettings` level from RAM/cores, caps framerate, disables MSAA/shadows cost on handhelds. |

The port reuses the **existing** Input System actions (keyboard/mouse keep working on
desktop and in the Editor), and reads from `MobileInputManager` as an extra input source
in `PlayerController`, `EquipManager`, `InteractionManager`, and `EquipBuildingKit`.

### Touch controls
- **Left side**: virtual joystick → move.
- **Right side (drag)**: look / camera.
- **ATK** (big, bottom-right): attack / gather / **place building**.
- **ALT**: alternate action / **cancel building**.
- **E**: interact (pick up, open, etc.).
- **JUMP**: jump.
- **INV** (top-right): toggle inventory.
- **ROT** (appears only while placing a building): rotate 45° per tap.

While the inventory / crafting / building-recipe window is open, the gameplay buttons
auto-hide so you can tap slots without moving the camera. The building **recipe selection**
uses the game's normal UI buttons, which already work with touch.

---

## Project / build settings applied

- `Packages/manifest.json` — added (was missing). Pins URP 10.8.0 + Input System 1.0.2
  plus the standard 2020.3 modules so the project opens and builds reproducibly.
- `ProjectSettings/ProjectSettings.asset`:
  - App identifiers for `Android` (`com.Diamond.ThreeDSurvivalGameGeriyeDonus`) and
    `iPhone` (same reverse-DNS).
  - `AndroidTargetArchitectures: 3` (ARMv7 + ARM64 — satisfies the Play Store 64-bit rule).
  - `AndroidMinSdkVersion: 21` (Android 5.0+).
- `Post-Processing/Medium.asset` (the mobile-default URP level):
  - Main-light shadow map reduced **4096 → 2048** for phone GPUs.
  - Android / iPhone already default to the **Medium** quality level (index 0).
- Removed `using UnityEditor;` from `Inventory.cs` (broke IL2CPP/mobile builds).
- Removed unused `System.Security.Cryptography` imports from the resource scripts;
  kept the `Unity.Mathematics` `quaternion` usage they actually rely on.
- `Bed.cs` no longer imports the unused `Unity.Mathematics`.
- `PlayerNeeds.Die()` / `PlayerController` / `EquipManager` no longer touch the (nonexistent)
  desktop cursor when running on a handheld.

---

## Build steps

### Android
1. Open the project in **Unity 2020.3.35f1** (URP + Input System install automatically).
2. `File ▸ Build Settings ▸ Android` → `Switch Platform`.
3. `Player Settings`:
   - **Identification**: Package Name `com.Diamond.ThreeDSurvivalGameGeriyeDonus`,
     Version `0.1`, Bundle Version Code `1`.
   - **Other Settings ▸ Rendering**: Color Space **Linear**, **Auto Graphics API** on,
     **Multithreaded Rendering** on.
   - **Other Settings ▸ Configuration**: Scripting Backend **IL2CPP**,
     Target Architectures **ARMv7 + ARM64**.
   - **Minimum API Level** 21, **Target API Level** (highest installed).
4. (Optional) Generate / select a keystore under **Publishing Settings** for a release keystore.
5. `Build` → produces an `.aab` (preferred for Play Store) or `.apk`.

> To test the touch UI on desktop, open `MobileControlsUI` and set
> **Force Show On Desktop = true** (or temporarily). Mouse-drag on the right side looks;
> WASD still moves.

### iOS
1. On macOS with Xcode, `Build Settings ▸ iOS` → `Switch Platform`.
2. `Player Settings`:
   - **Identification**: Bundle Identifier `com.Diamond.ThreeDSurvivalGameGeriyeDonus`,
     Version `0.1`, Build `0`, **Target SDK** Device SDK, **Target Minimum iOS Version** 11.0.
   - **Camera Usage Description** etc. can stay empty (game uses no device sensors).
3. `Build` → opens an Xcode project → sign with your Apple Developer team → run on device.

---

## Known limitations / next steps
- Splash screen / app icon are still Unity defaults — replace under
  `Player Settings ▸ Splash Image` and `Icons` for a store-ready build.
- No on-screen sensitivity slider yet (constants live on `MobileInputManager`).
- Save data uses the project's existing mechanism; verify it works on
  `Application.persistentDataPath` on each platform (it does by default).
