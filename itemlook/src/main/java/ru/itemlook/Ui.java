package ru.itemlook;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;

/** Liquid glass drawing: rounded translucent panels with a highlight and a soft glow. */
final class Ui {
    private Ui() { }

    private static final FontDescription FONT = new FontDescription.Resource(Identifier.fromNamespaceAndPath("itemlook", "ui"));
    private static final Map<String, Component> TEXT = new HashMap<>();

    static int argb(int rgb, float a) { return (Math.max(0, Math.min(255, Math.round(a * 255))) << 24) | (rgb & 0xFFFFFF); }

    private static int inset(int row, int h, int r) {
        int d = Math.min(row, h - 1 - row);
        if (d >= r) return 0;
        double k = r - d - .5;
        return (int) Math.round(r - Math.sqrt(r * r - k * k));
    }

    static void round(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
        r = Math.min(r, Math.min(w, h) / 2);
        for (int i = 0; i < r; i++) {
            int in = inset(i, h, r);
            g.fill(x + in, y + i, x + w - in, y + i + 1, color);
            g.fill(x + in, y + h - 1 - i, x + w - in, y + h - i, color);
        }
        g.fill(x, y + r, x + w, y + h - r, color);
    }

    private static void outline(GuiGraphics g, int x, int y, int w, int h, int r, int top, int bottom) {
        r = Math.min(r, Math.min(w, h) / 2);
        for (int i = 0; i < h; i++) {
            int in = inset(i, h, r);
            int color = i < h / 2 ? top : bottom;
            if (i == 0 || i == h - 1) g.fill(x + in, y + i, x + w - in, y + i + 1, color);
            else {
                int next = i < h / 2 ? inset(i - 1, h, r) : inset(i + 1, h, r);
                int run = Math.max(1, next - in);
                g.fill(x + in, y + i, x + in + run, y + i + 1, color);
                g.fill(x + w - in - run, y + i, x + w - in, y + i + 1, color);
            }
        }
    }

    static void glass(GuiGraphics g, int x, int y, int w, int h, int r, int accent, boolean active) {
        if (active) {
            round(g, x - 2, y - 2, w + 4, h + 4, r + 2, argb(accent, .18f));
            round(g, x - 1, y - 1, w + 2, h + 2, r + 1, argb(accent, .30f));
        }
        round(g, x, y, w, h, r, active ? argb(accent, .42f) : argb(0x241D3C, .62f));
        // light falls from above
        round(g, x + 2, y + 1, w - 4, Math.max(2, h * 2 / 5), Math.max(1, r - 2), argb(0xFFFFFF, .07f));
        outline(g, x, y, w, h, r, argb(active ? 0xF4E9FF : 0xD9CCFF, active ? .85f : .40f), argb(accent, active ? .95f : .45f));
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
