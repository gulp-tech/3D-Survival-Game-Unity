# Aster-9: Frontier source patch

This directory contains the source additions and assets applied to a clean Mindustry v160.8 checkout by `apply-phone-features.py`.

- `src/mindustry/graphics/FpsMode.java` — optional experimental first-person camera, controls, HUD, and five astronaut suit choices.
- `src/mindustry/ui/dialogs/AsterOnlineDialog.java` — online landing page and create-map/host flow.
- `assets/aster9-menu-space.png`, `assets/aster9-logo.png`, `assets/aster9-app-icon.png` — custom title screen, logo, and Android launcher icon.
- `assets/fps-astronaut-0.png` through `fps-astronaut-4.png`, plus `fps-first-person-hands.png` — five suit palettes and hands overlay.
- The host dialog supports a separate server display name and a copyable `aster9://host:port` invite link. Joining still uses Mindustry's native network protocol.

The host's game port (default 6567) must be forwarded on both TCP and UDP for players outside the local network. CGNAT/mobile networks need a separately deployed public VPS or relay; this repository does not operate one and does not yet provide dynamic server registration. See [`../README.md`](../README.md) for hosting notes and build instructions.

The patch retains Mindustry's original content and GPL attribution. The first-person view and touch controls are experimental and have not yet been validated by launching the Android game.
