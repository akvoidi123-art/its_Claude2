package ru.voicetext;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Keeps the phrases that are on screen and creates new ones in random spots in front of the player. */
public final class SubtitleManager {
    private static final List<Subtitle> ACTIVE = new ArrayList<>();
    private static final Random RND = new Random();

    private SubtitleManager() { }

    static Identifier fontId(Config.FontChoice c) {
        return switch (c) {
            case NUNITO -> Identifier.fromNamespaceAndPath("voicetext", "nunito");
            case COMFORTAA -> Identifier.fromNamespaceAndPath("voicetext", "comfortaa");
            case MINECRAFT -> null;
        };
    }

    /** Shows a phrase in front of the player. Safe to call from the client thread only. */
    public static void say(String text) { say(text, false); }

    /** an answer of the AI assistant: other colour, stays longer */
    public static void sayAi(String text) { say(text, true); }

    private static void say(String text, boolean ai) {
        Config cfg = Config.get();
        Minecraft mc = Minecraft.getInstance();
        if (!cfg.enabled || text == null || text.isBlank() || mc.level == null) return;
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 pos = cam.position();
        Vector3fc fwd = cam.forwardVector();
        Vector3fc left = cam.leftVector();
        Vector3fc up = cam.upVector();

        Vec3 best = null;
        double bestScore = -1;
        for (int i = 0; i < 8; i++) {                       // pick the free-est of a few random spots
            double d = 2.6 + RND.nextDouble() * 2.2;
            double l = (RND.nextDouble() * 2 - 1) * 2.4;
            double u = (RND.nextDouble() * 2 - 1) * 1.0 + 0.1;
            Vec3 c = new Vec3(
                    pos.x + fwd.x() * d + left.x() * l + up.x() * u,
                    pos.y + fwd.y() * d + left.y() * l + up.y() * u,
                    pos.z + fwd.z() * d + left.z() * l + up.z() * u);
            double score = 1e9;
            for (Subtitle s : ACTIVE) score = Math.min(score, s.anchor.distanceToSqr(c));
            if (score > bestScore) { bestScore = score; best = c; }
        }
        Subtitle sub = new Subtitle(text, best, cfg, SubtitleManager::fontId);
        if (ai) sub.ai(cfg.aiColor.rgb, (long) Math.max(9000, text.length() * 95L));
        ACTIVE.add(sub);
        while (ACTIVE.size() > cfg.maxActive) ACTIVE.remove(0);
    }

    public static void clear() { ACTIVE.clear(); }

    static void render(MultiBufferSource buffers) {
        if (ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        Camera cam = mc.gameRenderer.getMainCamera();
        long now = System.currentTimeMillis();
        ACTIVE.removeIf(s -> s.expired(now));
        Config cfg = Config.get();
        for (Subtitle s : ACTIVE) s.render(cfg, cam.position(), cam.rotation(), buffers, now);
    }
}
