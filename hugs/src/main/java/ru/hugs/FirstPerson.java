package ru.hugs;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.entity.player.PlayerModelPart;

/**
 * Own hands in first person during an animation. The arm positions below were calculated so that the hand ends up
 * where it should be on screen: pose = {x, y, z, rotX, rotY, rotZ} for the right arm; the left arm is its mirror.
 */
public final class FirstPerson {
    private FirstPerson() { }

    private static final float[] VANILLA = {0.64f, -0.6f, -0.72f, 0f, 0f, 0f};
    private static final float[] PAT = {0.377f, -0.436f, -0.731f, 10.5f, 57.0f, 8.0f};
    private static final float[] HUG = {0.421f, -0.559f, -0.672f, 6.2f, 56.4f, 6.8f};
    private static final float[] FIVE = {0.414f, -0.168f, -0.758f, 22.1f, 53.1f, 11.5f};
    private static final float[] FIVE_SLAP = {0.402f, -0.137f, -0.892f, 16.7f, 46.6f, 10.4f};

    private static float envelope(float p) {
        float e = Math.max(0f, Math.min(Math.min(1f, p / 0.15f), Math.min(1f, (1f - p) / 0.15f)));
        return e * e * (3f - 2f * e);
    }

    private static float[] mix(float[] target, float e) {
        float[] r = new float[6];
        for (int i = 0; i < 6; i++) r[i] = VANILLA[i] + (target[i] - VANILLA[i]) * e;
        return r;
    }

    /** draws the hands of the running animation */
    public static void render(Anim a, AbstractClientPlayer player, PoseStack ps, SubmitNodeCollector c, int light) {
        float p = a.progress(), e = envelope(p), t = a.seconds();
        switch (a.action) {
            case Anim.PAT -> {
                float[] m = mix(PAT, e);
                m[4] += (float) Math.sin(t * 7.0) * 7f * e;                  // strokes left and right
                m[3] += (float) Math.sin(t * 3.5) * 2f * e;
                arm(ps, c, light, player, true, m);
            }
            case Anim.HUG -> {
                float[] m = mix(HUG, e);
                float sq = (float) (0.5 + 0.5 * Math.sin(t * 4.0)) * 5f * e;  // squeeze
                float[] r = m.clone();
                r[4] += sq;
                arm(ps, c, light, player, true, r);
                float[] l = m.clone();
                l[4] += sq;
                arm(ps, c, light, player, false, l);
            }
            case Anim.HIGHFIVE -> {
                float s = p > 0.4f && p < 0.6f ? (float) Math.sin((p - 0.4f) / 0.2f * Math.PI) : 0f;
                float[] base = mix(FIVE, e);
                float[] slap = mix(FIVE_SLAP, e);
                float[] m = new float[6];
                for (int i = 0; i < 6; i++) m[i] = base[i] + (slap[i] - base[i]) * s;
                arm(ps, c, light, player, true, m);
            }
            default -> { }
        }
    }

    /** same transform chain as the vanilla first-person arm, with our own start pose; the left arm is mirrored */
    private static void arm(PoseStack ps, SubmitNodeCollector c, int light, AbstractClientPlayer player, boolean right, float[] m) {
        float inv = right ? 1f : -1f;
        ps.pushPose();
        ps.translate(inv * m[0], m[1], m[2]);
        ps.mulPose(Axis.YP.rotationDegrees(inv * 45.0f));
        ps.mulPose(Axis.XP.rotationDegrees(m[3]));
        ps.mulPose(Axis.YP.rotationDegrees(inv * m[4]));
        ps.mulPose(Axis.ZP.rotationDegrees(inv * m[5]));
        ps.translate(inv * -1.0f, 3.6f, 3.5f);
        ps.mulPose(Axis.ZP.rotationDegrees(inv * 120.0f));
        ps.mulPose(Axis.XP.rotationDegrees(200.0f));
        ps.mulPose(Axis.YP.rotationDegrees(inv * -135.0f));
        ps.translate(inv * 5.6f, 0.0f, 0.0f);
        var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getPlayerRenderer(player);
        var skin = player.getSkin().body().texturePath();
        if (right) renderer.renderRightHand(ps, c, light, skin, player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE));
        else renderer.renderLeftHand(ps, c, light, skin, player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE));
        ps.popPose();
    }
}
