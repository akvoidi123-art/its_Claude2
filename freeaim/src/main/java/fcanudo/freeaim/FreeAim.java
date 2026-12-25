package fcanudo.freeaim;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.nio.file.Files;
import java.nio.file.Path;

/** Crosshair state, config and the ray that goes through the crosshair. */
public final class FreeAim {
    /** Offset of the crosshair from the screen center, in GUI pixels. */
    public static double cursorX, cursorY;

    public static boolean useOSMouse = false;
    public static boolean useCustomCursorLocking = false;
    public static float baseCameraSpeed = 200f;
    public static float verticalPercentage = 90f;
    public static float horizontalPercentage = 90f;

    private static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("freeaim.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    static { load(); }

    public static boolean isLocal(Entity entity) {
        var player = Minecraft.getInstance().player;
        return player != null && entity != null && entity.getUUID().equals(player.getUUID());
    }

    public static float partialTick() {
        return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
    }

    /** World direction from the camera through the crosshair. */
    public static Vec3 direction(Entity viewer, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        var window = mc.getWindow();
        double ndcX = cursorX / (window.getGuiScaledWidth() / 2.0);
        double ndcY = cursorY / (window.getGuiScaledHeight() / 2.0);
        double tan = Math.tan(Math.toRadians(Compat.fov(mc, partialTick)) / 2.0);
        double aspect = (double) window.getWidth() / window.getHeight();

        float pitch = viewer.getViewXRot(partialTick);
        float yaw = viewer.getViewYRot(partialTick);
        Vec3 forward = Vec3.directionFromRotation(pitch, yaw);
        Vec3 up = Vec3.directionFromRotation(pitch - 90f, yaw);
        Vec3 right = forward.cross(up);
        return forward.add(right.scale(ndcX * tan * aspect)).add(up.scale(-ndcY * tan)).normalize();
    }

    public static BlockHitResult blockHit(Entity viewer, double range, float partialTick, ClipContext.Fluid fluid) {
        Vec3 from = viewer.getEyePosition(partialTick);
        Vec3 to = from.add(direction(viewer, partialTick).scale(range));
        return viewer.level().clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, fluid, viewer));
    }

    /** Same as the vanilla pick, but along the crosshair ray. */
    public static HitResult pick(Entity viewer, double blockRange, double entityRange, float partialTick) {
        double range = Math.max(blockRange, entityRange);
        double rangeSq = range * range;
        Vec3 from = viewer.getEyePosition(partialTick);
        Vec3 dir = direction(viewer, partialTick);
        BlockHitResult block = blockHit(viewer, range, partialTick, ClipContext.Fluid.NONE);
        double blockDistSq = block.getLocation().distanceToSqr(from);
        if (block.getType() != HitResult.Type.MISS) {
            rangeSq = blockDistSq;
            range = Math.sqrt(blockDistSq);
        }
        Vec3 to = from.add(dir.scale(range));
        AABB box = viewer.getBoundingBox().expandTowards(dir.scale(range)).inflate(1.0, 1.0, 1.0);
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(viewer, from, to, box, EntitySelector.CAN_BE_PICKED, rangeSq);
        if (entity != null && entity.getLocation().distanceToSqr(from) < blockDistSq) {
            return inRange(entity, from, entityRange);
        }
        return inRange(block, from, blockRange);
    }

    private static HitResult inRange(HitResult hit, Vec3 from, double range) {
        Vec3 at = hit.getLocation();
        if (at.closerThan(from, range)) return hit;
        var side = net.minecraft.core.Direction.getApproximateNearest(at.x - from.x, at.y - from.y, at.z - from.z);
        return BlockHitResult.miss(at, side, net.minecraft.core.BlockPos.containing(at));
    }

    /** Direction from the player's eyes to whatever the crosshair points at. */
    public static Vec3 aim(Player player) {
        float pt = partialTick();
        Entity viewer = Minecraft.getInstance().getCameraEntity();
        HitResult hit = pick(viewer, player.blockInteractionRange(), player.entityInteractionRange(), pt);
        return hit.getLocation().subtract(player.getEyePosition()).normalize();
    }

    public static void load() {
        if (!Files.exists(CONFIG)) return;
        try {
            JsonObject json = GSON.fromJson(Files.readString(CONFIG), JsonObject.class);
            if (json.has("useOSMouse")) useOSMouse = json.get("useOSMouse").getAsBoolean();
            if (json.has("useCustomCursorLocking")) useCustomCursorLocking = json.get("useCustomCursorLocking").getAsBoolean();
            if (json.has("baseCameraSpeed")) baseCameraSpeed = json.get("baseCameraSpeed").getAsFloat();
            if (json.has("verticalPercentage")) verticalPercentage = json.get("verticalPercentage").getAsFloat();
            if (json.has("horizontalPercentage")) horizontalPercentage = json.get("horizontalPercentage").getAsFloat();
        } catch (Exception e) {
            System.err.println("[freeaim] bad config, using defaults: " + e);
        }
    }

    public static void save() {
        JsonObject json = new JsonObject();
        json.addProperty("useOSMouse", useOSMouse);
        json.addProperty("useCustomCursorLocking", useCustomCursorLocking);
        json.addProperty("baseCameraSpeed", baseCameraSpeed);
        json.addProperty("verticalPercentage", verticalPercentage);
        json.addProperty("horizontalPercentage", horizontalPercentage);
        try {
            Files.writeString(CONFIG, GSON.toJson(json));
        } catch (Exception e) {
            System.err.println("[freeaim] cannot save config: " + e);
        }
    }
}
