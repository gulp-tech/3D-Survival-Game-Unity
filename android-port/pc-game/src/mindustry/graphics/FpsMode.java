package mindustry.graphics;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.g3d.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.ui.layout.Scl;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.World;
import mindustry.gen.*;
import mindustry.input.*;
import mindustry.ui.Fonts;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

import static mindustry.Vars.*;

/** Optional first-person presentation and controls. The normal Mindustry renderer remains the default. */
public class FpsMode{
    private static final int skinTotal = 5;
    private static final float viewTiles = 25f;
    private static final float lookSensitivity = 0.18f;
    private static final Color backgroundColor = Color.valueOf("08111d");
    private static final Color fogColor = Color.valueOf("384454");
    private static final Color[] skinColors = {
        Color.valueOf("f3e8d5"), // Classic
        Color.valueOf("96d8f7"), // Arctic
        Color.valueOf("76d8b7"), // Abyss
        Color.valueOf("ffc05a"), // Solar
        Color.valueOf("c98aed")  // Nova
    };

    private static final TextureRegion[] astronautRegions = new TextureRegion[skinTotal];
    private static TextureRegion handsRegion;
    private static boolean regionsLoaded;
    private static PlaneBatch3D floorBatch, actorBatch;
    private static final Camera3D fpCamera = new Camera3D();
    private static final Vec3 planeOrigin = new Vec3();
    private static final Vec3 worldUp = new Vec3(0f, 0f, 1f);
    private static final Vec3 floorRight = new Vec3(1f, 0f, 0f);
    private static final Vec3 floorUp = new Vec3(0f, 1f, 0f);
    private static final Vec3 cameraRight = new Vec3();
    private static final Vec3 cameraUp = new Vec3();
    private static final Vec3 projected = new Vec3();
    private static final Vec2 move = new Vec2();
    private static final Vec2 aim = new Vec2();
    private static final FpsInput fpsInput = new FpsInput();

    private static Unit trackedUnit;
    private static float yaw, pitch = -7f;
    private static float touchMoveX, touchMoveY;
    private static int movePointer = -1, lookPointer = -1, firePointer = -1, minePointer = -1;
    private static int moveStartX, moveStartY, lookLastX, lookLastY;
    private static boolean desktopShoot, desktopMine;
    private static Tile activeMineTile;

    private FpsMode(){}

    public static int skinCount(){
        return skinTotal;
    }

    public static int selectedSkin(){
        return Mathf.clamp(Core.settings.getInt("fps-skin", 0), 0, skinTotal - 1);
    }

    public static Color skinColor(int index){
        return skinColors[Mathf.clamp(index, 0, skinTotal - 1)].cpy();
    }

    public static boolean active(){
        return Core.settings != null && Core.settings.getBool("fps-mode", false);
    }

    public static void selectSkin(int index){
        if(index < 0 || index >= skinTotal || (net != null && net.active())) return;

        Core.settings.put("fps-skin", index);
        if(active() && player != null){
            player.color.set(skinColors[index]);
        }
    }

    /** Called by the settings checkbox. Skin color is sent using Mindustry's existing connect/player color field. */
    public static void onModeChanged(boolean enabled){
        if(!enabled){
            clearControls();
            if(player != null) player.shooting = false;
        }
        if(player == null || net != null && net.active()) return;

        if(enabled){
            player.color.set(skinColors[selectedSkin()]);
        }else{
            player.color.set(Core.settings.getInt("color-0", skinColors[0].rgba()));
        }
    }

    /** Reapplies the selected suit before a new local or multiplayer connection begins. */
    public static void playerCreated(){
        if(net == null || !net.active()) prepareConnection();
    }

    /** Ensures the selected suit is present in Mindustry's standard connection-color field. */
    public static void prepareConnection(){
        if(active() && player != null){
            player.color.set(skinColors[selectedSkin()]);
        }
    }

    /** Installs before the scene so world gestures are captured while UI controls still receive their own input. */
    public static void installInput(){
        Core.input.removeProcessor(fpsInput);
        int sceneIndex = Core.scene == null ? -1 : Core.input.getInputProcessors().indexOf(Core.scene, true);
        if(sceneIndex < 0){
            Core.input.addProcessor(fpsInput);
        }else{
            Core.input.getInputProcessors().insert(sceneIndex, fpsInput);
        }
    }

    public static void removeInput(){
        if(Core.input != null) Core.input.removeProcessor(fpsInput);
        clearControls();
    }

    private static void clearControls(){
        if(player != null && activeMineTile != null){
            Unit unit = player.unit();
            if(unit != null && unit.mineTile == activeMineTile) unit.mineTile = null;
        }
        movePointer = lookPointer = firePointer = minePointer = -1;
        touchMoveX = touchMoveY = 0f;
        desktopShoot = desktopMine = false;
        activeMineTile = null;
    }

    /** Returns true when the FPS controller owns movement for this frame. */
    public static boolean updateMovement(Unit unit){
        if(!active()) return false;
        if(state == null || !state.isGame() || state.isPaused() || player == null || unit == null || !unit.isValid()){
            if(player != null) player.shooting = false;
            clearControls();
            return true;
        }

        if(unit != trackedUnit){
            trackedUnit = unit;
            yaw = unit.rotation;
            pitch = -7f;
        }

        boolean typing = Core.scene != null && Core.scene.hasKeyboard();
        if(!mobile && !typing){
            yaw += Core.input.deltaX() * lookSensitivity;
            pitch = Mathf.clamp(pitch - Core.input.deltaY() * lookSensitivity, -62f, 26f);
        }

        float moveX = typing ? 0f : mobile && movePointer >= 0 ? touchMoveX : Core.input.axis(Binding.moveX);
        float moveY = typing ? 0f : mobile && movePointer >= 0 ? touchMoveY : Core.input.axis(Binding.moveY);
        float forwardX = Mathf.cosDeg(yaw), forwardY = Mathf.sinDeg(yaw);
        float rightX = Mathf.sinDeg(yaw), rightY = -Mathf.cosDeg(yaw);

        move.set(forwardX * moveY + rightX * moveX, forwardY * moveY + rightY * moveX);
        if(move.len2() > 1f) move.nor();
        move.scl(unit.speed());
        unit.moveAt(move);
        unit.lookAt(yaw);

        updateCamera(unit);
        updateAim(unit);

        player.boosting = !typing && Core.input.keyDown(Binding.boost);
        boolean boosted = unit instanceof Mechc && unit.isFlying();
        player.shooting = !typing && !boosted && (desktopShoot || Core.input.keyDown(KeyCode.mouseLeft) || firePointer >= 0);
        boolean mineHeld = !typing && (desktopMine || Core.input.keyDown(KeyCode.mouseRight) || minePointer >= 0);
        updateMining(unit, mineHeld);
        unit.aim(aim.x, aim.y, true);
        unit.controlWeapons(true, player.shooting);
        player.mouseX = aim.x;
        player.mouseY = aim.y;
        return true;
    }

    private static void updateMining(Unit unit, boolean held){
        if(held && unit.canMine()){
            Tile target = world.tileWorld(aim.x, aim.y);
            if(target != null && unit.validMine(target)){
                unit.mineTile = target;
                activeMineTile = target;
                return;
            }
        }

        if(activeMineTile != null && unit.mineTile == activeMineTile){
            unit.mineTile = null;
        }
        activeMineTile = null;
    }

    private static void updateAim(Unit unit){
        Ray ray = fpCamera.getPickRay(fpCamera.width / 2f, fpCamera.height / 2f);
        float distance = unit.range() > 0f ? unit.range() : tilesize * 22f;
        if(Math.abs(ray.direction.z) > 0.0001f){
            float along = -ray.origin.z / ray.direction.z;
            if(along > 0f){
                along = Math.min(along, distance);
                aim.set(ray.origin.x + ray.direction.x * along, ray.origin.y + ray.direction.y * along);
                return;
            }
        }
        aim.set(fpCamera.position.x + fpCamera.direction.x * distance, fpCamera.position.y + fpCamera.direction.y * distance);
    }

    private static void updateCamera(Unit unit){
        if(Core.graphics == null || Core.graphics.getWidth() <= 0 || Core.graphics.getHeight() <= 0) return;

        float speed = Math.max(0.01f, unit.speed());
        float gait = Mathf.clamp(unit.vel.len() / speed);
        float step = Mathf.absin(Time.time + (unit.id() % 7) * 13f, 14f, 0.38f) * gait;
        float sideSway = Mathf.sin(Time.time + (unit.id() % 11) * 9f, 21f, 0.22f) * gait;
        float cosPitch = Mathf.cosDeg(pitch);

        fpCamera.fov = 70f;
        fpCamera.near = 1f;
        fpCamera.far = tilesize * viewTiles * 2.2f;
        fpCamera.resize(Core.graphics.getWidth(), Core.graphics.getHeight());
        fpCamera.direction.set(Mathf.cosDeg(yaw) * cosPitch, Mathf.sinDeg(yaw) * cosPitch, Mathf.sinDeg(pitch)).nor();
        cameraRight.set(Mathf.sinDeg(yaw), -Mathf.cosDeg(yaw), 0f).nor();
        cameraUp.set(cameraRight).crs(fpCamera.direction).nor();
        fpCamera.up.set(cameraUp);
        fpCamera.position.set(
            unit.x + cameraRight.x * sideSway,
            unit.y + cameraRight.y * sideSway,
            15f + unit.elevation * 5f + step
        );
        fpCamera.update();
    }

    /** Draws a perspective view of the existing Mindustry map; no original world state is replaced. */
    public static boolean render(){
        if(!active() || state == null || !state.isGame() || world == null || player == null) return false;

        Unit local = player.unit();
        if(local == null || !local.isValid()) return false;
        if(!loadRegions()) return false;
        createBatches();
        updateCamera(local);
        updateAim(local);

        Draw.flush();
        Core.graphics.clear(backgroundColor);
        Gl.clear(Gl.depthBufferBit);
        Gl.enable(Gl.depthTest);
        Gl.depthMask(true);
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        Gl.disable(Gl.cullFace);
        Draw.reset();

        floorBatch.proj(fpCamera.combined);
        actorBatch.proj(fpCamera.combined);
        Draw.batch(floorBatch, FpsMode::drawGround);
        Draw.batch(actorBatch, FpsMode::drawStructuresAndUnits);
        Draw.flush();

        Gl.disable(Gl.depthTest);
        Gl.depthMask(true);
        Draw.proj(0f, 0f, Core.graphics.getWidth(), Core.graphics.getHeight());
        drawPlayerNames();
        drawHud();
        Draw.flush();
        Draw.proj(Core.camera);
        Draw.reset();
        return true;
    }

    private static boolean loadRegions(){
        if(regionsLoaded) return true;
        for(int i = 0; i < skinTotal; i++){
            String name = "fps-astronaut-" + i;
            if(!Core.atlas.has(name)) return false;
            astronautRegions[i] = Core.atlas.find(name);
        }
        if(!Core.atlas.has("fps-first-person-hands")) return false;
        handsRegion = Core.atlas.find("fps-first-person-hands");
        regionsLoaded = true;
        return true;
    }

    private static void createBatches(){
        if(floorBatch == null){
            floorBatch = new PlaneBatch3D(18000);
            floorBatch.setScaling(1f);
        }
        if(actorBatch == null){
            actorBatch = new PlaneBatch3D(12000);
            actorBatch.setScaling(1f);
        }
    }

    private static void drawGround(){
        float radius = tilesize * viewTiles;
        float radius2 = radius * radius;
        int centerX = World.toTile(fpCamera.position.x), centerY = World.toTile(fpCamera.position.y);
        int range = (int)viewTiles + 2;
        int minX = Math.max(0, centerX - range), maxX = Math.min(world.width() - 1, centerX + range);
        int minY = Math.max(0, centerY - range), maxY = Math.min(world.height() - 1, centerY + range);

        planeOrigin.set(0f, 0f, 0f);
        floorBatch.setPlane(planeOrigin, floorUp, floorRight);
        Draw.color(Color.white);
        for(int x = minX; x <= maxX; x++){
            for(int y = minY; y <= maxY; y++){
                Tile tile = world.tile(x, y);
                if(tile == null) continue;
                float dx = tile.worldx() - fpCamera.position.x, dy = tile.worldy() - fpCamera.position.y;
                if(dx * dx + dy * dy > radius2 * 1.12f) continue;

                boolean visible = !state.rules.fog || fogControl.isVisibleTile(player.team(), tile.x, tile.y);
                boolean discovered = !state.rules.fog || !state.rules.staticFog || fogControl.isDiscovered(player.team(), tile.x, tile.y);
                if(!discovered){
                    Draw.color(Color.black);
                    Fill.rect(tile.worldx(), tile.worldy(), tilesize, tilesize);
                    continue;
                }
                Draw.color(visible ? Color.white : fogColor);
                Floor floor = tile.floor();
                TextureRegion region = floor.region;
                if(floor.variantRegions != null && floor.variantRegions.length > 0){
                    region = floor.variantRegions[floor.variant(tile.x, tile.y, floor.variantRegions.length)];
                }
                if(region != null && Core.atlas.isFound(region)){
                    Draw.rect(region, tile.worldx(), tile.worldy(), tilesize, tilesize);
                }
            }
        }

        // A tiny lift keeps ore/overlay sprites from z-fighting with the floor surface.
        planeOrigin.set(0f, 0f, 0.035f);
        floorBatch.setPlane(planeOrigin, floorUp, floorRight);
        Draw.color(Color.white);
        for(int x = minX; x <= maxX; x++){
            for(int y = minY; y <= maxY; y++){
                Tile tile = world.tile(x, y);
                if(tile == null || tile.overlay() == Blocks.air) continue;
                if(state.rules.fog && !fogControl.isVisibleTile(player.team(), tile.x, tile.y)) continue;
                float dx = tile.worldx() - fpCamera.position.x, dy = tile.worldy() - fpCamera.position.y;
                if(dx * dx + dy * dy > radius2 * 1.12f) continue;
                Floor overlay = tile.overlay();
                TextureRegion region = overlay.region;
                if(overlay.variantRegions != null && overlay.variantRegions.length > 0){
                    region = overlay.variantRegions[overlay.variant(tile.x, tile.y, overlay.variantRegions.length)];
                }
                if(region != null && Core.atlas.isFound(region)){
                    Draw.rect(region, tile.worldx(), tile.worldy(), tilesize, tilesize);
                }
            }
        }
        Draw.color();
    }

    private static void drawStructuresAndUnits(){
        float radius = tilesize * viewTiles;
        float radius2 = radius * radius;
        int centerX = World.toTile(fpCamera.position.x), centerY = World.toTile(fpCamera.position.y);
        int range = (int)viewTiles + 2;
        int minX = Math.max(0, centerX - range), maxX = Math.min(world.width() - 1, centerX + range);
        int minY = Math.max(0, centerY - range), maxY = Math.min(world.height() - 1, centerY + range);

        for(int x = minX; x <= maxX; x++){
            for(int y = minY; y <= maxY; y++){
                Tile tile = world.tile(x, y);
                if(tile == null || tile.block() == Blocks.air) continue;
                if(tile.build != null && tile.build.inFogTo(player.team())) continue;
                float dx = tile.worldx() - fpCamera.position.x, dy = tile.worldy() - fpCamera.position.y;
                if(dx * dx + dy * dy > radius2) continue;

                Block block = tile.block();
                if(tile.build != null && (tile.build.tileX() != tile.x || tile.build.tileY() != tile.y)) continue;
                TextureRegion region = tile.build == null ? block.region : block.fullIcon;
                if(region == null || !Core.atlas.isFound(region)) region = block.region;
                if(region == null || !Core.atlas.isFound(region)) continue;

                float width = Math.max(tilesize * block.size * 1.15f, tilesize);
                float height = Math.max(tilesize * block.size * 1.8f, tilesize * 1.5f);
                planeOrigin.set(tile.worldx(), tile.worldy(), 0f);
                actorBatch.setPlane(planeOrigin, worldUp, cameraRight);
                if(tile.build != null) Draw.color(tile.build.team.color);
                else Draw.color(Color.white);
                Draw.rect(region, 0f, height / 2f, width, height);
                Draw.color();
            }
        }

        Groups.unit.each(unit -> {
            if(unit == null || !unit.isValid() || unit == player.unit() || unit.inFogTo(player.team())) return;
            float dx = unit.x - fpCamera.position.x, dy = unit.y - fpCamera.position.y;
            if(dx * dx + dy * dy > radius2) return;

            boolean remotePlayer = unit.isPlayer();
            TextureRegion region;
            if(remotePlayer){
                Player other = unit.getPlayer();
                region = astronautRegions[skinFor(other)];
            }else{
                region = unit.type.fullIcon;
            }
            if(region == null || !Core.atlas.isFound(region)) return;

            float speed = Math.max(0.01f, unit.speed());
            float gait = Mathf.clamp(unit.vel.len() / speed);
            float phase = Time.time + (unit.id() % 17) * 11f;
            float bob = Mathf.absin(phase, 11f, 1.1f) * gait + unit.elevation * 2f;
            float sway = Mathf.sin(phase, 17f, 2.6f) * gait;
            float height = remotePlayer ? 28f : Math.max(tilesize * 1.8f, unit.hitSize * 1.8f);
            float width = remotePlayer ? 14f : Math.max(tilesize * 1.2f, height * region.width / Math.max(1f, region.height));

            planeOrigin.set(unit.x, unit.y, 0f);
            actorBatch.setPlane(planeOrigin, worldUp, cameraRight);
            Draw.color(remotePlayer ? Color.white : unit.team.color);
            Draw.rect(region, 0f, height / 2f + bob, width, height, sway);
            Draw.color();
        });
    }

    private static int skinFor(Player other){
        if(other == null) return 0;
        int color = other.color.rgba();
        for(int i = 0; i < skinTotal; i++){
            if(color == skinColors[i].rgba()) return i;
        }
        return 0;
    }

    private static void drawPlayerNames(){
        Groups.player.each(other -> {
            if(other == null || other == player) return;
            Unit unit = other.unit();
            if(unit == null || !unit.isValid() || unit.inFogTo(player.team())) return;

            projected.set(unit.x, unit.y, 33f + unit.elevation * 2f);
            fpCamera.project(projected);
            if(projected.z < 0f || projected.z > 1f || projected.x < 0f || projected.x > Core.graphics.getWidth() || projected.y < 0f || projected.y > Core.graphics.getHeight()) return;

            Fonts.outline.setColor(other.color);
            Fonts.outline.draw(other.name, projected.x, projected.y, Align.center);
            Fonts.outline.setColor(Color.white);
        });
    }

    private static void drawHud(){
        float width = Core.graphics.getWidth(), height = Core.graphics.getHeight();
        float centerX = width / 2f, centerY = height / 2f;
        float scale = Math.max(1f, Scl.scl(1f));
        float gait = player == null || player.unit() == null ? 0f : Mathf.clamp(player.unit().vel.len() / Math.max(0.01f, player.unit().speed()));
        float bob = Mathf.sin(Time.time, 12f, 5f) * gait;

        Draw.color(Pal.accent);
        Lines.stroke(1.7f * scale);
        Lines.line(centerX - 11f * scale, centerY, centerX - 4f * scale, centerY);
        Lines.line(centerX + 4f * scale, centerY, centerX + 11f * scale, centerY);
        Lines.line(centerX, centerY - 11f * scale, centerX, centerY - 4f * scale);
        Lines.line(centerX, centerY + 4f * scale, centerX, centerY + 11f * scale);
        Fill.circle(centerX, centerY, 1.3f * scale);

        if(mobile){
            float joystickX = movePointer >= 0 ? moveStartX : width * 0.18f;
            float joystickY = movePointer >= 0 ? height - moveStartY : height * 0.22f;
            float radius = Math.min(width, height) * 0.075f;
            Draw.color(0.10f, 0.20f, 0.31f, 0.35f);
            Fill.circle(joystickX, joystickY, radius);
            Lines.stroke(2f * scale);
            Draw.color(Pal.accent.r, Pal.accent.g, Pal.accent.b, 0.8f);
            Lines.circle(joystickX, joystickY, radius);
            Fill.circle(joystickX + touchMoveX * radius * 0.55f, joystickY + touchMoveY * radius * 0.55f, radius * 0.32f);

            float buttonRadius = Math.min(width, height) * 0.055f;
            Draw.color(0.09f, 0.19f, 0.29f, 0.48f);
            Fill.circle(width * 0.70f, height * 0.19f, buttonRadius);
            Fill.circle(width * 0.86f, height * 0.19f, buttonRadius * 1.1f);
            Draw.color(Pal.accent);
            Lines.circle(width * 0.70f, height * 0.19f, buttonRadius);
            Lines.circle(width * 0.86f, height * 0.19f, buttonRadius * 1.1f);
            Fonts.outline.setColor(Color.white);
            Fonts.outline.draw(Core.bundle.get("fps.hud.mine"), width * 0.70f, height * 0.19f, Align.center);
            Fonts.outline.draw(Core.bundle.get("fps.hud.fire"), width * 0.86f, height * 0.19f, Align.center);
            Fonts.outline.setColor(Color.white);
        }else{
            Fonts.outline.setColor(Pal.accent);
            Fonts.outline.draw(Core.bundle.get("fps.hud.desktop"), width / 2f, height - 18f * scale, Align.center);
            Fonts.outline.setColor(Color.white);
        }

        float handsWidth = Math.min(width * 0.86f, height * 1.18f);
        float handsHeight = handsWidth * handsRegion.height / Math.max(1f, handsRegion.width);
        int skin = selectedSkin();
        Draw.color(skinColors[skin]);
        Draw.rect(handsRegion, centerX + bob * 0.8f, height * 0.11f + bob, handsWidth, handsHeight);
        Draw.color();
        Lines.stroke(1f);
    }

    public static void dispose(){
        if(floorBatch != null){
            floorBatch.dispose();
            floorBatch = null;
        }
        if(actorBatch != null){
            actorBatch.dispose();
            actorBatch = null;
        }
        regionsLoaded = false;
        trackedUnit = null;
    }

    private static final class FpsInput implements InputProcessor{
        @Override
        public boolean keyDown(KeyCode keycode){
            if(keycode != KeyCode.f3 || state == null || !state.isGame() || (Core.scene != null && Core.scene.hasKeyboard())) return false;

            boolean enabled = !active();
            Core.settings.put("fps-mode", enabled);
            onModeChanged(enabled);
            return true;
        }

        @Override
        public boolean touchDown(int screenX, int screenY, int pointer, KeyCode button){
            if(!active() || state == null || !state.isGame() || state.isPaused() || isUi(screenX, screenY)) return false;

            if(!mobile){
                if(button == KeyCode.mouseLeft){
                    desktopShoot = true;
                    return true;
                }
                if(button == KeyCode.mouseRight){
                    desktopMine = true;
                    return true;
                }
                return false;
            }

            float screenWidth = Core.graphics.getWidth(), screenHeight = Core.graphics.getHeight();
            if(movePointer < 0 && screenX < screenWidth * 0.45f){
                movePointer = pointer;
                moveStartX = screenX;
                moveStartY = screenY;
                touchMoveX = touchMoveY = 0f;
                return true;
            }
            if(firePointer < 0 && screenX > screenWidth * 0.81f && screenY > screenHeight * 0.67f){
                firePointer = pointer;
                return true;
            }
            if(minePointer < 0 && screenX > screenWidth * 0.62f && screenX < screenWidth * 0.79f && screenY > screenHeight * 0.67f){
                minePointer = pointer;
                return true;
            }
            if(lookPointer < 0){
                lookPointer = pointer;
                lookLastX = screenX;
                lookLastY = screenY;
                return true;
            }
            return false;
        }

        @Override
        public boolean touchDragged(int screenX, int screenY, int pointer){
            if(!active() || !mobile) return false;
            if(pointer == movePointer){
                float radius = Math.max(1f, Math.min(Core.graphics.getWidth(), Core.graphics.getHeight()) * 0.11f);
                touchMoveX = Mathf.clamp((screenX - moveStartX) / radius, -1f, 1f);
                touchMoveY = Mathf.clamp((moveStartY - screenY) / radius, -1f, 1f);
                return true;
            }
            if(pointer == lookPointer){
                yaw += (screenX - lookLastX) * lookSensitivity;
                pitch = Mathf.clamp(pitch + (screenY - lookLastY) * lookSensitivity, -62f, 26f);
                lookLastX = screenX;
                lookLastY = screenY;
                return true;
            }
            return pointer == firePointer || pointer == minePointer;
        }

        @Override
        public boolean touchUp(int screenX, int screenY, int pointer, KeyCode button){
            if(pointer == movePointer){
                movePointer = -1;
                touchMoveX = touchMoveY = 0f;
                return active();
            }
            if(pointer == lookPointer){
                lookPointer = -1;
                return active();
            }
            if(pointer == firePointer){
                firePointer = -1;
                return active();
            }
            if(pointer == minePointer){
                minePointer = -1;
                return active();
            }
            if(button == KeyCode.mouseLeft && desktopShoot){
                desktopShoot = false;
                return true;
            }
            if(button == KeyCode.mouseRight && desktopMine){
                desktopMine = false;
                return true;
            }
            return false;
        }

        @Override
        public boolean mouseMoved(int screenX, int screenY){
            return false;
        }

        private boolean isUi(int x, int y){
            return Core.scene != null && Core.scene.hasMouse(x, y);
        }
    }
}
