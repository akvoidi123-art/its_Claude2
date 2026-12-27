package ru.liquidmusic;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * The shimmering glass behind every panel: soft colour spots that drift (and swell with the bass) and a
 * glint that crosses the glass. The picture is small, repainted about 30 times a second and stretched.
 */
final class Glass {
    private Glass() { }

    static final String[] NAMES = {"theme_glass", "theme_neon", "theme_dark", "theme_pink"};
    static final int[] ACCENTS = {0x8FD0FF, 0xFF4FD8, 0xAEB8CC, 0xFF9CC8};
    // base colour, then four spots
    private static final int[][] COLORS = {
            {0x3B4FB8, 0x2B5CFF, 0x9A45FF, 0xFF5FA2, 0x19C6C0},
            {0x0B0618, 0xFF2BD6, 0x00E5FF, 0x7A2BFF, 0x1B5CFF},
            {0x10121A, 0x3A4260, 0x25485C, 0x453559, 0x2A2F3D},
            {0x8A3A66, 0xFF8FC0, 0xFFB59E, 0xC98CFF, 0xFF6FA8}};

    private static final int TW = 176, TH = 120;
    private static final Identifier ID = Identifier.fromNamespaceAndPath("liquid_music", "gen/glass_bg");
    private static DynamicTexture tex;
    private static long painted, lastBeat;
    private static float clock, beat;

    static int theme() { return Math.floorMod(Config.get().theme, COLORS.length); }

    private static void repaint() {
        long now = System.nanoTime();
        if (tex != null && now - painted < 33_000_000L) return;
        float dt = painted == 0 ? 0.033f : Math.min(0.1f, (now - painted) / 1e9f);
        painted = now;
        Config cfg = Config.get();
        if (cfg.live) clock += dt;
        float bass = 0;
        if (cfg.beat) {
            float[] l = AudioEngine.I.spectrum();
            bass = (l[0] + l[1]) / 2;
        }
        beat += (bass - beat) * Math.min(1, dt * (bass > beat ? 25 : 7));

        if (tex == null) {
            tex = new DynamicTexture(() -> "liquid_music glass", new NativeImage(TW, TH, false));
            Minecraft.getInstance().getTextureManager().register(ID, tex);
        }
        NativeImage img = tex.getPixels();
        int[] c = COLORS[theme()];
        float[] sx = new float[4], sy = new float[4], inv = new float[4];
        for (int i = 0; i < 4; i++) {
            double a = clock * (0.22 + 0.07 * i) + i * 1.7;
            sx[i] = (float) ((i % 2 == 0 ? 0.22 : 0.78) + 0.24 * Math.sin(a));
            sy[i] = (float) ((i < 2 ? 0.25 : 0.75) + 0.24 * Math.cos(a * 1.3));
            float r = 0.62f * (1 + 0.45f * beat);
            inv[i] = 1f / (r * r);
        }
        float glint = (clock * 0.16f) % 2.6f - 0.5f;
        for (int y = 0; y < TH; y++) {
            float v = y / (float) (TH - 1);
            for (int x = 0; x < TW; x++) {
                float u = x / (float) (TW - 1);
                float r = (c[0] >> 16) & 255, g = (c[0] >> 8) & 255, b = c[0] & 255;
                for (int i = 0; i < 4; i++) {
                    float dx = u - sx[i], dy = (v - sy[i]) * 0.72f;
                    float k = 1 - (dx * dx + dy * dy) * inv[i];
                    if (k <= 0) continue;
                    k *= k;
                    int col = c[i + 1];
                    r += (((col >> 16) & 255) - r) * k;
                    g += (((col >> 8) & 255) - g) * k;
                    b += ((col & 255) - b) * k;
                }
                float light = 0.06f * beat;
                float d = Math.abs(u + v * 0.35f - glint);
                if (d < 0.2f) light += 0.16f * (1 - d / 0.2f) * (1 - d / 0.2f);
                light += 0.14f * Math.max(0, 1 - v * 2.4f);          // the lit top edge of the glass
                r += (255 - r) * light;
                g += (255 - g) * light;
                b += (255 - b) * light;
                img.setPixel(x, y, 0xFF000000 | ((int) r << 16) | ((int) g << 8) | (int) b);
            }
        }
        tex.upload();
    }

    /** the panel background, size w x h at the origin of the current transform */
    static void panel(GuiGraphicsExtractor g, int w, int h, float a, float corner) {
        repaint();
        Config cfg = Config.get();
        float R = corner + 6, op = cfg.opacity;
        for (int i = 1; i <= 4; i++) Draw.rrect(g, -i * 2, -i * 2 + 4, w + i * 4, h + i * 4, R + i * 2, Draw.rgba(0x000000, 0.04f * a * (0.4f + op * 0.6f)));
        Draw.image(g, ID, 0, 0, w, h, R, Draw.rgba(0xFFFFFF, (0.12f + 0.84f * op) * a));
        // a little shade so that white text stays readable on bright spots
        Draw.rrect(g, 0, 0, w, h, R, Draw.rgba(0x0A0F1E, 0.04f * a), Draw.rgba(0x0A0F1E, 0.22f * a));
        Draw.outline(g, 0, 0, w, h, R, Draw.rgba(0xFFFFFF, 0.75f * a), Draw.rgba(0xFFFFFF, 0.22f * a));
        Draw.outline(g, 1, 1, w - 2, h - 2, R - 1, Draw.rgba(0xFFFFFF, 0.20f * a), Draw.rgba(0xFFFFFF, 0.05f * a));
    }
}
