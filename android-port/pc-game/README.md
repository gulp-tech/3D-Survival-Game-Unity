# Mindustry Android source patch

This directory contains source additions for the Mindustry v160.8 Android build. It is not a separate PC game or a Unity project.

- Upstream: `Anuken/Mindustry` tag `v160.8`, commit `19a0f40d44514f4802a8b79770456e7e32e34da0`.
- Patch script: `apply-phone-features.py`; applies the phone guide/save-recovery changes and copies the experimental first-person mode and six textures into a clean checkout.
- First-person source: `src/mindustry/graphics/FpsMode.java`.
- Visual assets: five suit color choices (`assets/fps-astronaut-0.png` through `-4.png`) and the hands overlay (`assets/fps-first-person-hands.png`).
- Build and validation instructions: [`../README.md`](../README.md).

The F3 desktop toggle, touch controls, renderer integration, and multiplayer skin display are experimental and have not yet been validated by compiling and launching the game. When first-person mode is enabled, the selected multiplayer skin maps to the existing player connection color; it does not add a network protocol for exchanging custom skins.
