# Aster-9: Frontier source patch

This directory contains the source additions and assets applied to a clean Mindustry v160.8 checkout by `apply-phone-features.py`.

- `src/mindustry/graphics/FpsMode.java` — first-person camera, mobile movement/look, run/shoot/mine controls, crosshair-based building preview/placement, atmospheric sky, multiplayer player poses, and five astronaut suit choices.
- `alpha_bleed.py` — removes colored fringes by extending nearby opaque edge colors into transparent PNG pixels without changing alpha; `test_alpha_bleed.py` covers the PNG processing.
- `src/mindustry/ui/dialogs/AsterOnlineDialog.java` — online landing page and create-map/host flow.
- `assets/aster9-menu-space.png`, `assets/aster9-logo.png`, `assets/aster9-app-icon.png` — custom title screen, logo, and Android launcher icon.
- `assets/fps-astronaut-0.png` through `fps-astronaut-4.png`, plus `fps-first-person-hands.png` — five suit palettes and the base hands overlay.
- `assets/prepared/` — 100 selected, normalized, transparent animation/effect frames for network players, FPS hands, and muzzle flashes. `prepare-art.py` rebuilds them from the optional source renders when those are available.
- The host dialog supports a separate server display name and a copyable `aster9://host:port` invite link. Joining still uses Mindustry's native network protocol.

The host's game port (default 6567) must be forwarded on both TCP and UDP for players outside the local network. CGNAT/mobile networks need a separately deployed public VPS or relay; this repository does not operate one and does not yet provide dynamic server registration. See [`../README.md`](../README.md) for hosting notes and build instructions.

The patch retains Mindustry's original content and GPL attribution. Gameplay always renders through the first-person camera; if the player respawns or a required texture is temporarily unavailable, the renderer shows a status overlay instead of switching to a top-down view. The lower-left stick is a dynamic touch zone, so it can start wherever the left thumb lands; dragging on the right turns the camera. Select a block in Mindustry's build panel: the FPS view shows a green/red placement marker, and tapping the build/run control or the world queues it at the crosshair. The fire and mine controls remain independent for multitouch. A procedural cool sky and distance haze replace the empty black background, while transparent-edge RGB bleed prevents colored seams in the gloves and astronaut sprites. Menus stay in 2D. Character and weapon art remain sprite overlays rather than a 3D rig; a real device play test is still required to confirm touch behavior.
