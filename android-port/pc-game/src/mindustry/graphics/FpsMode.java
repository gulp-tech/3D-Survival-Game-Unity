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

/** Aster-9's first-person gameplay renderer and controls. */
public class FpsMode{
    private static final int skinTotal = 5;
    private static final float viewTiles = 25f;
    private static final float lookSensitivity = 0.18f;
    private static final Color backgroundColor = Color.valueOf("08111d");
    private static final Color fogColor = Color.valueOf("384454");
    private static final String[] playerActions = {"walk", "run", "jump", "shoot", "hit"};
    private static final int[] playerActionFrameCounts = {9, 9, 10, 4, 10};
    private static final String[] handsActions = {"walk", "run", "jump", "shoot", "reload"};
    private static final int[] handsActionFrameCounts = {10, 10, 10, 10, 9};
    private static final int muzzleFlashFrameCount = 9;
    private static final int playerWalk = 0, playerRun = 1, playerJump = 2, playerShoot = 3, playerHit = 4;
    private static final int handsWalk = 0, handsRun = 1, handsJump = 2, handsShoot = 3, handsReload = 4;
    private static final Color[] skinColors = {
        Color.valueOf("f3e8d5"), // Classic
        Color.valueOf("96d8f7"), // Arctic
        Color.valueOf("76d8b7"), // Abyss
        Color.valueOf("ffc05a"), // Solar
        Color.valueOf("c98aed")  // Nova
    };

    private static final TextureRegion[] astronautRegions = new TextureRegion[skinTotal];
    private static final TextureRegion[][] playerFrames = new TextureRegion[playerActions.length][];
    private static final TextureRegion[][] handsFrames = new TextureRegion[handsActions.length][];
    private static final TextureRegion[] muzzleFlashFrames = new TextureRegion[muzzleFlashFrameCount];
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
    private static boolean sprinting;
    private static int movePointer = -1, lookPointer = -1, firePointer = -1, minePointer = -1, runPointer = -1;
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

    /** Gameplay never falls back to Mindustry's top-down camera. */
    public static boolean active(){
        return true;
    }

    public static void selectSkin(int index){
        if(index < 0 || index >= skinTotal || (net != null && net.active())) return;

        Core.settings.put("fps-skin", index);
        if(active() && player != null){
            player.color.set(skinColors[index]);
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
        movePointer = lookPointer = firePointer = minePointer = runPointer = -1;
        touchMoveX = touchMoveY = 0f;
        sprinting = false;
        desktopShoot = desktopMine = false;
        activeMineTile = null;
    }

    /** Returns true when the FPS controller owns movement for this frame. */
    public static boolean updateMovement(Unit unit){
        if(!active() || state == null || !state.isGame()) return false;
        if(state.isPaused() || player == null || unit == null || !unit.isValid()){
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
        sprinting = !typing && (mobile ? runPointer >= 0 : Core.input.keyDown(Binding.boost));
        float forwardX = Mathf.cosDeg(yaw), forwardY = Mathf.sinDeg(yaw);
        float rightX = Mathf.sinDeg(yaw), rightY = -Mathf.cosDeg(yaw);

        move.set(forwardX * moveY + rightX * moveX, forwardY * moveY + rightY * moveX);
        if(move.len2() > 1f) move.nor();
        move.scl(unit.speed() * (sprinting ? 1.4f : 1f));
        unit.moveAt(move);
        unit.lookAt(yaw);

        updateCamera(unit);
        updateAim(unit);

        player.boosting = !typing && (sprinting || Core.input.keyDown(Binding.boost));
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

    /** Draws a perspective view of the existing Mindustry map; gameplay never falls back to top-down. */
    public static boolean render(){
        if(!active() || state == null || !state.isGame()) return false;
        if(Core.graphics == null || Core.graphics.getWidth() <= 0 || Core.graphics.getHeight() <= 0) return true;

        Draw.flush();
        Core.graphics.clear(backgroundColor);
        Gl.clear(Gl.depthBufferBit);
        Gl.disable(Gl.depthTest);
        Gl.depthMask(true);
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        Gl.disable(Gl.cullFace);
        Draw.reset();

        if(world == null || player == null || !loadRegions()){
            drawFallback(Core.bundle.get("fps.hud.loading"));
            return true;
        }

        Unit local = player.unit();
        if(local == null || !local.isValid()){
            trackedUnit = null;
            clearControls();
            drawFallback(Core.bundle.get("fps.hud.respawn"));
            return true;
        }

        createBatches();
        updateCamera(local);
        updateAim(local);
        Gl.enable(Gl.depthTest);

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

    private static void drawFallback(String message){
        float width = Core.graphics.getWidth(), height = Core.graphics.getHeight();
        Gl.disable(Gl.depthTest);
        Gl.depthMask(true);
        Draw.proj(0f, 0f, width, height);
        Draw.color(Pal.accent);
        Lines.stroke(2f);
        Lines.circle(width / 2f, height / 2f, Math.max(7f, Math.min(width, height) * 0.018f));
        Draw.color(Color.white);
        Fonts.outline.setColor(Color.white);
        Fonts.outline.draw(message, width / 2f, height * 0.42f, Align.center);
        Fonts.outline.setColor(Color.white);
        Draw.flush();
        Draw.proj(Core.camera);
        Draw.reset();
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

        for(int action = 0; action < playerActions.length; action++){
            playerFrames[action] = loadAnimation("fps-online-player-" + playerActions[action] + "-", playerActionFrameCounts[action]);
        }
        for(int action = 0; action < handsActions.length; action++){
            handsFrames[action] = loadAnimation("fps-hands-" + handsActions[action] + "-", handsActionFrameCounts[action]);
        }
        for(int frame = 0; frame < muzzleFlashFrameCount; frame++){
            String name = "fps-muzzle-flash-" + frameName(frame + 1);
            if(Core.atlas.has(name)) muzzleFlashFrames[frame] = Core.atlas.find(name);
        }
        regionsLoaded = true;
        return true;
    }

    private static TextureRegion[] loadAnimation(String prefix, int count){
        TextureRegion[] frames = new TextureRegion[count];
        for(int i = 0; i < count; i++){
            String name = prefix + frameName(i + 1);
            if(!Core.atlas.has(name)) return null;
            frames[i] = Core.atlas.find(name);
        }
        return frames;
    }

    private static String frameName(int frame){
        return frame < 10 ? "0" + frame : String.valueOf(frame);
    }

    private static TextureRegion animationFrame(TextureRegion[] frames, float time, float framesPerSecond, boolean pingPong){
        if(frames == null || frames.length == 0) return null;
        int count = frames.length;
        int frame = Math.max(0, (int)(time * framesPerSecond));
        if(pingPong && count > 2){
            int cycle = count * 2 - 2;
            int index = Math.floorMod(frame, cycle);
            if(index >= count) index = cycle - index;
            return frames[index];
        }
        return frames[frame % count];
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
            Player other = remotePlayer ? unit.getPlayer() : null;
            float speed = Math.max(0.01f, unit.speed());
            float gait = Mathf.clamp(unit.vel.len() / speed);
            TextureRegion region = remotePlayer ? playerFrame(unit, other, gait) : unit.type.fullIcon;
            if(region == null || !Core.atlas.isFound(region)) return;

            float phase = Time.time + (unit.id() % 17) * 0.11f;
            float bob = Mathf.absin(phase, 11f, 1.1f) * gait + unit.elevation * 2f;
            float sway = Mathf.sin(phase, 17f, 2.6f) * gait;
            float height = remotePlayer ? 36f : Math.max(tilesize * 1.8f, unit.hitSize * 1.8f);
            float width = remotePlayer ? 24f : Math.max(tilesize * 1.2f, height * region.width / Math.max(1f, region.height));

            planeOrigin.set(unit.x, unit.y, 0f);
            actorBatch.setPlane(planeOrigin, worldUp, cameraRight);
            if(remotePlayer) Draw.color(skinColors[skinFor(other)]);
            else Draw.color(unit.team.color);
            Draw.rect(region, 0f, height / 2f + bob, width, height, sway);
            Draw.color();
        });

        Groups.player.each(other -> {
            if(other == null || other == player || !other.dead()) return;
            float dx = other.x - fpCamera.position.x, dy = other.y - fpCamera.position.y;
            if(dx * dx + dy * dy > radius2) return;
            Tile tile = world.tileWorld(other.x, other.y);
            if(tile == null || state.rules.fog && !fogControl.isVisibleTile(player.team(), tile.x, tile.y)) return;

            TextureRegion[] hitFrames = playerFrames[playerHit];
            TextureRegion region = hitFrames == null || hitFrames.length == 0 ? astronautRegions[skinFor(other)] : hitFrames[hitFrames.length - 1];
            float height = 36f;
            planeOrigin.set(other.x, other.y, 0f);
            actorBatch.setPlane(planeOrigin, worldUp, cameraRight);
            Draw.color(skinColors[skinFor(other)]);
            Draw.rect(region, 0f, height / 2f, 24f, height);
            Draw.color();
        });
    }

    private static TextureRegion playerFrame(Unit unit, Player other, float gait){
        int skin = skinFor(other);
        if(unit.hitTime() > 0.04f){
            TextureRegion[] hitFrames = playerFrames[playerHit];
            if(hitFrames != null && hitFrames.length > 0){
                float progress = Mathf.clamp(1f - unit.hitTime());
                return hitFrames[Math.min(hitFrames.length - 1, (int)(progress * hitFrames.length))];
            }
        }

        int action = -1;
        if(unit.isFlying() || other != null && other.boosting) action = playerJump;
        else if(other != null && other.shooting) action = playerShoot;
        else if(gait > 0.62f) action = playerRun;
        else if(gait > 0.08f) action = playerWalk;

        if(action < 0) return astronautRegions[skin];
        TextureRegion frame = animationFrame(playerFrames[action], Time.time + (unit.id() % 17) * 0.11f, action == playerShoot ? 18f : 11f, true);
        return frame == null ? astronautRegions[skin] : frame;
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
            boolean dead = other.dead();
            if(!dead && (unit == null || !unit.isValid() || unit.inFogTo(player.team()))) return;

            float x = dead ? other.x : unit.x;
            float y = dead ? other.y : unit.y;
            float z = dead ? 22f : 43f + unit.elevation * 2f;
            if(dead && state.rules.fog){
                Tile tile = world.tileWorld(x, y);
                if(tile == null || !fogControl.isVisibleTile(player.team(), tile.x, tile.y)) return;
            }

            projected.set(x, y, z);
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
            Fill.circle(width * 0.53f, height * 0.19f, buttonRadius * 0.92f);
            Fill.circle(width * 0.70f, height * 0.19f, buttonRadius);
            Fill.circle(width * 0.86f, height * 0.19f, buttonRadius * 1.1f);
            Draw.color(Pal.accent);
            Lines.circle(width * 0.53f, height * 0.19f, buttonRadius * 0.92f);
            Lines.circle(width * 0.70f, height * 0.19f, buttonRadius);
            Lines.circle(width * 0.86f, height * 0.19f, buttonRadius * 1.1f);
            Fonts.outline.setColor(Color.white);
            Fonts.outline.draw(Core.bundle.get("fps.hud.run"), width * 0.53f, height * 0.19f, Align.center);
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
        Unit local = player == null ? null : player.unit();
        TextureRegion currentHands = handsFrame(local, gait);
        int skin = selectedSkin();
        Draw.color(skinColors[skin]);
        Draw.rect(currentHands == null ? handsRegion : currentHands, centerX + bob * 0.8f, height * 0.11f + bob, handsWidth, handsHeight);
        if(player != null && player.shooting) drawMuzzleFlash(centerX, height * 0.11f + handsHeight * 0.92f + bob, handsWidth);
        Draw.color();
        Lines.stroke(1f);
    }

    private static TextureRegion handsFrame(Unit unit, float gait){
        if(unit == null) return handsRegion;
        if(player != null && player.shooting){
            TextureRegion frame = animationFrame(handsFrames[handsShoot], Time.time, 24f, true);
            if(frame != null) return frame;
        }

        float reload = weaponReloadProgress(unit);
        TextureRegion[] reloadFrames = handsFrames[handsReload];
        if(reload > 0.55f && reloadFrames != null && reloadFrames.length > 0){
            float progress = Mathf.clamp((1f - reload) / 0.45f);
            int index = Math.min(reloadFrames.length - 1, (int)(progress * reloadFrames.length));
            return reloadFrames[index];
        }

        int action = -1;
        if(unit.isFlying()) action = handsJump;
        else if(sprinting || player != null && player.boosting || gait > 0.72f) action = handsRun;
        else if(gait > 0.08f) action = handsWalk;
        if(action < 0) return handsRegion;

        TextureRegion frame = animationFrame(handsFrames[action], Time.time, action == handsRun ? 16f : 12f, true);
        return frame == null ? handsRegion : frame;
    }

    private static float weaponReloadProgress(Unit unit){
        float progress = 0f;
        for(var mount : unit.mounts()){
            float duration = mount.weapon.reload;
            if(duration > 0f && mount.reload > 0f){
                progress = Math.max(progress, Mathf.clamp(mount.reload / duration));
            }
        }
        return progress;
    }

    private static void drawMuzzleFlash(float centerX, float muzzleY, float handsWidth){
        if(muzzleFlashFrames.length == 0) return;
        int phase = Math.floorMod((int)(Time.time * 24f), muzzleFlashFrameCount + 3);
        if(phase >= muzzleFlashFrameCount || muzzleFlashFrames[phase] == null) return;
        float size = handsWidth * 0.22f;
        Draw.color(Color.white);
        Draw.rect(muzzleFlashFrames[phase], centerX + handsWidth * 0.035f, muzzleY, size, size);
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
            return false;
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
            if(runPointer < 0 && screenX > screenWidth * 0.45f && screenX < screenWidth * 0.61f && screenY > screenHeight * 0.67f){
                runPointer = pointer;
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
            return pointer == firePointer || pointer == minePointer || pointer == runPointer;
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
            if(pointer == runPointer){
                runPointer = -1;
                sprinting = false;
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
