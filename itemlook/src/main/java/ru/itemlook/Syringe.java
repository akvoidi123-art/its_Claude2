package ru.itemlook;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A syringe instead of drinking, first person only. The movement is the author's own Prisma3D animation:
 * syringe.txt holds the part sizes and then every part of every frame as seen by the camera.
 */
public final class Syringe {
    private Syringe() { }

    static final String[] KINDS = {"healing", "regeneration", "swiftness", "strength", "fire_resistance",
            "night_vision", "invisibility", "leaping", "water_breathing", "slow_falling", "turtle_master", "other"};
    static final String[] TITLES = {"Лечение", "Регенерация", "Скорость", "Сила", "Огнестойкость",
            "Ночное зрение", "Невидимость", "Прыгучесть", "Подводное дыхание", "Плавное падение", "Черепашья мощь", "Остальные"};
    private static final int PARTS = 7, FRAMES = 53, REST = 15;     // frame 15 = syringe held level
    private static final long DRAW_MS = 1600;
    private static final Identifier WHITE = Identifier.fromNamespaceAndPath("itemlook", "textures/white.png");

    private static float[][] box, data;
    private static long drawStart, lastSeen, lastFrame;
    private static float use, blend = 1;

    static boolean chosen(ItemStack stack) {
        if (ItemLook.get("syringe.on", 1) != 1 || !stack.is(Items.POTION)) return false;
        var contents = stack.get(DataComponents.POTION_CONTENTS);
        String id = contents == null ? "" : contents.potion().flatMap(h -> h.unwrapKey())
                .map(k -> k.identifier().getPath()).orElse("");
        id = id.replace("long_", "").replace("strong_", "");
        String kind = Arrays.asList(KINDS).contains(id) ? id : "other";
        return !Arrays.asList(ItemLook.getString("syringe.off", "").split(",")).contains(kind);
    }

    private static void load() {
        if (data != null) return;
        try (var in = Syringe.class.getResourceAsStream("/assets/itemlook/syringe.txt")) {
            var rows = new String(in.readAllBytes(), StandardCharsets.UTF_8).strip().split("\n");
            var all = new float[rows.length][];
            for (int i = 0; i < rows.length; i++) {
                var words = rows[i].strip().split(" ");
                all[i] = new float[words.length];
                for (int j = 0; j < words.length; j++) all[i][j] = Float.parseFloat(words[j]);
            }
            box = Arrays.copyOfRange(all, 0, PARTS);
            data = Arrays.copyOfRange(all, PARTS, all.length);
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    /** true when the syringe was drawn and the usual hand must not be */
    public static boolean render(AbstractClientPlayer player, float partial, InteractionHand hand, ItemStack stack,
                                 PoseStack pose, SubmitNodeCollector out, int light) {
        var mc = Minecraft.getInstance();
        if (hand == InteractionHand.OFF_HAND) return chosen(player.getMainHandItem()) && !player.isInvisible();
        if (!chosen(stack) || player.isInvisible()) return false;
        load();
        long now = System.currentTimeMillis();
        if (now - lastSeen > 150) { drawStart = now; use = 0; lastFrame = now; }
        lastSeen = now;
        float target = 0;
        if (player.isUsingItem() && player.getUsedItemHand() == hand) {
            int total = Math.max(1, player.getUseItem().getUseDuration(player));
            target = Math.min(1f, (total - player.getUseItemRemainingTicks() + partial) / total);
            use = target;
        } else use = Math.max(0, use - (now - lastFrame) / 250f);   // let go early: back to rest
        lastFrame = now;
        float draw = Math.min(1f, (now - drawStart) / (float) DRAW_MS);
        float eased = 1 - (1 - draw) * (1 - draw) * (1 - draw);
        float at = use > 0 ? 27 + use * 15 : eased * REST;
        float in = use > 0 ? Math.min(1f, use / .2f) : 0;
        float w = in * in * (3 - 2 * in);
        blend = use > 0 ? w : 1;
        // breathing, a dip while taking it out, a tremble while injecting
        float shake = use > .45f ? (float) Math.sin(now / 35.0) * .004f : 0;
        pose.pushPose();
        pose.translate((float) Math.sin(now / 830.0) * .006f + shake,
                -.14f + (float) Math.sin(now / 520.0) * .01f - (1 - eased) * .3f, -.08f);

        var skin = player.getSkin();
        Identifier texture = skin.body().texturePath();
        boolean slim = skin.model() == PlayerModelType.SLIM;
        var contents = stack.get(DataComponents.POTION_CONTENTS);
        int liquid = 0xFF000000 | (contents == null ? 0x385DC6 : contents.getColor());
        var arms = RenderTypes.entityCutoutNoCull(texture);
        out.submitCustomGeometry(pose, arms, (p, v) -> {
            arm(p, v, at, 0, 40, 16, slim, 0, light);
            arm(p, v, at, 0, 40, 32, slim, .015f, light);     // sleeve layer
        });
        if (use > 0) {    // the other arm comes in from below, farther away
            pose.pushPose();
            pose.translate(-.1f, -.2f - (1 - w) * .5f, -.18f);
            out.submitCustomGeometry(pose, arms, (p, v) -> {
                arm(p, v, at, 1, 32, 48, slim, 0, light);
                arm(p, v, at, 1, 48, 48, slim, .015f, light);
            });
            pose.popPose();
        }
        out.submitCustomGeometry(pose, RenderTypes.entityCutoutNoCull(WHITE), (p, v) -> {
            // plunger rod, needle, barrel with the potion, plunger neck and cap
            int[] colors = {0xFFE8EEF2, 0xFFB8C2CC, liquid, 0xFFAAB4BE, 0xFFF4F6F8};
            for (int part = 2; part < PARTS; part++) solid(p, v, at, part, colors[part - 2], light);
        });
        pose.popPose();
        return true;
    }

    /** corner number n of a part (bit 0 = x, 1 = y, 2 = z), placed as in the current frame */
    private static float[] corner(float at, int part, int n, float grow) {
        float[] now = cornerAt(at, part, n, grow);
        float mix = blend;    // the geometry is built right after submit, in the same frame
        if (mix >= 1) return now;
        float[] rest = cornerAt(REST, part, n, grow);
        for (int k = 0; k < 3; k++) now[k] = rest[k] + (now[k] - rest[k]) * mix;
        return now;
    }

    private static float[] cornerAt(float at, int part, int n, float grow) {
        float[] b = box[part];
        float x = (n & 1) == 0 ? b[0] - grow : b[3] + grow;
        float y = (n & 2) == 0 ? b[1] - grow : b[4] + grow;
        float z = (n & 4) == 0 ? b[2] - grow : b[5] + grow;
        int i = Math.min(FRAMES - 2, (int) at);
        float f = Math.min(1f, at - i);
        float[] a = data[i * PARTS + part], c = data[(i + 1) * PARTS + part], r = new float[3];
        for (int k = 0; k < 3; k++) {
            int o = k * 4;
            float one = a[o] * x + a[o + 1] * y + a[o + 2] * z + a[o + 3];
            float two = c[o] * x + c[o + 1] * y + c[o + 2] * z + c[o + 3];
            r[k] = one + (two - one) * f;
        }
        return r;
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer v, float[][] q, float[] uv, int color, int light) {
        float ax = q[1][0] - q[0][0], ay = q[1][1] - q[0][1], az = q[1][2] - q[0][2];
        float bx = q[3][0] - q[0][0], by = q[3][1] - q[0][1], bz = q[3][2] - q[0][2];
        float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-9f) return;
        float side = nx * q[0][0] + ny * q[0][1] + nz * q[0][2] > 0 ? -1 / len : 1 / len;   // towards the eye
        for (int i = 0; i < 4; i++)
            v.addVertex(pose, q[i][0], q[i][1], q[i][2]).setColor(color)
                    .setUv(uv[i == 0 || i == 3 ? 0 : 2], uv[i < 2 ? 1 : 3])
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx * side, ny * side, nz * side);
    }

    private static final int[][] FACES = {{0, 1, 3, 2}, {4, 5, 7, 6}, {0, 1, 5, 4}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 3, 7, 5}};

    private static void solid(PoseStack.Pose pose, VertexConsumer v, float at, int part, int color, int light) {
        for (int[] face : FACES) {
            float[][] q = new float[4][];
            for (int i = 0; i < 4; i++) q[i] = corner(at, part, face[i], 0);
            quad(pose, v, q, new float[]{0, 0, 1, 1}, color, light);
        }
    }

    /** an arm of the player's own skin; the hand is at the +z end of the box */
    private static void arm(PoseStack.Pose pose, VertexConsumer v, float at, int part, int u, int w, boolean slim,
                            float grow, int light) {
        int wide = slim ? 3 : 4;
        // the four long sides: corner pairs at the shoulder, strip start and width in the skin
        int[][] sides = {{0, 2, 0, 4}, {2, 3, 4, wide}, {3, 1, 4 + wide, 4}, {1, 0, 8 + wide, wide}};
        for (int[] s : sides) {
            float[][] q = {corner(at, part, s[0], grow), corner(at, part, s[1], grow),
                    corner(at, part, s[1] + 4, grow), corner(at, part, s[0] + 4, grow)};
            quad(pose, v, q, uv(u + s[2], w + 4, s[3], 12), -1, light);
        }
        int[][] ends = {{0, 1, 3, 2, 4}, {4, 5, 7, 6, 4 + wide}};    // shoulder, hand
        for (int[] e : ends) {
            float[][] q = {corner(at, part, e[0], grow), corner(at, part, e[1], grow),
                    corner(at, part, e[2], grow), corner(at, part, e[3], grow)};
            quad(pose, v, q, uv(u + e[4], w, wide, 4), -1, light);
        }
    }

    private static float[] uv(int x, int y, int w, int h) {
        return new float[]{x / 64f, y / 64f, (x + w) / 64f, (y + h) / 64f};
    }
}
