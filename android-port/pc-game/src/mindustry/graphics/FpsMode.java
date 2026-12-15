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
    private static final Color metalBaseColor = Color.valueOf("536879");
    private static final Color metalDarkColor = Color.valueOf("263744");
    private static final Color suitBaseColor = Color.valueOf("c8d5df");
    private static final Color suitShadowColor = Color.valueOf("536779");
    private static final Color visorColor = Color.valueOf("173245");
    private static final Color visorGlowColor = Color.valueOf("75d9e5");
    private static final Color gloveColor = Color.valueOf("b9c8d2");
    private static final Color weaponGlowColor = Color.valueOf("69e3e8");
    private static final Color muzzleGlowColor = Color.valueOf("ffbd68");
    private static final float joystickDeadzone = 0.035f;
    private static final float joystickResponse = 0.82f;
    private static final float joystickSmoothing = 0.58f;
    private static final Color[] skinColors = {
        Color.valueOf("f3e8d5"), // Classic
        Color.valueOf("96d8f7"), // Arctic
        Color.valueOf("76d8b7"), // Abyss
        Color.valueOf("ffc05a"), // Solar
        Color.valueOf("c98aed")  // Nova
    };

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
    private static final int modelBlock = 0, modelAstronaut = 1, modelRobot = 2;
    private static int spriteCount;
    private static final Vec2 move = new Vec2();
    private static final Vec2 aim = new Vec2();
    private static final FpsInput fpsInput = new FpsInput();

    private static Unit trackedUnit;
    private static float yaw, pitch = -27f;
    private static float touchMoveX, touchMoveY, touchMoveTargetX, touchMoveTargetY;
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
        touchMoveX = touchMoveY = touchMoveTargetX = touchMoveTargetY = 0f;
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
            // Core.input uses a bottom-left origin on desktop: positive deltaY is a mouse move upward.
            applyLookDelta(Core.input.deltaX(), Core.input.deltaY(), false);
        }
        if(mobile && movePointer >= 0){
            float blend = 1f - Mathf.pow(1f - joystickSmoothing, Math.max(Time.delta, 0f));
            touchMoveX += (touchMoveTargetX - touchMoveX) * blend;
            touchMoveY += (touchMoveTargetY - touchMoveY) * blend;
        }

        float moveX = typing ? 0f : mobile && movePointer >= 0 ? touchMoveX : Core.input.axis(Binding.moveX);
        float moveY = typing ? 0f : mobile && movePointer >= 0 ? touchMoveY : Core.input.axis(Binding.moveY);
        sprinting = !typing && (mobile && runPointer >= 0 ? !buildOnRunPointer : Core.input.keyDown(Binding.boost));
        float forwardX = Mathf.sinDeg(yaw), forwardY = Mathf.cosDeg(yaw);
        float rightX = Mathf.cosDeg(yaw), rightY = -Mathf.sinDeg(yaw);

        move.set(forwardX * moveY + rightX * moveX, forwardY * moveY + rightY * moveX);
        if(move.len2() > 1f) move.nor();
        move.scl(unit.speed() * (sprinting ? 1.4f : 1f));
        // Respect Mindustry's normal movement mode so non-omnidirectional units can turn and walk too.
        unit.movePref(move);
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

    /** Keeps upward drags and upward desktop mouse motion looking upward across their different Y origins. */
    private static void applyLookDelta(float deltaX, float deltaY, boolean topLeftOrigin){
        yaw += deltaX * lookSensitivity;
        float pitchDelta = topLeftOrigin ? -deltaY : deltaY;
        pitch = Mathf.clamp(pitch + pitchDelta * lookSensitivity, -62f, 26f);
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

        if(world == null || player == null){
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
        Draw.flush();
        Draw.shader();
        Draw.blend(Blending.normal);
        Draw.proj(0f, 0f, Core.graphics.getWidth(), Core.graphics.getHeight());
        Draw.reset();
        drawFirstPersonBody();
        drawFirstPersonHandsAndWeapon();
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

    private static void setShadedColor(Color color, float shade){
        Draw.color(Mathf.clamp(color.r * shade), Mathf.clamp(color.g * shade), Mathf.clamp(color.b * shade), color.a);
    }

    private static boolean visibleFace(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz){
        float abx = bx - ax, aby = by - ay, abz = bz - az;
        float acx = cx - ax, acy = cy - ay, acz = cz - az;
        float nx = aby * acz - abz * acy;
        float ny = abz * acx - abx * acz;
        float nz = abx * acy - aby * acx;
        float mx = (ax + bx + cx) / 3f, my = (ay + by + cy) / 3f, mz = (az + bz + cz) / 3f;
        return nx * (fpCamera.position.x - mx) + ny * (fpCamera.position.y - my) + nz * (fpCamera.position.z - mz) > 0.0001f;
    }

    /** Draws a single visible, flat-shaded polygon from world-space 3D points. */
    private static void drawWorldQuad(float ax, float ay, float az, float bx, float by, float bz,
                                      float cx, float cy, float cz, float dx, float dy, float dz,
                                      Color color, float shade){
        if(!visibleFace(ax, ay, az, bx, by, bz, cx, cy, cz)) return;
        if(!projectPoint(ax, ay, az, cornerA) || !projectPoint(bx, by, bz, cornerB)
        || !projectPoint(cx, cy, cz, cornerC) || !projectPoint(dx, dy, dz, cornerD)) return;
        setShadedColor(color, shade);
        Fill.quad(cornerA.x, cornerA.y, cornerB.x, cornerB.y, cornerC.x, cornerC.y, cornerD.x, cornerD.y);
    }

    private static void drawWorldTriangle(float ax, float ay, float az, float bx, float by, float bz,
                                          float cx, float cy, float cz, Color color, float shade){
        if(!visibleFace(ax, ay, az, bx, by, bz, cx, cy, cz)) return;
        if(!projectPoint(ax, ay, az, cornerA) || !projectPoint(bx, by, bz, cornerB) || !projectPoint(cx, cy, cz, cornerC)) return;
        setShadedColor(color, shade);
        Fill.tri(cornerA.x, cornerA.y, cornerB.x, cornerB.y, cornerC.x, cornerC.y);
    }

    private static float seed01(int seed){
        int value = seed;
        value ^= value >>> 16;
        value *= 0x7feb352d;
        value ^= value >>> 15;
        value *= 0x846ca68b;
        value ^= value >>> 16;
        return (value & 0x00ffffff) / 16777215f;
    }

    /** A faceted, extruded crystal shard, lit and culled as real 3D geometry. */
    private static void drawCrystal(float x, float y, float baseZ, float height, float radius, float rotation, Color color){
        int sides = 5;
        float tipX = x + Mathf.cosDeg(rotation + 28f) * radius * 0.12f;
        float tipY = y + Mathf.sinDeg(rotation + 28f) * radius * 0.12f;
        float tipZ = baseZ + height;
        for(int side = 0; side < sides; side++){
            float angleA = rotation + side * 360f / sides;
            float angleB = rotation + (side + 1) * 360f / sides;
            float ax = x + Mathf.cosDeg(angleA) * radius;
            float ay = y + Mathf.sinDeg(angleA) * radius;
            float bx = x + Mathf.cosDeg(angleB) * radius;
            float by = y + Mathf.sinDeg(angleB) * radius;
            float shade = side % 2 == 0 ? 1.20f : 0.74f;
            drawWorldTriangle(ax, ay, baseZ, bx, by, baseZ, tipX, tipY, tipZ, color, shade);
        }
    }

    private static void drawOreCluster(Tile tile, OreBlock ore, float distanceFade){
        Color oreColor = Tmp.c3.set(ore.itemDrop == null ? ore.mapColor : ore.itemDrop.color).lerp(skyHorizonColor, distanceFade);
        float x = tile.worldx(), y = tile.worldy();
        float half = tilesize * 0.36f;
        Color shadow = Tmp.c4.set(0f, 0f, 0f, 0.24f);
        drawWorldQuad(x - half, y - half, 0.06f, x + half, y - half, 0.06f,
            x + half, y + half, 0.06f, x - half, y + half, 0.06f, shadow, 1f);

        int seed = tile.x * 73856093 ^ tile.y * 19349663 ^ (ore.itemDrop == null ? 0 : ore.itemDrop.name.hashCode());
        for(int shard = 0; shard < 4; shard++){
            float a = seed01(seed + shard * 0x9e3779b9);
            float b = seed01(seed + shard * 0x7f4a7c15);
            float c = seed01(seed + shard * 0x51ed270b);
            float angle = a * 360f;
            float offset = shard == 0 ? 0f : tilesize * (0.07f + b * 0.18f);
            float cx = x + Mathf.cosDeg(angle) * offset;
            float cy = y + Mathf.sinDeg(angle) * offset;
            float radius = tilesize * (0.085f + b * 0.075f);
            float height = tilesize * (0.32f + c * 0.52f);
            drawCrystal(cx, cy, 0.16f, height, radius, angle + c * 36f, oreColor);
        }
        Draw.color();
    }

    private static void drawOrientedBox(float centerX, float centerY, float zBottom, float zTop,
                                        float halfWidth, float halfDepth, float rotation, Color material){
        float forwardX = Mathf.cosDeg(rotation), forwardY = Mathf.sinDeg(rotation);
        float rightX = forwardY, rightY = -forwardX;
        float backLeftX = centerX - rightX * halfWidth - forwardX * halfDepth;
        float backLeftY = centerY - rightY * halfWidth - forwardY * halfDepth;
        float backRightX = centerX + rightX * halfWidth - forwardX * halfDepth;
        float backRightY = centerY + rightY * halfWidth - forwardY * halfDepth;
        float frontRightX = centerX + rightX * halfWidth + forwardX * halfDepth;
        float frontRightY = centerY + rightY * halfWidth + forwardY * halfDepth;
        float frontLeftX = centerX - rightX * halfWidth + forwardX * halfDepth;
        float frontLeftY = centerY - rightY * halfWidth + forwardY * halfDepth;

        drawWorldQuad(frontLeftX, frontLeftY, zBottom, frontLeftX, frontLeftY, zTop,
            frontRightX, frontRightY, zTop, frontRightX, frontRightY, zBottom, material, 0.98f);
        drawWorldQuad(backRightX, backRightY, zBottom, backRightX, backRightY, zTop,
            backLeftX, backLeftY, zTop, backLeftX, backLeftY, zBottom, material, 0.60f);
        drawWorldQuad(frontRightX, frontRightY, zBottom, frontRightX, frontRightY, zTop,
            backRightX, backRightY, zTop, backRightX, backRightY, zBottom, material, 0.76f);
        drawWorldQuad(backLeftX, backLeftY, zBottom, backLeftX, backLeftY, zTop,
            frontLeftX, frontLeftY, zTop, frontLeftX, frontLeftY, zBottom, material, 0.72f);
        drawWorldQuad(backLeftX, backLeftY, zTop, backRightX, backRightY, zTop,
            frontRightX, frontRightY, zTop, frontLeftX, frontLeftY, zTop, material, 1.18f);
    }

    private static void drawWorldShadow(float x, float y, float halfWidth, float halfDepth, float rotation, float alpha){
        float forwardX = Mathf.cosDeg(rotation), forwardY = Mathf.sinDeg(rotation);
        float rightX = forwardY, rightY = -forwardX;
        float backLeftX = x - rightX * halfWidth - forwardX * halfDepth;
        float backLeftY = y - rightY * halfWidth - forwardY * halfDepth;
        float backRightX = x + rightX * halfWidth - forwardX * halfDepth;
        float backRightY = y + rightY * halfWidth - forwardY * halfDepth;
        float frontRightX = x + rightX * halfWidth + forwardX * halfDepth;
        float frontRightY = y + rightY * halfWidth + forwardY * halfDepth;
        float frontLeftX = x - rightX * halfWidth + forwardX * halfDepth;
        float frontLeftY = y - rightY * halfWidth + forwardY * halfDepth;
        Color shadow = Tmp.c4.set(0f, 0f, 0f, alpha);
        drawWorldQuad(backLeftX, backLeftY, 0.07f, backRightX, backRightY, 0.07f,
            frontRightX, frontRightY, 0.07f, frontLeftX, frontLeftY, 0.07f, shadow, 1f);
    }

    private static boolean drawTexturedWorldQuad(TextureRegion region,
                                                  float ax, float ay, float az, float bx, float by, float bz,
                                                  float cx, float cy, float cz, float dx, float dy, float dz){
        if(region == null || !Core.atlas.isFound(region) || !visibleFace(ax, ay, az, bx, by, bz, cx, cy, cz)) return false;
        if(!projectPoint(ax, ay, az, cornerA) || !projectPoint(bx, by, bz, cornerB)
        || !projectPoint(cx, cy, cz, cornerC) || !projectPoint(dx, dy, dz, cornerD)) return false;
        Draw.color(Color.white);
        Fill.quad(region, cornerA.x, cornerA.y, cornerB.x, cornerB.y, cornerC.x, cornerC.y, cornerD.x, cornerD.y);
        return true;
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
                float distanceFade = Mathf.clamp((Mathf.sqrt(dx * dx + dy * dy) - tilesize * 7f) / (tilesize * 20f)) * 0.48f;
                if(overlay instanceof OreBlock ore && ore.itemDrop != null){
                    drawOreCluster(tile, ore, distanceFade);
                }else{
                    TextureRegion region = overlay.region;
                    if(overlay.variantRegions != null && overlay.variantRegions.length > 0){
                        region = overlay.variantRegions[overlay.variant(tile.x, tile.y, overlay.variantRegions.length)];
                    }
                    if(region != null && Core.atlas.isFound(region)){
                        Color overlayTint = Tmp.c1.set(Color.white).lerp(skyHorizonColor, distanceFade);
                        drawFloorTile(region, tile.worldx(), tile.worldy(), 0.045f, tilesize, overlayTint);
                    }
                }
            }
        }
    }

    private static WorldSprite obtainModel(int kind, float x, float y, float z, Tile tile, Color tint,
                                           float rotation, float gait, float phase, boolean shooting, float scale){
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
        sprite.set(kind, x, y, z, tile, tint, rotation, gait, phase, shooting, scale, depth);
        drawQueue.add(sprite);
        return sprite;
    }

    private static void drawWorldModel(WorldSprite sprite){
        if(sprite.kind == modelBlock){
            drawBlockModel(sprite.tile);
        }else if(sprite.kind == modelAstronaut){
            drawAstronautModel(sprite.x, sprite.y, sprite.rotation, sprite.gait, sprite.phase, sprite.tint, sprite.shooting);
        }else{
            drawRobotModel(sprite.x, sprite.y, sprite.z, sprite.rotation, sprite.gait, sprite.phase, sprite.tint, sprite.scale);
        }
    }

    private static boolean isTurretBlock(Block block){
        String name = block.name;
        return name.contains("turret") || name.equals("duo") || name.equals("scatter") || name.equals("hail")
            || name.equals("salvo") || name.equals("swarmer") || name.equals("cyclone") || name.equals("foreshadow");
    }

    private static float blockModelHeight(Block block){
        String name = block.name;
        if(name.contains("wall")) return tilesize * 0.92f;
        if(isTurretBlock(block)) return tilesize * (1.75f + Math.min(block.size - 1, 2) * 0.25f);
        if(name.contains("drill") || name.contains("pump")) return tilesize * 1.48f;
        return tilesize * (block.size > 1 ? 1.35f : 1.28f);
    }

    private static void drawBlockModel(Tile tile){
        Block block = tile.block();
        float x = tile.build == null ? tile.worldx() : tile.build.x;
        float y = tile.build == null ? tile.worldy() : tile.build.y;
        float halfX = Math.max(tilesize * 0.43f, tilesize * block.size * 0.48f);
        float halfY = halfX;
        float zBottom = 0.22f;
        float zTop = blockModelHeight(block);
        float x0 = x - halfX, x1 = x + halfX, y0 = y - halfY, y1 = y + halfY;
        float cameraX = fpCamera.position.x - x, cameraY = fpCamera.position.y - y;
        boolean xIsNear = Math.abs(cameraX) >= Math.abs(cameraY);
        boolean positiveX = cameraX >= 0f, positiveY = cameraY >= 0f;
        TextureRegion face = block.fullIcon;
        if(face == null || !Core.atlas.isFound(face)) face = block.region;

        Color shadow = Tmp.c4.set(0f, 0f, 0f, 0.28f);
        drawWorldQuad(x0 - tilesize * 0.12f, y0 - tilesize * 0.12f, 0.08f,
            x1 + tilesize * 0.12f, y0 - tilesize * 0.12f, 0.08f,
            x1 + tilesize * 0.12f, y1 + tilesize * 0.12f, 0.08f,
            x0 - tilesize * 0.12f, y1 + tilesize * 0.12f, 0.08f, shadow, 1f);

        Color material = Tmp.c1.set(block.mapColor).lerp(metalBaseColor, 0.56f);
        Color teamColor = Tmp.c2.set(tile.build == null ? Pal.accent : tile.build.team.color);
        float margin = Math.min(tilesize * 0.14f, halfX * 0.12f);
        float decalBottom = zBottom + Math.min(tilesize * 0.12f, zTop * 0.12f);
        float decalTop = zTop - Math.min(tilesize * 0.12f, zTop * 0.12f);
        if(xIsNear){
            drawBlockSideY(x0, x1, y0, y1, zBottom, zTop, positiveY, material);
            drawBlockSideX(x0, x1, y0, y1, zBottom, zTop, positiveX, material);
            drawBlockFaceTextureX(face, positiveX ? x1 : x0, y0 + margin, y1 - margin, decalBottom, decalTop, positiveX);
        }else{
            drawBlockSideX(x0, x1, y0, y1, zBottom, zTop, positiveX, material);
            drawBlockSideY(x0, x1, y0, y1, zBottom, zTop, positiveY, material);
            drawBlockFaceTextureY(face, x0 + margin, x1 - margin, positiveY ? y1 : y0, decalBottom, decalTop, positiveY);
        }
        drawWorldQuad(x0, y0, zTop, x1, y0, zTop, x1, y1, zTop, x0, y1, zTop, material, 1.16f);

        float rotation = tile.build == null ? 0f : tile.build.rotation * 90f;
        if(isTurretBlock(block)){
            float hubWidth = Math.max(tilesize * 0.15f, halfX * 0.30f);
            float hubDepth = Math.max(tilesize * 0.16f, halfY * 0.29f);
            drawOrientedBox(x, y, zTop, zTop + tilesize * 0.24f, hubWidth, hubDepth, rotation, metalDarkColor);
            float forwardX = Mathf.cosDeg(rotation), forwardY = Mathf.sinDeg(rotation);
            float barrelOffset = halfY * 0.38f;
            drawOrientedBox(x + forwardX * barrelOffset, y + forwardY * barrelOffset,
                zTop + tilesize * 0.13f, zTop + tilesize * 0.34f,
                tilesize * 0.11f, Math.max(tilesize * 0.28f, halfY * 0.39f), rotation, teamColor);
        }else{
            float module = Math.max(tilesize * 0.12f, halfX * 0.24f);
            drawOrientedBox(x, y, zTop, zTop + tilesize * 0.12f, module, module, rotation, teamColor);
        }
        Draw.color();
    }

    private static void drawBlockSideX(float x0, float x1, float y0, float y1, float z0, float z1, boolean positive, Color color){
        if(positive){
            drawWorldQuad(x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, color, 0.82f);
        }else{
            drawWorldQuad(x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1, color, 0.66f);
        }
    }

    private static void drawBlockSideY(float x0, float x1, float y0, float y1, float z0, float z1, boolean positive, Color color){
        if(positive){
            drawWorldQuad(x1, y1, z0, x0, y1, z0, x0, y1, z1, x1, y1, z1, color, 0.76f);
        }else{
            drawWorldQuad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, color, 0.92f);
        }
    }

    private static void drawBlockFaceTextureX(TextureRegion region, float x, float y0, float y1, float z0, float z1, boolean positive){
        if(positive){
            drawTexturedWorldQuad(region, x, y0, z0, x, y1, z0, x, y1, z1, x, y0, z1);
        }else{
            drawTexturedWorldQuad(region, x, y1, z0, x, y0, z0, x, y0, z1, x, y1, z1);
        }
    }

    private static void drawBlockFaceTextureY(TextureRegion region, float x0, float x1, float y, float z0, float z1, boolean positive){
        if(positive){
            drawTexturedWorldQuad(region, x1, y, z0, x0, y, z0, x0, y, z1, x1, y, z1);
        }else{
            drawTexturedWorldQuad(region, x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1);
        }
    }

    private static void drawHelmetBand(float x, float y, float rotation,
                                       float lowerZ, float lowerWidth, float lowerDepth,
                                       float upperZ, float upperWidth, float upperDepth, Color color){
        float forwardX = Mathf.cosDeg(rotation), forwardY = Mathf.sinDeg(rotation);
        float rightX = forwardY, rightY = -forwardX;
        int sides = 8;
        for(int i = 0; i < sides; i++){
            float angleA = i * 360f / sides, angleB = (i + 1) * 360f / sides;
            float ca = Mathf.cosDeg(angleA), sa = Mathf.sinDeg(angleA);
            float cb = Mathf.cosDeg(angleB), sb = Mathf.sinDeg(angleB);
            float ax = x + rightX * ca * lowerWidth + forwardX * sa * lowerDepth;
            float ay = y + rightY * ca * lowerWidth + forwardY * sa * lowerDepth;
            float bx = x + rightX * cb * lowerWidth + forwardX * sb * lowerDepth;
            float by = y + rightY * cb * lowerWidth + forwardY * sb * lowerDepth;
            float cx = x + rightX * cb * upperWidth + forwardX * sb * upperDepth;
            float cy = y + rightY * cb * upperWidth + forwardY * sb * upperDepth;
            float dx = x + rightX * ca * upperWidth + forwardX * sa * upperDepth;
            float dy = y + rightY * ca * upperWidth + forwardY * sa * upperDepth;
            drawWorldQuad(ax, ay, lowerZ, bx, by, lowerZ, cx, cy, upperZ, dx, dy, upperZ,
                color, i % 2 == 0 ? 1.02f : 0.82f);
        }
    }

    private static void drawHelmetCap(float x, float y, float rotation, float z, float radius, Color color){
        float forwardX = Mathf.cosDeg(rotation), forwardY = Mathf.sinDeg(rotation);
        float rightX = forwardY, rightY = -forwardX;
        for(int i = 0; i < 8; i++){
            float angleA = i * 45f, angleB = (i + 1) * 45f;
            float ax = x + rightX * Mathf.cosDeg(angleA) * radius + forwardX * Mathf.sinDeg(angleA) * radius * 0.82f;
            float ay = y + rightY * Mathf.cosDeg(angleA) * radius + forwardY * Mathf.sinDeg(angleA) * radius * 0.82f;
            float bx = x + rightX * Mathf.cosDeg(angleB) * radius + forwardX * Mathf.sinDeg(angleB) * radius * 0.82f;
            float by = y + rightY * Mathf.cosDeg(angleB) * radius + forwardY * Mathf.sinDeg(angleB) * radius * 0.82f;
            drawWorldTriangle(x, y, z, ax, ay, z, bx, by, z, color, i % 2 == 0 ? 1.14f : 0.96f);
        }
    }

    private static void drawAstronautModel(float x, float y, float rotation, float gait, float phase, Color accent, boolean shooting){
        float forwardX = Mathf.cosDeg(rotation), forwardY = Mathf.sinDeg(rotation);
        float rightX = forwardY, rightY = -forwardX;
        float stride = Mathf.sin(Time.time * 8f + phase) * gait * 1.45f;
        float bob = Mathf.absin(Time.time + phase, 12f, 0.55f) * gait;
        drawWorldShadow(x, y, 7.4f, 5.4f, rotation, 0.30f);

        // Life-support pack, articulated legs, and heavy boots create a full silhouette instead of a flat cutout.
        drawOrientedBox(x - forwardX * 2.05f, y - forwardY * 2.05f, 8f + bob, 23f + bob,
            3.1f, 1.9f, rotation, metalDarkColor);
        for(int side = -1; side <= 1; side += 2){
            float step = stride * side;
            float legX = x + rightX * side * 2.15f + forwardX * step;
            float legY = y + rightY * side * 2.15f + forwardY * step;
            drawOrientedBox(legX, legY, 3.1f + bob, 12.5f + bob, 1.35f, 1.75f, rotation, suitShadowColor);
            drawOrientedBox(legX + forwardX * 0.5f, legY + forwardY * 0.5f, 0.55f + bob, 3.8f + bob,
                1.62f, 2.1f, rotation, metalDarkColor);
            drawOrientedBox(legX + forwardX * 1.0f, legY + forwardY * 1.0f, 3.1f + bob, 4.0f + bob,
                1.46f, 1.7f, rotation, accent);
        }

        drawOrientedBox(x, y, 10.7f + bob, 15.2f + bob, 4.0f, 2.65f, rotation, suitShadowColor);
        drawOrientedBox(x, y, 13.2f + bob, 23.2f + bob, 4.35f, 2.75f, rotation, suitBaseColor);
        drawOrientedBox(x + forwardX * 2.6f, y + forwardY * 2.6f, 15.3f + bob, 21.5f + bob,
            3.08f, 0.22f, rotation, metalDarkColor);
        drawOrientedBox(x + forwardX * 2.88f, y + forwardY * 2.88f, 16.7f + bob, 19.6f + bob,
            2.18f, 0.16f, rotation, accent);

        for(int side = -1; side <= 1; side += 2){
            float shoulderX = x + rightX * side * 4.9f + forwardX * 0.15f;
            float shoulderY = y + rightY * side * 4.9f + forwardY * 0.15f;
            float armSwing = side * stride * (shooting ? 0.14f : 0.42f);
            drawOrientedBox(shoulderX, shoulderY, 18.5f + bob, 22.9f + bob, 1.75f, 2.2f, rotation, accent);
            drawOrientedBox(shoulderX + rightX * side * 0.18f, shoulderY + rightY * side * 0.18f,
                12.6f + bob, 19.4f + bob, 1.48f, 1.85f, rotation, suitBaseColor);
            float forearmX = shoulderX + rightX * side * 0.38f + forwardX * (0.7f + armSwing);
            float forearmY = shoulderY + rightY * side * 0.38f + forwardY * (0.7f + armSwing);
            drawOrientedBox(forearmX, forearmY, 7.1f + bob, 14.4f + bob, 1.42f, 1.8f, rotation, suitShadowColor);
            drawOrientedBox(forearmX + forwardX * 0.35f, forearmY + forwardY * 0.35f,
                7.6f + bob, 10.0f + bob, 1.48f, 1.88f, rotation, accent);
            drawOrientedBox(forearmX + forwardX * 0.72f, forearmY + forwardY * 0.72f,
                5.1f + bob, 8.3f + bob, 1.32f, 1.5f, rotation, metalDarkColor);
        }

        drawHelmetBand(x, y, rotation, 22.2f + bob, 2.55f, 2.15f, 24.1f + bob, 3.55f, 2.8f, suitShadowColor);
        drawHelmetBand(x, y, rotation, 24.1f + bob, 3.55f, 2.8f, 27.2f + bob, 3.72f, 2.9f, suitBaseColor);
        drawHelmetBand(x, y, rotation, 27.2f + bob, 3.72f, 2.9f, 29.3f + bob, 2.72f, 2.2f, suitBaseColor);
        drawHelmetCap(x, y, rotation, 29.3f + bob, 2.72f, suitBaseColor);
        drawOrientedBox(x + forwardX * 2.52f, y + forwardY * 2.52f, 24.4f + bob, 27.5f + bob,
            2.72f, 0.24f, rotation, visorColor);
        drawOrientedBox(x + forwardX * 2.82f, y + forwardY * 2.82f, 25.5f + bob, 26.45f + bob,
            2.04f, 0.14f, rotation, visorGlowColor);
        drawOrientedBox(x + forwardX * 3.00f, y + forwardY * 3.00f, 25.72f + bob, 26.18f + bob,
            1.68f, 0.10f, rotation, visorColor);
        Draw.color();
    }

    private static void drawRobotModel(float x, float y, float centerZ, float rotation, float gait, float phase, Color team, float scale){
        float forwardX = Mathf.cosDeg(rotation), forwardY = Mathf.sinDeg(rotation);
        float rightX = forwardY, rightY = -forwardX;
        float height = tilesize * 1.75f * scale;
        float baseZ = centerZ - height / 2f;
        float stride = Mathf.sin(Time.time * 8.5f + phase) * gait * tilesize * 0.10f * scale;
        float halfWidth = tilesize * 0.49f * scale;
        float halfDepth = tilesize * 0.36f * scale;
        drawWorldShadow(x, y, halfWidth * 1.32f, halfDepth * 1.45f, rotation, 0.28f);

        for(int side = -1; side <= 1; side += 2){
            float legX = x + rightX * side * halfWidth * 0.60f + forwardX * stride * side;
            float legY = y + rightY * side * halfWidth * 0.60f + forwardY * stride * side;
            drawOrientedBox(legX, legY, baseZ + 0.25f, baseZ + height * 0.42f,
                tilesize * 0.13f * scale, tilesize * 0.16f * scale, rotation, metalDarkColor);
            drawOrientedBox(legX + forwardX * tilesize * 0.11f * scale, legY + forwardY * tilesize * 0.11f * scale,
                baseZ + height * 0.34f, baseZ + height * 0.48f,
                tilesize * 0.20f * scale, tilesize * 0.22f * scale, rotation, team);
        }

        drawOrientedBox(x, y, baseZ + height * 0.34f, baseZ + height * 0.79f,
            halfWidth, halfDepth, rotation, metalBaseColor);
        drawOrientedBox(x, y, baseZ + height * 0.47f, baseZ + height * 0.72f,
            halfWidth * 0.82f, halfDepth * 1.08f, rotation, team);
        drawOrientedBox(x + forwardX * halfDepth * 1.12f, y + forwardY * halfDepth * 1.12f,
            baseZ + height * 0.47f, baseZ + height * 0.71f,
            halfWidth * 0.52f, tilesize * 0.08f * scale, rotation, visorColor);
        drawOrientedBox(x + forwardX * halfDepth * 1.24f, y + forwardY * halfDepth * 1.24f,
            baseZ + height * 0.57f, baseZ + height * 0.62f,
            halfWidth * 0.36f, tilesize * 0.05f * scale, rotation, visorGlowColor);
        for(int side = -1; side <= 1; side += 2){
            float armX = x + rightX * side * halfWidth * 1.16f;
            float armY = y + rightY * side * halfWidth * 1.16f;
            drawOrientedBox(armX, armY, baseZ + height * 0.35f, baseZ + height * 0.77f,
                tilesize * 0.15f * scale, tilesize * 0.19f * scale, rotation, metalDarkColor);
            drawOrientedBox(armX + forwardX * tilesize * 0.20f * scale, armY + forwardY * tilesize * 0.20f * scale,
                baseZ + height * 0.42f, baseZ + height * 0.51f,
                tilesize * 0.18f * scale, tilesize * 0.24f * scale, rotation, team);
        }
        drawOrientedBox(x, y, baseZ + height * 0.77f, baseZ + height * 0.98f,
            halfWidth * 0.48f, halfDepth * 0.44f, rotation, metalDarkColor);
        drawOrientedBox(x + forwardX * halfDepth * 0.42f, y + forwardY * halfDepth * 0.42f,
            baseZ + height * 0.83f, baseZ + height * 0.92f,
            halfWidth * 0.31f, tilesize * 0.06f * scale, rotation, visorGlowColor);
        Draw.color();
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
                float worldX = tile.build == null ? tile.worldx() : tile.build.x;
                float worldY = tile.build == null ? tile.worldy() : tile.build.y;
                Color tint = tile.build == null ? block.mapColor : tile.build.team.color;
                float height = blockModelHeight(block);
                obtainModel(modelBlock, worldX, worldY, height / 2f, tile, tint, 0f, 0f, 0f, false, 1f);
            }
        }

        Groups.unit.each(unit -> {
            if(unit == null || !unit.isValid() || unit == player.unit() || unit.inFogTo(player.team()) || unit.type == null) return;
            float dx = unit.x - fpCamera.position.x, dy = unit.y - fpCamera.position.y;
            if(dx * dx + dy * dy > radius2) return;

            boolean remotePlayer = unit.isPlayer();
            Player other = remotePlayer ? unit.getPlayer() : null;
            float speed = Math.max(0.01f, unit.speed());
            float gait = Mathf.clamp(unit.vel.len() / speed);
            float phase = (unit.id() % 17) * 0.61f;
            Color tint = remotePlayer ? skinColors[skinFor(other)] : unit.team.color;
            float scale = Mathf.clamp(unit.hitSize / Math.max(1f, tilesize), 0.72f, 2.8f);
            float baseZ = unit.elevation * tilesize * 1.5f;
            float height = remotePlayer ? 31f : tilesize * 1.75f * scale;
            int kind = remotePlayer ? modelAstronaut : modelRobot;
            obtainModel(kind, unit.x, unit.y, baseZ + height / 2f, null, tint, unit.rotation,
                gait, phase, other != null && other.shooting, scale);
        });

        Groups.player.each(other -> {
            if(other == null || other == player || !other.dead()) return;
            float dx = other.x - fpCamera.position.x, dy = other.y - fpCamera.position.y;
            if(dx * dx + dy * dy > radius2) return;
            Tile tile = world.tileWorld(other.x, other.y);
            if(tile == null || state.rules.fog && !fogControl.isVisibleTile(player.team(), tile.x, tile.y)) return;
            float rotation = Angles.angle(other.x, other.y, fpCamera.position.x, fpCamera.position.y);
            obtainModel(modelAstronaut, other.x, other.y, 14f, null, skinColors[skinFor(other)], rotation, 0f, 0f, false, 1f);
        });

        drawQueue.sort((first, second) -> Float.compare(second.depth, first.depth));
        for(WorldSprite sprite : drawQueue){
            drawWorldModel(sprite);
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
        tint.a = 0.34f;
        float halfSize = tilesize * block.size * 0.45f;
        float rotation = control == null || control.input == null ? 0f : control.input.rotation * 90f;
        drawWorldShadow(tile.worldx(), tile.worldy(), halfSize, halfSize, rotation, 0.22f);
        drawOrientedBox(tile.worldx(), tile.worldy(), 0.25f, blockModelHeight(block), halfSize, halfSize, rotation, tint);
        Draw.color();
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
        return Math.min(width, height) * 0.12f;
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

    private static boolean projectViewPoint(float x, float y, float depth, Vec3 out){
        float worldX = fpCamera.position.x + cameraRight.x * x + cameraUp.x * y + fpCamera.direction.x * depth;
        float worldY = fpCamera.position.y + cameraRight.y * x + cameraUp.y * y + fpCamera.direction.y * depth;
        float worldZ = fpCamera.position.z + cameraRight.z * x + cameraUp.z * y + fpCamera.direction.z * depth;
        return projectPoint(worldX, worldY, worldZ, out);
    }

    private static void drawViewQuad(float ax, float ay, float ad, float bx, float by, float bd,
                                     float cx, float cy, float cd, float dx, float dy, float dd,
                                     Color color, float shade){
        if(!projectViewPoint(ax, ay, ad, cornerA) || !projectViewPoint(bx, by, bd, cornerB)
        || !projectViewPoint(cx, cy, cd, cornerC) || !projectViewPoint(dx, dy, dd, cornerD)) return;
        setShadedColor(color, shade);
        Fill.quad(cornerA.x, cornerA.y, cornerB.x, cornerB.y, cornerC.x, cornerC.y, cornerD.x, cornerD.y);
    }

    /** Camera-space geometry helpers keep the first-person suit, arms and weapon fully procedural. */
    private static void drawViewTriangle(float ax, float ay, float ad, float bx, float by, float bd,
                                         float cx, float cy, float cd, Color color, float shade){
        if(!projectViewPoint(ax, ay, ad, cornerA) || !projectViewPoint(bx, by, bd, cornerB)
        || !projectViewPoint(cx, cy, cd, cornerC)) return;
        setShadedColor(color, shade);
        Fill.tri(cornerA.x, cornerA.y, cornerB.x, cornerB.y, cornerC.x, cornerC.y);
    }

    /** Draws a faceted procedural limb between camera-space joints. */
    private static void drawViewLimb(float startX, float startY, float startDepth,
                                     float endX, float endY, float endDepth,
                                     float halfWidth, float halfDepth, Color material, float shade){
        float dx = endX - startX, dy = endY - startY, dz = endDepth - startDepth;
        float length = Mathf.sqrt(dx * dx + dy * dy + dz * dz);
        if(length <= 0.0001f) return;

        float planarLength = Mathf.sqrt(dx * dx + dy * dy);
        float ux = planarLength > 0.0001f ? -dy / planarLength : 1f;
        float uy = planarLength > 0.0001f ? dx / planarLength : 0f;
        float axisX = dx / length, axisY = dy / length, axisDepth = dz / length;
        float vx = -axisDepth * uy, vy = axisDepth * ux, vDepth = axisX * uy - axisY * ux;
        float vLength = Mathf.sqrt(vx * vx + vy * vy + vDepth * vDepth);
        if(vLength > 0.0001f){
            vx /= vLength;
            vy /= vLength;
            vDepth /= vLength;
        }

        float sx0 = startX - ux * halfWidth - vx * halfDepth;
        float sy0 = startY - uy * halfWidth - vy * halfDepth;
        float sd0 = startDepth - vDepth * halfDepth;
        float sx1 = startX + ux * halfWidth - vx * halfDepth;
        float sy1 = startY + uy * halfWidth - vy * halfDepth;
        float sd1 = startDepth - vDepth * halfDepth;
        float sx2 = startX + ux * halfWidth + vx * halfDepth;
        float sy2 = startY + uy * halfWidth + vy * halfDepth;
        float sd2 = startDepth + vDepth * halfDepth;
        float sx3 = startX - ux * halfWidth + vx * halfDepth;
        float sy3 = startY - uy * halfWidth + vy * halfDepth;
        float sd3 = startDepth + vDepth * halfDepth;

        float ex0 = endX - ux * halfWidth - vx * halfDepth;
        float ey0 = endY - uy * halfWidth - vy * halfDepth;
        float ed0 = endDepth - vDepth * halfDepth;
        float ex1 = endX + ux * halfWidth - vx * halfDepth;
        float ey1 = endY + uy * halfWidth - vy * halfDepth;
        float ed1 = endDepth - vDepth * halfDepth;
        float ex2 = endX + ux * halfWidth + vx * halfDepth;
        float ey2 = endY + uy * halfWidth + vy * halfDepth;
        float ed2 = endDepth + vDepth * halfDepth;
        float ex3 = endX - ux * halfWidth + vx * halfDepth;
        float ey3 = endY - uy * halfWidth + vy * halfDepth;
        float ed3 = endDepth + vDepth * halfDepth;

        drawViewQuad(sx0, sy0, sd0, sx3, sy3, sd3, sx2, sy2, sd2, sx1, sy1, sd1, material, shade * 0.78f);
        drawViewQuad(ex0, ey0, ed0, ex1, ey1, ed1, ex2, ey2, ed2, ex3, ey3, ed3, material, shade * 0.72f);
        drawViewQuad(sx0, sy0, sd0, sx1, sy1, sd1, ex1, ey1, ed1, ex0, ey0, ed0, material, shade * 0.86f);
        drawViewQuad(sx1, sy1, sd1, sx2, sy2, sd2, ex2, ey2, ed2, ex1, ey1, ed1, material, shade * 1.08f);
        drawViewQuad(sx2, sy2, sd2, sx3, sy3, sd3, ex3, ey3, ed3, ex2, ey2, ed2, material, shade * 0.95f);
        drawViewQuad(sx3, sy3, sd3, sx0, sy0, sd0, ex0, ey0, ed0, ex3, ey3, ed3, material, shade * 0.68f);
    }

    private static void drawViewBox(float centerX, float centerY, float depth,
                                    float halfWidth, float halfHeight, float halfDepth, Color material){
        float near = depth - halfDepth, far = depth + halfDepth;
        drawViewQuad(centerX - halfWidth, centerY - halfHeight, near,
            centerX - halfWidth, centerY + halfHeight, near,
            centerX + halfWidth, centerY + halfHeight, near,
            centerX + halfWidth, centerY - halfHeight, near, material, 1.02f);
        drawViewQuad(centerX - halfWidth, centerY + halfHeight, near,
            centerX + halfWidth, centerY + halfHeight, near,
            centerX + halfWidth, centerY + halfHeight, far,
            centerX - halfWidth, centerY + halfHeight, far, material, 1.20f);
        drawViewQuad(centerX + halfWidth, centerY - halfHeight, far,
            centerX + halfWidth, centerY + halfHeight, far,
            centerX + halfWidth, centerY + halfHeight, near,
            centerX + halfWidth, centerY - halfHeight, near, material, 0.74f);
        drawViewQuad(centerX - halfWidth, centerY - halfHeight, near,
            centerX - halfWidth, centerY + halfHeight, near,
            centerX - halfWidth, centerY + halfHeight, far,
            centerX - halfWidth, centerY - halfHeight, far, material, 0.68f);
        drawViewQuad(centerX - halfWidth, centerY - halfHeight, far,
            centerX + halfWidth, centerY - halfHeight, far,
            centerX + halfWidth, centerY - halfHeight, near,
            centerX - halfWidth, centerY - halfHeight, near, material, 0.60f);
    }

    private static void drawFirstPersonBody(){
        Unit unit = player == null ? null : player.unit();
        if(unit == null || !unit.isValid()) return;
        float speed = Math.max(0.01f, unit.speed());
        float gait = Mathf.clamp(unit.vel.len() / speed);
        float bob = Mathf.sin(Time.time * 8f, 10f, 0.45f) * gait;
        float sway = Mathf.sin(Time.time * 5f, 0.32f, 1f) * gait;
        Color accent = skinColors[selectedSkin()];

        // Camera-space chest, shoulder plates, sleeves and waist are all generated from shaded geometry.
        drawViewBox(0f, -13.1f + bob, 27f, 6.15f, 4.8f, 3.1f, suitShadowColor);
        drawViewBox(0f, -11.5f + bob, 24f, 4.75f, 4.05f, 2.35f, suitBaseColor);
        drawViewBox(0f, -11.45f + bob, 21.2f, 3.65f, 2.65f, 1.15f, accent);
        drawViewBox(0f, -16.8f + bob, 26f, 5.1f, 1.65f, 2.8f, metalDarkColor);
        drawViewBox(0f, -16.25f + bob, 23f, 4.1f, 0.78f, 1.05f, accent);
        drawViewBox(-5.2f, -9.7f + bob, 22.5f, 2.05f, 2.35f, 2.45f, accent);
        drawViewBox(5.2f, -9.7f + bob, 22.5f, 2.05f, 2.35f, 2.45f, accent);

        drawViewLimb(-5.1f, -9.7f + bob, 22.5f, -4.25f, -8.0f + bob + sway, 18.2f,
            1.72f, 1.42f, suitShadowColor, 1f);
        drawViewLimb(5.1f, -9.7f + bob, 22.5f, 4.25f, -8.0f + bob - sway, 18.2f,
            1.72f, 1.42f, suitShadowColor, 1f);
        drawViewLimb(-4.25f, -8.0f + bob + sway, 18.2f, -3.15f, -6.25f + bob + sway, 14.8f,
            1.35f, 1.12f, suitBaseColor, 0.98f);
        drawViewLimb(4.25f, -8.0f + bob - sway, 18.2f, 3.15f, -6.25f + bob - sway, 14.8f,
            1.35f, 1.12f, suitBaseColor, 0.98f);
        drawViewLimb(-4.8f, -9.5f + bob + sway, 21.9f, -4.15f, -8.1f + bob + sway, 18.2f,
            0.58f, 0.42f, accent, 1.12f);
        drawViewLimb(4.8f, -9.5f + bob - sway, 21.9f, 4.15f, -8.1f + bob - sway, 18.2f,
            0.58f, 0.42f, accent, 1.12f);
        Draw.color();
    }

    private static void drawFirstPersonHandsAndWeapon(){
        Unit unit = player == null ? null : player.unit();
        if(unit == null || !unit.isValid()) return;

        float speed = Math.max(0.01f, unit.speed());
        float gait = Mathf.clamp(unit.vel.len() / speed);
        float bob = Mathf.sin(Time.time * 8f, 10f, 0.45f) * gait;
        float sway = Mathf.sin(Time.time * 5f, 0.32f, 1f) * gait;
        boolean firing = player != null && player.shooting;
        float recoil = firing ? 0.45f + Mathf.absin(Time.time, 18f, 0.32f) : 0f;
        float weaponX = 0.12f + sway * 0.3f;
        float weaponY = -4.9f + bob * 0.45f - recoil * 0.45f - (sprinting ? gait * 0.7f : 0f);
        float weaponDepth = 15.6f - recoil * 0.6f;
        Color accent = skinColors[selectedSkin()];

        // Forearms flow out from the procedural suit and converge naturally on the weapon.
        drawViewLimb(-3.15f, -6.25f + bob + sway, 14.8f, -1.72f + weaponX, -4.95f + weaponY * 0.12f, 15.6f,
            1.20f, 0.92f, suitShadowColor, 0.96f);
        drawViewLimb(3.15f, -6.25f + bob - sway, 14.8f, 1.38f + weaponX, -5.35f + weaponY * 0.10f, 12.7f,
            1.16f, 0.88f, suitBaseColor, 1.02f);
        drawViewBox(-2.2f + weaponX, -5.05f + bob, 15.4f, 1.32f, 0.68f, 0.92f, metalDarkColor);
        drawViewBox(1.62f + weaponX, -5.45f + bob, 12.9f, 1.20f, 0.72f, 0.82f, metalDarkColor);

        // A compact low-poly carbine: barrel, handguard, receiver, rail, sight, stock and grip.
        drawViewBox(weaponX, weaponY + 0.30f, 22.8f - recoil * 0.6f, 0.48f, 0.45f, 5.4f, metalDarkColor);
        drawViewBox(weaponX, weaponY + 0.30f, 18.8f - recoil * 0.6f, 0.88f, 0.72f, 3.7f, metalBaseColor);
        drawViewBox(weaponX, weaponY + 0.05f, weaponDepth, 1.45f, 1.08f, 3.05f, metalDarkColor);
        drawViewBox(weaponX, weaponY + 0.12f, weaponDepth - 0.55f, 1.20f, 0.75f, 2.65f, metalBaseColor);
        drawViewBox(weaponX, weaponY - 0.90f, weaponDepth - 0.15f, 0.64f, 0.92f, 0.82f, metalDarkColor);
        drawViewBox(weaponX + 1.15f, weaponY - 1.55f, 12.5f - recoil * 0.6f, 0.56f, 1.38f, 0.70f, metalDarkColor);
        drawViewBox(weaponX + 1.15f, weaponY - 2.13f, 12.65f - recoil * 0.6f, 0.42f, 0.32f, 0.58f, accent);
        drawViewBox(weaponX, weaponY + 1.30f, weaponDepth + 0.2f, 0.62f, 0.34f, 1.05f, metalDarkColor);
        drawViewBox(weaponX, weaponY + 1.62f, weaponDepth + 0.1f, 0.34f, 0.34f, 0.42f, weaponGlowColor);
        drawViewBox(weaponX, weaponY + 0.82f, 18.4f - recoil * 0.6f, 0.54f, 0.22f, 2.75f, weaponGlowColor);
        drawViewBox(weaponX - 1.05f, weaponY - 0.10f, 18.0f - recoil * 0.6f, 0.52f, 0.82f, 1.65f, metalDarkColor);

        // Gloved palms and individual fingers sit in front of the gun, completing the hand silhouettes.
        float leftPalmX = -1.78f + weaponX, rightPalmX = 1.35f + weaponX;
        drawViewBox(leftPalmX, -4.88f + bob, 15.0f, 1.03f, 0.72f, 0.66f, gloveColor);
        drawViewBox(rightPalmX, -5.33f + bob, 12.55f, 0.98f, 0.74f, 0.62f, gloveColor);
        drawViewBox(leftPalmX - 0.78f, -5.14f + bob, 14.35f, 0.36f, 0.78f, 0.82f, accent);
        drawViewBox(rightPalmX + 0.76f, -5.58f + bob, 12.0f, 0.30f, 0.82f, 0.72f, accent);
        for(int finger = 0; finger < 4; finger++){
            float spread = (finger - 1.5f) * 0.42f;
            drawViewLimb(leftPalmX + spread, -4.58f + bob, 15.0f,
                leftPalmX + spread + 0.12f, -5.05f + bob, 14.1f,
                0.23f, 0.18f, gloveColor, 1.02f);
            drawViewLimb(rightPalmX - 0.45f, -5.08f + bob + spread * 0.34f, 12.5f,
                rightPalmX - 0.88f, -4.88f + bob + spread * 0.34f, 13.2f,
                0.22f, 0.17f, gloveColor, 1.02f);
        }
        drawViewLimb(leftPalmX + 0.78f, -5.02f + bob, 14.8f, leftPalmX + 1.12f, -4.62f + bob, 15.2f,
            0.26f, 0.19f, gloveColor, 1.02f);
        drawViewLimb(rightPalmX - 0.78f, -5.54f + bob, 12.6f, rightPalmX - 1.08f, -5.15f + bob, 13.0f,
            0.26f, 0.19f, gloveColor, 1.02f);

        if(firing && ((int)(Time.time * 24f) % 3) != 0){
            float flashX = weaponX;
            float flashY = weaponY + 0.30f;
            float flashDepth = 28.2f - recoil * 0.6f;
            float flashScale = 0.74f + Mathf.absin(Time.time, 16f, 0.25f);
            drawViewTriangle(flashX - 0.62f * flashScale, flashY - 0.24f, flashDepth,
                flashX + 0.62f * flashScale, flashY - 0.24f, flashDepth,
                flashX, flashY + 1.18f * flashScale, flashDepth + 0.7f, muzzleGlowColor, 1.18f);
            drawViewTriangle(flashX - 0.25f * flashScale, flashY - 0.12f, flashDepth - 0.15f,
                flashX + 0.25f * flashScale, flashY - 0.12f, flashDepth - 0.15f,
                flashX, flashY + 0.64f * flashScale, flashDepth + 0.45f, Color.white, 1.1f);
        }
        Draw.color();
    }

    private static boolean insideCircle(float screenX, float screenY, float centerX, float centerY, float radius){
        float dx = screenX - centerX, dy = screenY - centerY;
        return dx * dx + dy * dy <= radius * radius;
    }

    private static void drawHud(){
        float width = Core.graphics.getWidth(), height = Core.graphics.getHeight();
        float centerX = width / 2f, centerY = height / 2f;
        float uiScale = Mathf.clamp(Math.min(width, height) / 720f, 0.9f, 1.6f);

        // Keep the reticle above the procedural hands and world scene.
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
            Fill.circle(stickX + touchMoveX * stickRadius * 0.68f, stickY + touchMoveY * stickRadius * 0.68f, stickRadius * 0.30f);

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

    public static void dispose(){
        drawQueue.clear();
        spritePool.clear();
        spriteCount = 0;
        trackedUnit = null;
    }

    private static final class WorldSprite{
        int kind;
        Tile tile;
        Color tint;
        float x, y, z, rotation, gait, phase, scale, depth;
        boolean shooting;

        void set(int kind, float x, float y, float z, Tile tile, Color tint, float rotation,
                 float gait, float phase, boolean shooting, float scale, float depth){
            this.kind = kind;
            this.x = x;
            this.y = y;
            this.z = z;
            this.tile = tile;
            this.tint = tint;
            this.rotation = rotation;
            this.gait = gait;
            this.phase = phase;
            this.shooting = shooting;
            this.scale = scale;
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

            boolean uiTouch = isUi(screenX, screenY);
            float stickRadius = joystickRadius(screenWidth, screenHeight) * 1.75f;
            boolean leftThumbZone = screenX <= screenWidth * 0.45f && screenY >= screenHeight * 0.45f;
            if(!uiTouch && movePointer < 0
            && (insideCircle(screenX, bottomY, joystickX(screenWidth), joystickY(screenHeight), stickRadius) || leftThumbZone)){
                movePointer = pointer;
                moveStartX = screenX;
                moveStartY = screenY;
                touchMoveX = touchMoveY = touchMoveTargetX = touchMoveTargetY = 0f;
                return true;
            }

            // Let menus and HUD widgets receive input, but use every unobstructed right-side drag to look around.
            if(uiTouch) return false;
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
                // Touch Y is top-left-origin while world +Y is forward: dragging up must produce positive moveY.
                float y = (moveStartY - screenY) / radius;
                float length = Mathf.sqrt(x * x + y * y);
                if(length <= joystickDeadzone){
                    touchMoveTargetX = touchMoveTargetY = 0f;
                }else{
                    float normalized = Mathf.clamp((Math.min(length, 1f) - joystickDeadzone) / (1f - joystickDeadzone));
                    float strength = Mathf.pow(normalized, joystickResponse);
                    float scale = strength / length;
                    touchMoveTargetX = x * scale;
                    touchMoveTargetY = y * scale;
                }
                return true;
            }
            if(pointer == lookPointer){
                int deltaX = screenX - lookLastX, deltaY = screenY - lookLastY;
                int totalX = screenX - lookStartX, totalY = screenY - lookStartY;
                if(totalX * totalX + totalY * totalY > 64) lookDragged = true;
                applyLookDelta(deltaX, deltaY, true);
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
                touchMoveX = touchMoveY = touchMoveTargetX = touchMoveTargetY = 0f;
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
