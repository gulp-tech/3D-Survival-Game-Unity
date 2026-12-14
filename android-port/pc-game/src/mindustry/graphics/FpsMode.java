package mindustry.graphics;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.g3d.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.World;
import mindustry.entities.units.*;
import mindustry.gen.*;
import mindustry.input.*;
import mindustry.ui.Fonts;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

import static mindustry.Vars.*;

/** Aster-9's first-person gameplay renderer and controls. */
public class FpsMode{
    private static final int skinTotal = 5;
    private static final float viewTiles = 30f;
    private static final float lookSensitivity = 0.13f;
    private static final Color backgroundColor = Color.valueOf("08111d");
    private static final Color skyTopColor = Color.valueOf("4b83b2");
    private static final Color skyHorizonColor = Color.valueOf("c0dce6");
    private static final Color cloudColor = Color.valueOf("e6f2f7");
    private static final Color runButtonColor = Color.valueOf("6ad0cf");
    private static final Color mineButtonColor = Color.valueOf("f1c36f");
    private static final Color fireButtonColor = Color.valueOf("ff806c");
    private static final Color fogColor = Color.valueOf("536779");
    private static final Color unknownFloorColor = Color.valueOf("27313f");
    private static final float joystickDeadzone = 0.08f;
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
    private static final Camera3D fpCamera = new Camera3D();
    private static final Vec3 worldUp = new Vec3(0f, 0f, 1f);
    private static final Vec3 cameraRight = new Vec3();
    private static final Vec3 cameraUp = new Vec3();
    private static final Vec3 projected = new Vec3();
    private static final Vec3 cornerA = new Vec3();
    private static final Vec3 cornerB = new Vec3();
    private static final Vec3 cornerC = new Vec3();
    private static final Vec3 cornerD = new Vec3();
    private static final Seq<WorldSprite> drawQueue = new Seq<>();
    private static final Seq<WorldSprite> spritePool = new Seq<>();
    private static int spriteCount;
    private static final Vec2 move = new Vec2();
    private static final Vec2 aim = new Vec2();
    private static final FpsInput fpsInput = new FpsInput();

    private static Unit trackedUnit;
    private static float yaw, pitch = -27f;
    private static float touchMoveX, touchMoveY;
    private static boolean sprinting, buildOnRunPointer, lookDragged;
    private static int movePointer = -1, lookPointer = -1, firePointer = -1, minePointer = -1, runPointer = -1;
    private static float moveStartX, moveStartY;
    private static int lookStartX, lookStartY, lookLastX, lookLastY;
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
        sprinting = buildOnRunPointer = lookDragged = false;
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
            float mapCenterX = world.width() * tilesize / 2f;
            float mapCenterY = world.height() * tilesize / 2f;
            // Camera yaw zero looks north (+Y), while Mindustry's unit angle zero points east (+X).
            yaw = 90f - Angles.angle(unit.x, unit.y, mapCenterX, mapCenterY);
            pitch = -27f;
        }

        boolean typing = Core.scene != null && Core.scene.hasKeyboard();
        if(!mobile && !typing){
            yaw += Core.input.deltaX() * lookSensitivity;
            pitch = Mathf.clamp(pitch - Core.input.deltaY() * lookSensitivity, -62f, 26f);
        }

        float moveX = typing ? 0f : mobile ? (movePointer >= 0 ? touchMoveX : 0f) : Core.input.axis(Binding.moveX);
        float moveY = typing ? 0f : mobile ? (movePointer >= 0 ? touchMoveY : 0f) : Core.input.axis(Binding.moveY);
        sprinting = !typing && (mobile ? runPointer >= 0 && !buildOnRunPointer : Core.input.keyDown(Binding.boost));
        float forwardX = Mathf.sinDeg(yaw), forwardY = Mathf.cosDeg(yaw);
        float rightX = Mathf.cosDeg(yaw), rightY = -Mathf.sinDeg(yaw);

        move.set(forwardX * moveY + rightX * moveX, forwardY * moveY + rightY * moveX);
        if(move.len2() > 1f) move.nor();
        move.scl(unit.speed() * (sprinting ? 1.4f : 1f));
        unit.moveAt(move);
        unit.lookAt(90f - yaw);

        updateCamera(unit);
        updateAim(unit);

        player.boosting = !typing && (sprinting || (!mobile && Core.input.keyDown(Binding.boost)));
        boolean boosted = unit instanceof Mechc && unit.isFlying();
        player.shooting = !typing && !boosted && (desktopShoot || (!mobile && Core.input.keyDown(KeyCode.mouseLeft)) || (mobile && firePointer >= 0));
        boolean mineHeld = !typing && (desktopMine || (!mobile && Core.input.keyDown(KeyCode.mouseRight)) || (mobile && minePointer >= 0));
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

        fpCamera.fov = 66f;
        fpCamera.near = 1f;
        fpCamera.far = tilesize * viewTiles * 3f;
        fpCamera.resize(Core.graphics.getWidth(), Core.graphics.getHeight());
        fpCamera.direction.set(Mathf.sinDeg(yaw) * cosPitch, Mathf.cosDeg(yaw) * cosPitch, Mathf.sinDeg(pitch)).nor();
        cameraRight.set(Mathf.cosDeg(yaw), -Mathf.sinDeg(yaw), 0f).nor();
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
        Draw.shader();
        Draw.blend(Blending.normal);
        Draw.sort(false);
        Draw.reset();
        Core.graphics.clear(backgroundColor);
        Gl.clear(Gl.depthBufferBit);
        Gl.disable(Gl.depthTest);
        Gl.depthMask(true);
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        Gl.disable(Gl.cullFace);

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

        updateCamera(local);
        updateAim(local);
        if(renderer != null){
            renderer.blocks.checkChanges();
            renderer.blocks.processBlocks();
        }

        // Project world sprites on the CPU and submit them through Mindustry's regular 2D batch.
        // This avoids depth-buffer/GLES differences that left the custom 3D batch blank on some phones.
        Gl.disable(Gl.depthTest);
        Gl.disable(Gl.cullFace);
        Gl.depthMask(true);
        Draw.flush();
        Draw.proj(0f, 0f, Core.graphics.getWidth(), Core.graphics.getHeight());
        Draw.reset();
        drawSky();
        drawGround();
        drawStructuresAndUnits();
        Draw.flush();
        drawPlayerNames();
        Draw.flush();
        Draw.proj(Core.camera);
        Draw.reset();
        return true;
    }

    /** Draws hands and touch controls after Mindustry's own HUD so they stay visible and clickable. */
    public static void drawOverlay(){
        if(!active() || state == null || !state.isGame() || state.isPaused() || Core.scene == null || Core.scene.hasDialog()) return;
        if(Core.graphics == null || Core.graphics.getWidth() <= 0 || Core.graphics.getHeight() <= 0) return;
        if(!loadRegions()) return;

        Draw.flush();
        Draw.shader();
        Draw.blend(Blending.normal);
        Draw.proj(0f, 0f, Core.graphics.getWidth(), Core.graphics.getHeight());
        Draw.reset();
        drawHud();
        Draw.flush();
        Draw.proj(Core.scene.getCamera());
        Draw.reset();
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

    private static boolean projectPoint(float x, float y, float z, Vec3 out){
        float dx = x - fpCamera.position.x;
        float dy = y - fpCamera.position.y;
        float dz = z - fpCamera.position.z;
        float depth = dx * fpCamera.direction.x + dy * fpCamera.direction.y + dz * fpCamera.direction.z;
        if(depth < fpCamera.near * 0.8f || depth > fpCamera.far) return false;

        out.set(x, y, z);
        fpCamera.project(out);
        return Float.isFinite(out.x) && Float.isFinite(out.y) && Float.isFinite(out.z) && out.z >= 0f && out.z <= 1f;
    }

    private static void drawFloorTile(TextureRegion region, float x, float y, float z, float size, Color tint){
        if(region == null) return;
        float half = size / 2f;
        if(!projectPoint(x - half, y - half, z, cornerA)
        || !projectPoint(x - half, y + half, z, cornerB)
        || !projectPoint(x + half, y + half, z, cornerC)
        || !projectPoint(x + half, y - half, z, cornerD)) return;

        float color = tint.toFloatBits();
        Draw.quad(region,
            cornerA.x, cornerA.y, color,
            cornerB.x, cornerB.y, color,
            cornerC.x, cornerC.y, color,
            cornerD.x, cornerD.y, color
        );
    }

    /** Fills the otherwise empty camera background with a cool planetary atmosphere and soft clouds. */
    private static void drawSky(){
        float width = Core.graphics.getWidth(), height = Core.graphics.getHeight();
        int bands = 96;
        float bandHeight = height / bands;
        for(int i = 0; i < bands; i++){
            float t = (i + 0.5f) / bands;
            Color band = Tmp.c1.set(skyHorizonColor).lerp(skyTopColor, Mathf.pow(t, 0.9f));
            Draw.color(band);
            Fill.rect(width / 2f, bandHeight * (i + 0.5f), width + 2f, bandHeight + 1f);
        }

        float sunX = width * 0.79f, sunY = height * 0.82f, sunRadius = height * 0.045f;
        Draw.color(0.70f, 0.87f, 0.97f, 0.10f);
        Fill.circle(sunX, sunY, sunRadius * 2.2f);
        Draw.color(0.83f, 0.93f, 0.99f, 0.20f);
        Fill.circle(sunX, sunY, sunRadius * 1.45f);
        Draw.color(0.94f, 0.98f, 1f, 0.94f);
        Fill.circle(sunX, sunY, sunRadius);

        for(int i = 0; i < 7; i++){
            float x = width * ((i * 0.197f + 0.07f) % 1f);
            float y = height * (0.64f + (i % 3) * 0.035f);
            float scale = height * (0.035f + (i % 2) * 0.012f);
            drawSkyCloud(x, y, scale);
        }
        Draw.color();
    }

    private static void drawSkyCloud(float x, float y, float scale){
        Draw.color(cloudColor.r, cloudColor.g, cloudColor.b, 0.12f);
        Fill.circle(x - scale * 1.05f, y - scale * 0.12f, scale * 0.72f);
        Fill.circle(x - scale * 0.35f, y + scale * 0.18f, scale * 0.92f);
        Fill.circle(x + scale * 0.48f, y + scale * 0.10f, scale * 1.05f);
        Fill.circle(x + scale * 1.25f, y - scale * 0.10f, scale * 0.72f);
        Draw.color(cloudColor.r, cloudColor.g, cloudColor.b, 0.08f);
        Fill.circle(x + scale * 0.02f, y - scale * 0.34f, scale * 0.74f);
    }

    private static void drawGround(){
        float radius = Math.max(tilesize * viewTiles, Math.max(fpCamera.position.z * 3f, tilesize * 10f));
        float radius2 = radius * radius;
        int centerX = World.toTile(fpCamera.position.x), centerY = World.toTile(fpCamera.position.y);
        int range = Math.min(64, Math.max(20, (int)Math.ceil(radius / tilesize)));
        int minX = Math.max(0, centerX - range), maxX = Math.min(world.width() - 1, centerX + range);
        int minY = Math.max(0, centerY - range), maxY = Math.min(world.height() - 1, centerY + range);
        TextureRegion white = Core.atlas.white();

        for(int x = minX; x <= maxX; x++){
            for(int y = minY; y <= maxY; y++){
                Tile tile = world.tile(x, y);
                if(tile == null) continue;
                float dx = tile.worldx() - fpCamera.position.x, dy = tile.worldy() - fpCamera.position.y;
                if(dx * dx + dy * dy > radius2 * 1.12f) continue;

                boolean visible = !state.rules.fog || fogControl.isVisibleTile(player.team(), tile.x, tile.y);
                boolean discovered = !state.rules.fog || !state.rules.staticFog || fogControl.isDiscovered(player.team(), tile.x, tile.y);
                Floor floor = tile.floor();
                if(!discovered){
                    // Keep the playable surface readable without exposing unseen floor types or leaving a black void.
                    drawFloorTile(white, tile.worldx(), tile.worldy(), 0f, tilesize, unknownFloorColor);
                    continue;
                }

                TextureRegion region = floor.region;
                if(floor.variantRegions != null && floor.variantRegions.length > 0){
                    region = floor.variantRegions[floor.variant(tile.x, tile.y, floor.variantRegions.length)];
                }
                float distanceFade = Mathf.clamp((Mathf.sqrt(dx * dx + dy * dy) - tilesize * 7f) / (tilesize * 20f)) * 0.72f;
                Color floorTint = Tmp.c1.set(visible ? Color.white : fogColor).lerp(skyHorizonColor, distanceFade);
                if(region != null && Core.atlas.isFound(region)){
                    drawFloorTile(region, tile.worldx(), tile.worldy(), 0f, tilesize, floorTint);
                }else if(white != null){
                    floorTint.set(visible ? floor.mapColor : fogColor).lerp(skyHorizonColor, distanceFade);
                    drawFloorTile(white, tile.worldx(), tile.worldy(), 0f, tilesize, floorTint);
                }
            }
        }

        // Draw ores and floor overlays only when the tile is currently visible.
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
                    float distanceFade = Mathf.clamp((Mathf.sqrt(dx * dx + dy * dy) - tilesize * 7f) / (tilesize * 20f)) * 0.48f;
                    Color overlayTint = Tmp.c1.set(Color.white).lerp(skyHorizonColor, distanceFade);
                    drawFloorTile(region, tile.worldx(), tile.worldy(), 0.045f, tilesize, overlayTint);
                }
            }
        }
    }

    private static WorldSprite obtainSprite(TextureRegion region, float x, float y, float z, float width, float height, float rotation, float color){
        if(region == null || !Core.atlas.isFound(region)) return null;
        float dx = x - fpCamera.position.x;
        float dy = y - fpCamera.position.y;
        float dz = z - fpCamera.position.z;
        float depth = dx * fpCamera.direction.x + dy * fpCamera.direction.y + dz * fpCamera.direction.z;
        if(depth < fpCamera.near || depth > fpCamera.far) return null;

        WorldSprite sprite;
        if(spriteCount < spritePool.size){
            sprite = spritePool.get(spriteCount);
        }else{
            sprite = new WorldSprite();
            spritePool.add(sprite);
        }
        spriteCount++;
        sprite.set(region, x, y, z, width, height, rotation, color, depth);
        drawQueue.add(sprite);
        return sprite;
    }

    private static void drawBillboard(WorldSprite sprite){
        float cos = Mathf.cosDeg(sprite.rotation), sin = Mathf.sinDeg(sprite.rotation);
        float rightX = cameraRight.x * cos + worldUp.x * sin;
        float rightY = cameraRight.y * cos + worldUp.y * sin;
        float rightZ = cameraRight.z * cos + worldUp.z * sin;
        float upX = worldUp.x * cos - cameraRight.x * sin;
        float upY = worldUp.y * cos - cameraRight.y * sin;
        float upZ = worldUp.z * cos - cameraRight.z * sin;
        float halfWidth = sprite.width / 2f, halfHeight = sprite.height / 2f;

        if(!projectPoint(sprite.x - rightX * halfWidth - upX * halfHeight, sprite.y - rightY * halfWidth - upY * halfHeight, sprite.z - rightZ * halfWidth - upZ * halfHeight, cornerA)
        || !projectPoint(sprite.x - rightX * halfWidth + upX * halfHeight, sprite.y - rightY * halfWidth + upY * halfHeight, sprite.z - rightZ * halfWidth + upZ * halfHeight, cornerB)
        || !projectPoint(sprite.x + rightX * halfWidth + upX * halfHeight, sprite.y + rightY * halfWidth + upY * halfHeight, sprite.z + rightZ * halfWidth + upZ * halfHeight, cornerC)
        || !projectPoint(sprite.x + rightX * halfWidth - upX * halfHeight, sprite.y + rightY * halfWidth - upY * halfHeight, sprite.z + rightZ * halfWidth - upZ * halfHeight, cornerD)) return;

        Draw.quad(sprite.region,
            cornerA.x, cornerA.y, sprite.color,
            cornerB.x, cornerB.y, sprite.color,
            cornerC.x, cornerC.y, sprite.color,
            cornerD.x, cornerD.y, sprite.color
        );
    }

    private static void drawStructuresAndUnits(){
        drawQueue.clear();
        spriteCount = 0;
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
                if(state.rules.fog && !fogControl.isVisibleTile(player.team(), tile.x, tile.y)) continue;
                if(tile.build != null && tile.build.inFogTo(player.team())) continue;
                float dx = tile.worldx() - fpCamera.position.x, dy = tile.worldy() - fpCamera.position.y;
                if(dx * dx + dy * dy > radius2) continue;

                Block block = tile.block();
                if(tile.build != null && (tile.build.tileX() != tile.x || tile.build.tileY() != tile.y)) continue;
                TextureRegion region = tile.build == null ? block.region : block.fullIcon;
                if(region == null || !Core.atlas.isFound(region)) region = block.region;

                float width = Math.max(tilesize * block.size * 1.15f, tilesize);
                float height = Math.max(tilesize * block.size * 1.8f, tilesize * 1.5f);
                Color color = tile.build != null ? tile.build.team.color : Color.white;
                obtainSprite(region, tile.worldx(), tile.worldy(), height / 2f, width, height, 0f, color.toFloatBits());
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
            Color color = remotePlayer ? skinColors[skinFor(other)] : unit.team.color;
            obtainSprite(region, unit.x, unit.y, height / 2f + bob, width, height, sway, color.toFloatBits());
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
            obtainSprite(region, other.x, other.y, height / 2f, 24f, height, 0f, skinColors[skinFor(other)].toFloatBits());
        });

        drawQueue.sort((first, second) -> Float.compare(second.depth, first.depth));
        for(WorldSprite sprite : drawQueue){
            drawBillboard(sprite);
        }
        drawBuildPreview();
    }

    private static Block selectedBlock(){
        return control == null || control.input == null ? null : control.input.block;
    }

    private static Tile aimedBuildTile(Block block){
        if(block == null || world == null) return null;
        return world.tile(World.toTile(aim.x - block.offset), World.toTile(aim.y - block.offset));
    }

    private static boolean canPlaceSelectedBlock(Block block, Tile tile){
        return block != null && tile != null && player != null && control != null && control.input != null
            && Build.validPlace(block, player.team(), tile.x, tile.y, control.input.rotation);
    }

    private static void placeSelectedBlock(){
        if(player == null || control == null || control.input == null) return;
        Unit unit = player.unit();
        Block block = selectedBlock();
        Tile tile = aimedBuildTile(block);
        if(unit == null || !unit.isValid() || !canPlaceSelectedBlock(block, tile)) return;
        BuildPlan plan = new BuildPlan(tile.x, tile.y, control.input.rotation, block);
        if(block.saveConfig) plan.config = block.lastConfig;
        block.onNewPlan(plan);
        unit.addBuild(plan);
    }

    private static void drawBuildPreview(){
        Block block = selectedBlock();
        Tile tile = aimedBuildTile(block);
        if(tile == null) return;

        boolean valid = canPlaceSelectedBlock(block, tile);
        Color tint = Tmp.c2.set(valid ? Pal.accent : Pal.remove);
        tint.a = 0.30f;
        drawFloorTile(Core.atlas.white(), tile.worldx(), tile.worldy(), 0.12f, tilesize * block.size, tint);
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

    private static float joystickX(float width){
        return width * 0.17f;
    }

    private static float joystickY(float height){
        return height * 0.20f;
    }

    private static float joystickRadius(float width, float height){
        return Math.min(width, height) * 0.105f;
    }

    private static float actionButtonY(float height){
        return height * 0.19f;
    }

    private static float runButtonY(float height){
        return height * 0.31f;
    }

    private static float actionButtonRadius(float width, float height){
        return Math.min(width, height) * 0.073f;
    }

    private static float runButtonX(float width){
        return width * 0.59f;
    }

    private static float mineButtonX(float width){
        return width * 0.75f;
    }

    private static float fireButtonX(float width){
        return width * 0.91f;
    }

    private static boolean insideCircle(float screenX, float screenY, float centerX, float centerY, float radius){
        float dx = screenX - centerX, dy = screenY - centerY;
        return dx * dx + dy * dy <= radius * radius;
    }

    private static void drawHud(){
        float width = Core.graphics.getWidth(), height = Core.graphics.getHeight();
        float centerX = width / 2f, centerY = height / 2f;
        float uiScale = Mathf.clamp(Math.min(width, height) / 720f, 0.9f, 1.6f);
        Unit local = player == null ? null : player.unit();
        float gait = local == null ? 0f : Mathf.clamp(local.vel.len() / Math.max(0.01f, local.speed()));
        float bob = Mathf.sin(Time.time, 12f, 4f) * gait;

        // Fit the complete wide arm texture inside the safe bottom edge on both portrait and landscape phones.
        if(local != null && local.isValid() && handsRegion != null){
            float handsWidth = Math.min(width * 1.05f, height * 1.80f);
            float handsHeight = handsWidth * handsRegion.height / Math.max(1f, handsRegion.width);
            float handsY = handsHeight / 2f + height * 0.022f + bob * 0.35f;
            TextureRegion currentHands = handsFrame(local, gait);
            // Preserve the source's suit colors; tinting the full overlay made gloves and the gun look muddy.
            Draw.color(Color.white);
            Draw.rect(currentHands == null ? handsRegion : currentHands, centerX + bob * 0.45f, handsY, handsWidth, handsHeight);
            if(player != null && player.shooting){
                drawMuzzleFlash(centerX + handsWidth * 0.035f, handsY + handsHeight * 0.78f, handsWidth);
            }
            Draw.color();
        }

        // Keep the reticle above the hand sprite and the world scene.
        Draw.color(Pal.accent);
        Lines.stroke(1.8f * uiScale);
        float cross = 10f * uiScale;
        Lines.line(centerX - cross, centerY, centerX - 3f * uiScale, centerY);
        Lines.line(centerX + 3f * uiScale, centerY, centerX + cross, centerY);
        Lines.line(centerX, centerY - cross, centerX, centerY - 3f * uiScale);
        Lines.line(centerX, centerY + 3f * uiScale, centerX, centerY + cross);
        Fill.circle(centerX, centerY, 1.4f * uiScale);

        if(mobile){
            float stickX = movePointer >= 0 ? moveStartX : joystickX(width);
            float stickY = movePointer >= 0 ? height - moveStartY : joystickY(height);
            float stickRadius = joystickRadius(width, height);
            Draw.color(0.025f, 0.045f, 0.075f, 0.94f);
            Fill.circle(stickX, stickY, stickRadius);
            Draw.color(0.40f, 0.62f, 0.79f, 0.95f);
            Lines.stroke(3f * uiScale);
            Lines.circle(stickX, stickY, stickRadius);
            Draw.color(0.78f, 0.88f, 0.96f, 0.96f);
            Fill.circle(stickX + touchMoveX * stickRadius * 0.58f, stickY + touchMoveY * stickRadius * 0.58f, stickRadius * 0.30f);

            float radius = actionButtonRadius(width, height);
            float buttonY = actionButtonY(height);
            String runLabel = selectedBlock() == null ? Core.bundle.get("fps.hud.run") : Core.bundle.get("fps.hud.build");
            drawActionButton(runButtonX(width), runButtonY(height), radius, runLabel, runPointer >= 0, runButtonColor);
            drawActionButton(mineButtonX(width), buttonY, radius, Core.bundle.get("fps.hud.mine"), minePointer >= 0, mineButtonColor);
            drawActionButton(fireButtonX(width), buttonY, radius * 1.16f, Core.bundle.get("fps.hud.fire"), firePointer >= 0, fireButtonColor);
        }else{
            Fonts.outline.setColor(Pal.accent);
            Fonts.outline.draw(Core.bundle.get("fps.hud.desktop"), width / 2f, height - 18f * uiScale, Align.center);
            Fonts.outline.setColor(Color.white);
        }

        Draw.color();
        Lines.stroke(1f);
    }

    private static void drawActionButton(float x, float y, float radius, String label, boolean pressed, Color buttonColor){
        if(pressed) Draw.color(buttonColor.r * 0.42f, buttonColor.g * 0.42f, buttonColor.b * 0.42f, 0.98f);
        else Draw.color(0.025f, 0.045f, 0.075f, 0.94f);
        Fill.circle(x, y, radius);
        Draw.color(buttonColor.r, buttonColor.g, buttonColor.b, 0.98f);
        Lines.stroke(Math.max(2f, radius * 0.045f));
        Lines.circle(x, y, radius);
        Fonts.outline.setColor(Color.white);
        Fonts.outline.draw(label, x, y, Align.center);
        Fonts.outline.setColor(Color.white);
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
        drawQueue.clear();
        spritePool.clear();
        spriteCount = 0;
        regionsLoaded = false;
        trackedUnit = null;
    }

    private static final class WorldSprite{
        TextureRegion region;
        float x, y, z, width, height, rotation, color, depth;

        void set(TextureRegion region, float x, float y, float z, float width, float height, float rotation, float color, float depth){
            this.region = region;
            this.x = x;
            this.y = y;
            this.z = z;
            this.width = width;
            this.height = height;
            this.rotation = rotation;
            this.color = color;
            this.depth = depth;
        }
    }

    private static final class FpsInput implements InputProcessor{
        @Override
        public boolean keyDown(KeyCode keycode){
            return false;
        }

        @Override
        public boolean touchDown(int screenX, int screenY, int pointer, KeyCode button){
            if(!active() || state == null || !state.isGame() || state.isPaused()) return false;

            if(!mobile){
                if(isUi(screenX, screenY)) return false;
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
            float bottomY = screenHeight - screenY;
            float buttonRadius = actionButtonRadius(screenWidth, screenHeight) * 1.45f;
            if(firePointer < 0 && insideCircle(screenX, bottomY, fireButtonX(screenWidth), actionButtonY(screenHeight), buttonRadius * 1.08f)){
                firePointer = pointer;
                return true;
            }
            if(minePointer < 0 && insideCircle(screenX, bottomY, mineButtonX(screenWidth), actionButtonY(screenHeight), buttonRadius)){
                minePointer = pointer;
                return true;
            }
            if(runPointer < 0 && insideCircle(screenX, bottomY, runButtonX(screenWidth), runButtonY(screenHeight), buttonRadius)){
                runPointer = pointer;
                buildOnRunPointer = selectedBlock() != null;
                sprinting = !buildOnRunPointer;
                return true;
            }

            float stickRadius = joystickRadius(screenWidth, screenHeight) * 1.55f;
            boolean leftThumbZone = screenX <= screenWidth * 0.43f && screenY >= screenHeight * 0.52f;
            if(movePointer < 0 && (insideCircle(screenX, bottomY, joystickX(screenWidth), joystickY(screenHeight), stickRadius) || leftThumbZone)){
                movePointer = pointer;
                moveStartX = screenX;
                moveStartY = screenY;
                touchMoveX = touchMoveY = 0f;
                return true;
            }

            // Let menus and HUD widgets receive input, but use every unobstructed right-side drag to look around.
            if(isUi(screenX, screenY)) return false;
            if(lookPointer < 0 && screenX > screenWidth * 0.43f){
                lookPointer = pointer;
                lookDragged = false;
                lookStartX = lookLastX = screenX;
                lookStartY = lookLastY = screenY;
                return true;
            }
            return false;
        }

        @Override
        public boolean touchDragged(int screenX, int screenY, int pointer){
            if(!active() || !mobile) return false;
            if(pointer == movePointer){
                float radius = Math.max(1f, joystickRadius(Core.graphics.getWidth(), Core.graphics.getHeight()));
                float x = (screenX - moveStartX) / radius;
                float y = (moveStartY - screenY) / radius;
                float length = Mathf.sqrt(x * x + y * y);
                if(length <= joystickDeadzone){
                    touchMoveX = touchMoveY = 0f;
                }else{
                    float strength = (Math.min(length, 1f) - joystickDeadzone) / (1f - joystickDeadzone);
                    float scale = strength / length;
                    touchMoveX = x * scale;
                    touchMoveY = y * scale;
                }
                return true;
            }
            if(pointer == lookPointer){
                int deltaX = screenX - lookLastX, deltaY = screenY - lookLastY;
                int totalX = screenX - lookStartX, totalY = screenY - lookStartY;
                if(totalX * totalX + totalY * totalY > 64) lookDragged = true;
                yaw += deltaX * lookSensitivity;
                pitch = Mathf.clamp(pitch - deltaY * lookSensitivity, -62f, 26f);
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
                if(!lookDragged && selectedBlock() != null) placeSelectedBlock();
                lookPointer = -1;
                lookDragged = false;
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
                if(buildOnRunPointer) placeSelectedBlock();
                runPointer = -1;
                buildOnRunPointer = false;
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
            if(Core.scene == null) return false;
            Vec2 stage = Core.scene.screenToStageCoordinates(Tmp.v1.set(x, y));
            return Core.scene.hasMouse(stage.x, stage.y);
        }
    }
}
