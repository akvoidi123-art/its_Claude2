package ru.itemlook;

import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;

/** Liquid glass drawing with smooth corners: corner textures are made for the exact size on screen. */
final class Ui {
    private Ui() { }

    private static final FontDescription FONT = new FontDescription.Resource(Identifier.fromNamespaceAndPath("itemlook", "ui"));
    private static final Map<String, Component> TEXT = new HashMap<>();
    private static final Map<String, Identifier> TEXTURES = new HashMap<>();
    /** real screen pixels per menu unit, set by the screen every frame */
    static float pixel = 3;

    static int argb(int rgb, float a) { return (Math.max(0, Math.min(255, Math.round(a * 255))) << 24) | (rgb & 0xFFFFFF); }

    /** registers a picture once; later calls return the same texture */
    static Identifier texture(String key, java.util.function.Supplier<BufferedImage> source) {
        Identifier found = TEXTURES.get(key);
        if (found != null) return found;
        BufferedImage img = source.get();
        NativeImage n = new NativeImage(img.getWidth(), img.getHeight(), false);
        for (int y = 0; y < img.getHeight(); y++)
            for (int x = 0; x < img.getWidth(); x++) n.setPixel(x, y, img.getRGB(x, y));
        Identifier id = Identifier.fromNamespaceAndPath("itemlook", "ui/" + key);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "Plushki " + key, n));
        TEXTURES.put(key, id);
        return id;
    }

    /** a white circle; ring > 0 makes only a border that many pixels wide */
    private static BufferedImage circle(int d, float ring) {
        BufferedImage img = new BufferedImage(d, d, BufferedImage.TYPE_INT_ARGB);
        double r = d / 2.0;
        for (int y = 0; y < d; y++) for (int x = 0; x < d; x++) {
            double dist = Math.hypot(x + .5 - r, y + .5 - r);
            double a = Math.max(0, Math.min(1, r - dist + .5));
            if (ring > 0) a *= Math.max(0, Math.min(1, dist - (r - ring) + .5));
            img.setRGB(x, y, ((int) (a * 255) << 24) | 0xFFFFFF);
        }
        return img;
    }

    private static BufferedImage soft() {
        BufferedImage img = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 128; y++) for (int x = 0; x < 128; x++) {
            double k = Math.max(0, 1 - Math.hypot(x - 63.5, y - 63.5) / 64);
            img.setRGB(x, y, ((int) (k * k * 255) << 24) | 0xFFFFFF);
        }
        return img;
    }

    /** a soft light */
    static void glow(GuiGraphics g, int cx, int cy, int radius, int color) {
        g.blit(RenderPipelines.GUI_TEXTURED, texture("glow", Ui::soft), cx - radius, cy - radius, 0f, 0f,
                radius * 2, radius * 2, 128, 128, 128, 128, color);
    }

    /** draws the corners of the box; from/to choose which: 0 1 are the top two, 2 3 the bottom two */
    private static void corners(GuiGraphics g, int x, int y, int w, int h, int r, int color, boolean ring, int from, int to) {
        int n = Math.max(2, Math.min(128, Math.round(r * pixel)));
        Identifier id = texture((ring ? "ring" : "disc") + n, () -> circle(n * 2, ring ? Math.max(1, pixel * .7f) : 0));
        for (int i = from; i < to; i++) {
            int cx = i % 2, cy = i / 2;
            g.blit(RenderPipelines.GUI_TEXTURED, id, x + cx * (w - r), y + cy * (h - r), (float) (cx * n), (float) (cy * n),
                    r, r, n, n, n * 2, n * 2, color);
        }
    }

    static void round(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
        r = Math.min(r, Math.min(w, h) / 2);
        if (r < 1) { g.fill(x, y, x + w, y + h, color); return; }
        corners(g, x, y, w, h, r, color, false, 0, 4);
        g.fill(x + r, y, x + w - r, y + r, color);
        g.fill(x, y + r, x + w, y + h - r, color);
        g.fill(x + r, y + h - r, x + w - r, y + h, color);
    }

    private static void outline(GuiGraphics g, int x, int y, int w, int h, int r, int top, int bottom) {
        r = Math.max(2, Math.min(r, Math.min(w, h) / 2));
        corners(g, x, y, w, h, r, top, true, 0, 2);
        corners(g, x, y, w, h, r, bottom, true, 2, 4);
        g.fill(x + r, y, x + w - r, y + 1, top);
        g.fill(x + r, y + h - 1, x + w - r, y + h, bottom);
        g.fill(x, y + r, x + 1, y + h - r, top);
        g.fill(x + w - 1, y + r, x + w, y + h - r, bottom);
    }

    static void glass(GuiGraphics g, int x, int y, int w, int h, int r, int accent, float light) {
        if (light > .01f) {
            round(g, x - 3, y - 3, w + 6, h + 6, r + 3, argb(accent, .10f * light));
            round(g, x - 1, y - 1, w + 2, h + 2, r + 1, argb(accent, .22f * light));
        }
        int body = Art.mix(0xFF221B39, 0xFF000000 | accent, Math.min(1, light) * .7);
        round(g, x, y, w, h, r, argb(body, .58f));
        // light falls from above: a fading band between the rounded ends
        g.fillGradient(x + r / 2 + 2, y + 1, x + w - r / 2 - 2, y + Math.max(3, Math.min(h / 2, 40)),
                argb(0xFFFFFF, .08f + .05f * Math.min(1, light)), argb(0xFFFFFF, 0));
        outline(g, x, y, w, h, r, argb(0xEDE4FF, .38f + .45f * Math.min(1, light)), argb(accent, .45f + .5f * Math.min(1, light)));
    }

    static Component styled(String s) {
        return TEXT.computeIfAbsent(s, k -> Component.literal(k).withStyle(st -> st.withFont(FONT)));
    }

    static int width(String s) { return Minecraft.getInstance().font.width(styled(s)); }

    static String fit(String s, int max) {
        if (width(s) <= max) return s;
        while (!s.isEmpty() && width(s + "…") > max) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    static void text(GuiGraphics g, String s, int x, int y, int color) {
        g.drawString(Minecraft.getInstance().font, styled(s), x, y - 4, color);
    }

    static void center(GuiGraphics g, String s, int cx, int cy, int color) { text(g, s, cx - width(s) / 2, cy, color); }

    /** smaller centred text, shrunk further if it still does not fit */
    static void small(GuiGraphics g, String s, int cx, int cy, int max, int color) {
        float k = Math.min(.82f, max / (float) Math.max(1, width(s)));
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().scale(k, k);
        center(g, s, 0, 0, color);
        g.pose().popMatrix();
    }

    /** pixel font, scaled: used for the big title */
    static void title(GuiGraphics g, String s, int cx, int cy, float scale, int color) {
        var font = Minecraft.getInstance().font;
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().scale(scale, scale);
        g.drawString(font, s, -font.width(s) / 2, -4, color);
        g.pose().popMatrix();
    }
}
