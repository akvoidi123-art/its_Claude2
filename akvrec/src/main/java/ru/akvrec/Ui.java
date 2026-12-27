package ru.akvrec;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** glass panels and drawn icons; all coordinates are in the current units */
final class Ui {
    private Ui() { }
    static final int[] THEMES = {0x3B4FB8, 0x7A2390, 0x1F7A5C, 0xA8487A, 0x2A2F3D};
    static final int[] ACCENTS = {0x8FD0FF, 0xFF4FD8, 0x7BE3A4, 0xFFB59E, 0xAEB8CC};
    static final int WHITE = 0xFFFFFFFF, RED = 0xFFE8455A;

    static int argb(int rgb, float a) { return (Math.round(Math.max(0, Math.min(1, a)) * 255) << 24) | (rgb & 0xFFFFFF); }
    static int theme() { return Math.floorMod(Config.theme, THEMES.length); }
    static String time(int s) { return s / 60 + ":" + String.format("%02d", s % 60); }
    static String key(int code) {
        return code <= 0 ? "-" : InputConstants.Type.KEYSYM.getOrCreate(code).getDisplayName().getString();
    }

    private static final Map<String, Identifier> CACHE = new HashMap<>();
    private interface Painter { int pixel(float x, float y); }

    /** an anti-aliased texture, painted once (3x3 samples per pixel) */
    private static Identifier baked(String key, Painter p) {
        Identifier id = CACHE.get(key);
        if (id != null) return id;
        NativeImage img = new NativeImage(96, 96, false);
        for (int y = 0; y < 96; y++) for (int x = 0; x < 96; x++) {
            int a = 0, r = 0, g = 0, b = 0;
            for (int i = 0; i < 9; i++) {
                int c = p.pixel(x + (i % 3 + 0.5f) / 3, y + (i / 3 + 0.5f) / 3), ca = c >>> 24;
                a += ca; r += ((c >> 16) & 255) * ca; g += ((c >> 8) & 255) * ca; b += (c & 255) * ca;
            }
            img.setPixel(x, y, a == 0 ? 0 : (a / 9) << 24 | (r / a) << 16 | (g / a) << 8 | (b / a));
        }
        id = Identifier.fromNamespaceAndPath("akvrec", "gen/" + key);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "akvrec " + key, img));
        CACHE.put(key, id);
        return id;
    }

    private static boolean circle(float x, float y, float cx, float cy, float r) { return (x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r; }

    private static boolean box(float x, float y, float bx, float by, float w, float h, float r) {
        if (x < bx || y < by || x > bx + w || y > by + h) return false;
        return circle(x, y, Math.max(bx + r, Math.min(x, bx + w - r)), Math.max(by + r, Math.min(y, by + h - r)), r);
    }

    private static boolean segment(float x, float y, float ax, float ay, float bx, float by, float t) {
        float dx = bx - ax, dy = by - ay;
        float k = Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy)));
        return circle(x, y, ax + dx * k, ay + dy * k, t / 2);
    }

    /** filled rounded rectangle: four corners of one disc texture and three plain fills */
    static void rr(GuiGraphics g, float x, float y, float w, float h, float radius, int c) {
        int x0 = Math.round(x), y0 = Math.round(y), x1 = Math.round(x + w), y1 = Math.round(y + h);
        int r = Math.max(0, Math.min(Math.round(radius), Math.min(x1 - x0, y1 - y0) / 2));
        if (r == 0) { g.fill(x0, y0, x1, y1, c); return; }
        Identifier d = baked("disc", (px, py) -> circle(px, py, 48, 48, 48) ? WHITE : 0);
        for (int i = 0; i < 4; i++) {
            int right = i & 1, bottom = i >> 1;
            g.blit(RenderPipelines.GUI_TEXTURED, d, right == 1 ? x1 - r : x0, bottom == 1 ? y1 - r : y0,
                    right * 48f, bottom * 48f, r, r, 48, 48, 96, 96, c);
        }
        g.fill(x0 + r, y0, x1 - r, y1, c);
        g.fill(x0, y0 + r, x0 + r, y1 - r, c);
        g.fill(x1 - r, y0 + r, x1, y1 - r, c);
    }

    /** glass: tinted body, lit edge and three drifting soft lights */
    static void glass(GuiGraphics g, int x, int y, int w, int h, int r, float alpha) {
        rr(g, x - 1, y - 1, w + 2, h + 2, r + 1, argb(0xFFFFFF, 0.35f * alpha));
        rr(g, x, y, w, h, r, argb(THEMES[theme()], 0.92f * alpha));
        Identifier spot = baked("spot", (px, py) -> {
            float k = Math.max(0, 1 - (float) Math.hypot(px - 48, py - 48) / 48);
            return argb(0xFFFFFF, k * k);
        });
        double t = System.currentTimeMillis() / 1000.0;
        int bw = w * 2 / 3, bh = h * 2 / 3;
        for (int i = 0; i < 3; i++) {
            int bx = x + (int) ((w - bw) * (0.5 + 0.45 * Math.sin(t * (0.3 + 0.1 * i) + i * 2)));
            int by = y + (int) ((h - bh) * (0.5 + 0.45 * Math.cos(t * (0.4 + 0.07 * i) + i)));
            g.blit(RenderPipelines.GUI_TEXTURED, spot, bx, by, 0f, 0f, bw, bh, 96, 96, 96, 96, argb(ACCENTS[theme()], 0.4f * alpha));
        }
    }

    static void text(GuiGraphics g, String s, int x, int y, int color) { g.drawString(Minecraft.getInstance().font, s, x, y, color, false); }
    static void center(GuiGraphics g, String s, int cx, int y, int color) { text(g, s, cx - Minecraft.getInstance().font.width(s) / 2, y, color); }

    private static int shape(int kind, float x, float y) {
        boolean on;
        if (kind == 0 || kind == 5) {
            if (kind == 5 && segment(x, y, 14, 10, 82, 86, 9)) return RED;
            on = box(x, y, 35, 8, 26, 56, 13) || y > 46 && circle(x, y, 48, 46, 30) && !circle(x, y, 48, 46, 22)
                    || box(x, y, 45, 74, 6, 14, 2) || box(x, y, 30, 86, 36, 6, 3);
        } else if (kind == 1) {
            on = (box(x, y, 34, 16, 28, 16, 5) || box(x, y, 8, 26, 80, 56, 12)) && !circle(x, y, 48, 54, 18)
                    && !circle(x, y, 76, 38, 4) || circle(x, y, 48, 54, 9);
        } else if (kind == 2 || kind == 6) {
            if (kind == 2 ? circle(x, y, 48, 48, 21) : box(x, y, 32, 32, 32, 32, 5)) return RED;
            on = circle(x, y, 48, 48, 38) && !circle(x, y, 48, 48, 31);
        } else if (kind == 3) {
            on = circle(x, y, 48, 48, 26);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4;
                on |= segment(x, y, 48, 48, 48 + 36 * (float) Math.cos(a), 48 + 36 * (float) Math.sin(a), 14);
            }
            on &= !circle(x, y, 48, 48, 12);
        } else {
            on = segment(x, y, 24, 72, 70, 26, 9) || segment(x, y, 36, 24, 72, 24, 9) || segment(x, y, 72, 24, 72, 60, 9);
        }
        return on ? WHITE : 0;
    }

    /** icons: 0 mic, 1 camera, 2 record/stop, 3 gear, 4 collapse */
    static void icon(GuiGraphics g, int kind, int x, int y, float size) {
        int k = kind == 0 && !Config.mic ? 5 : kind == 2 && Rec.on() ? 6 : kind;
        int s = Math.round(size);
        g.blit(RenderPipelines.GUI_TEXTURED, baked("icon" + k, (px, py) -> shape(k, px, py)), x, y, 0f, 0f, s, s, 96, 96, 96, 96);
    }

    static final int MINI_W = 132, MINI_H = 70;

    static void mini(GuiGraphics g, int x, int y) {
        glass(g, x, y, MINI_W, MINI_H, 10, 1);
        for (int i = 0; i < 3; i++) {
            int bx = x + 6 + i * 41;
            rr(g, bx, y + 6, 38, 28, 7, Rec.on() && i == 2 ? argb(RED, 0.55f) : argb(0xFFFFFF, 0.13f));
            icon(g, i, bx + 9, y + 10, 20);
            center(g, key(Config.keys[i]), bx + 19, y + 38, WHITE);
        }
        boolean blink = System.currentTimeMillis() % 1000 < 600;
        if (Rec.on()) rr(g, x + 14, y + 55, 7, 7, 4, blink ? RED : argb(RED, 0.3f));
        center(g, Rec.on() ? "Идёт запись " + time(Rec.seconds()) : "Запись выключена", x + MINI_W / 2 + (Rec.on() ? 5 : 0), y + 54, WHITE);
    }

    /** left edge, top edge of the mini menu on screen */
    static float miniLeft(int sw) { return 4 + Math.max(0, sw - 8 - MINI_W * Config.miniScale) * Config.miniX; }
    static float miniTop(int sh) { return 4 + Math.max(0, sh - 8 - MINI_H * Config.miniScale) * Config.miniY; }

    static void miniAt(GuiGraphics g, float left, float top, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(left, top);
        g.pose().scale(scale, scale);
        mini(g, 0, 0);
        g.pose().popMatrix();
    }

    static void hud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (Rec.shotDelay > 0) return;
        if (Config.mini && Config.collapsed && mc.screen == null)
            miniAt(g, miniLeft(g.guiWidth()), miniTop(g.guiHeight()), Config.miniScale);
        if (System.currentTimeMillis() < AkvRec.toastUntil) {
            int w = mc.font.width(AkvRec.toast) + 16;
            rr(g, (g.guiWidth() - w) / 2f, 6, w, 18, 8, 0xD0101828);
            center(g, AkvRec.toast, g.guiWidth() / 2, 11, WHITE);
        }
    }
}
