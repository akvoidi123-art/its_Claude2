package ru.hugs;

import net.minecraft.client.model.player.PlayerModel;

/** Arm and head poses of every animation. Angles are in radians; negative x rotation lifts an arm forward. */
public final class Poses {
    private Poses() { }

    /** smooth rise at the start and fall at the end */
    private static float envelope(float p) {
        float in = Math.min(1f, p / 0.15f), out = Math.min(1f, (1f - p) / 0.15f);
        float e = Math.max(0f, Math.min(in, out));
        return e * e * (3f - 2f * e);
    }

    public static void apply(PlayerModel m, Anim a) {
        float p = a.progress(), e = envelope(p), t = a.seconds();
        switch (a.action) {
            case Anim.PAT -> {
                if (a.actor) {
                    // right hand goes up over the other head and strokes it back and forth
                    float stroke = (float) Math.sin(t * 7.0) * 0.18f;
                    m.rightArm.xRot = -(1.95f + stroke * 0.5f) * e;
                    m.rightArm.yRot = -0.15f * e;
                    m.rightArm.zRot = 0.1f * e + stroke * 0.6f * e;
                    m.head.xRot += 0.1f * e;
                } else {
                    // lowers the head and enjoys it
                    m.head.xRot += (0.42f + (float) Math.sin(t * 7.0) * 0.04f) * e;
                    m.head.zRot += (float) Math.sin(t * 3.5) * 0.06f * e;
                }
            }
            case Anim.HUG -> {
                float squeeze = (float) (0.5 + 0.5 * Math.sin(t * 4.0)) * 0.12f;
                m.rightArm.xRot = -(1.35f + squeeze) * e;
                m.leftArm.xRot = -(1.35f + squeeze) * e;
                m.rightArm.yRot = -(0.65f + squeeze) * e;
                m.leftArm.yRot = (0.65f + squeeze) * e;
                m.head.zRot += (a.actor ? 0.16f : -0.16f) * e;
                m.head.xRot += 0.08f * e;
            }
            case Anim.HIGHFIVE -> {
                // the actor uses the right hand, the other one the left, so the hands meet
                float swing = p > 0.35f && p < 0.65f ? (float) Math.sin((p - 0.35f) / 0.3f * Math.PI) * 0.35f : 0f;
                var arm = a.actor ? m.rightArm : m.leftArm;
                arm.xRot = -(2.45f - swing) * e;
                arm.yRot = (a.actor ? -0.15f : 0.15f) * e;
                arm.zRot = 0f;
                m.head.xRot -= 0.12f * e;
            }
            default -> { }
        }
    }
}
