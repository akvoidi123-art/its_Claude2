package ru.liquidmusic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Drawing helpers: anti-aliased rounded rectangles, glass panels and the little icons (all made of rectangles). */
final class Draw {
    private Draw() { }

    /** screen pixels per unit of the current transform; shapes are drawn at this resolution */
    static float K = 1;
    private static int pen = 1;            // thickness of thin lines, in screen pixels

    private interface Shape { void draw(float k); }

    private static void hi(GuiGraphicsExtractor g, Shape sh) {
        float k = K;
        if (k <= 1.01f) { sh.draw(1); return; }
        int oldPen = pen;
        K = 1;
        pen = Math.max(1, Math.round(k * 0.7f));
        g.pose().pushMatrix();
        g.pose().scale(1f / k, 1f / k);
        sh.draw(k);
        g.pose().popMatrix();
        K = k;
        pen = oldPen;
    }

    static float clamp(float v, float a, float b) { return v < a ? a : Math.min(v, b); }

    static Font font() { return Minecraft.getInstance().font; }

    /** colour with its alpha multiplied */
    static int mul(int argb, float m) {
        int a = Math.round(((argb >>> 24) & 255) * clamp(m, 0, 1));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    static int rgba(int rgb, float a) {
        return (Math.round(clamp(a, 0, 1) * 255) << 24) | (rgb & 0xFFFFFF);
    }

    static int lerp(int c0, int c1, float t) {
        t = clamp(t, 0, 1);
        int a = Math.round(((c0 >>> 24) & 255) * (1 - t) + ((c1 >>> 24) & 255) * t);
        int r = Math.round(((c0 >> 16) & 255) * (1 - t) + ((c1 >> 16) & 255) * t);
        int g = Math.round(((c0 >> 8) & 255) * (1 - t) + ((c1 >> 8) & 255) * t);
        int b = Math.round((c0 & 255) * (1 - t) + (c1 & 255) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** how far in from the left edge the shape starts on a row of a rounded corner */
    private static float inset(float r, int row) {
        float dy = r - row - 0.5f;
        if (dy <= 0) return 0;
        return r - (float) Math.sqrt(Math.max(0, r * r - dy * dy));
    }

    /** filled rounded rectangle with a vertical gradient from c0 (top) to c1 (bottom) */
    static void rrect(GuiGraphicsExtractor g, float fx, float fy, float fw, float fh, float fr, int c0, int c1) {
        hi(g, k -> rrectRaw(g, fx * k, fy * k, fw * k, fh * k, fr * k, c0, c1));
    }

    private static void rrectRaw(GuiGraphicsExtractor g, float fx, float fy, float fw, float fh, float fr, int c0, int c1) {
        int x0 = Math.round(fx), y0 = Math.round(fy), x1 = Math.round(fx + fw), y1 = Math.round(fy + fh);
        int w = x1 - x0, h = y1 - y0;
        if (w <= 0 || h <= 0 || ((c0 >>> 24) == 0 && (c1 >>> 24) == 0)) return;
        float r = Math.min(fr, Math.min(w, h) / 2f);
        int ri = (int) Math.ceil(r);
        for (int row = 0; row < Math.min(ri, h); row++) {
            cornerRow(g, x0, y0, x1, y1, w, h, r, row, c0, c1);
            if (h - 1 - row != row) cornerRow(g, x0, y0, x1, y1, w, h, r, h - 1 - row, c0, c1);
        }
        int top = ri, bot = h - ri;
        if (bot > top) {
            if (c0 == c1) g.fill(x0, y0 + top, x1, y0 + bot, c0);
            else g.fillGradient(x0, y0 + top, x1, y0 + bot, lerp(c0, c1, (top + 0.5f) / h), lerp(c0, c1, (bot + 0.5f) / h));
        }
    }

    static void rrect(GuiGraphicsExtractor g, float x, float y, float w, float h, float r, int c) {
        rrect(g, x, y, w, h, r, c, c);
    }

    private static void cornerRow(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int w, int h, float r, int row, int c0, int c1) {
        int col = c0 == c1 ? c0 : lerp(c0, c1, (row + 0.5f) / h);
        int cr = Math.min(row, h - 1 - row);
        float in = inset(r, cr);
        int fl = (int) Math.floor(in);
        int start = fl;
        float frac = in - fl;
        if (frac > 0.02f && fl + 1 < w / 2f) {
            int pc = mul(col, 1 - frac);
            g.fill(x0 + fl, y0 + row, x0 + fl + 1, y0 + row + 1, pc);
            g.fill(x1 - fl - 1, y0 + row, x1 - fl, y0 + row + 1, pc);
            start = fl + 1;
        }
        if (x0 + start < x1 - start) g.fill(x0 + start, y0 + row, x1 - start, y0 + row + 1, col);
    }

    /** 1px outline of a rounded rectangle, gradient from c0 (top) to c1 (bottom) */
    static void outline(GuiGraphicsExtractor g, float fx, float fy, float fw, float fh, float fr, int c0, int c1) {
        hi(g, k -> outlineRaw(g, fx * k, fy * k, fw * k, fh * k, fr * k, c0, c1));
    }

    private static void outlineRaw(GuiGraphicsExtractor g, float fx, float fy, float fw, float fh, float fr, int c0, int c1) {
        for (int i = 0; i < pen; i++) outlineOne(g, fx + i, fy + i, fw - 2 * i, fh - 2 * i, Math.max(1, fr - i), c0, c1);
    }

    private static void outlineOne(GuiGraphicsExtractor g, float fx, float fy, float fw, float fh, float fr, int c0, int c1) {
        int x0 = Math.round(fx), y0 = Math.round(fy), x1 = Math.round(fx + fw), y1 = Math.round(fy + fh);
        int w = x1 - x0, h = y1 - y0;
        if (w <= 2 || h <= 2) return;
        float r = Math.min(fr, Math.min(w, h) / 2f);
        int ri = (int) Math.ceil(r);
        for (int i = 0; i < ri; i++) {
            int a = Math.round(inset(r, i));
            for (int side = 0; side < 2; side++) {
                int row = side == 0 ? i : h - 1 - i;
                int col = lerp(c0, c1, (row + 0.5f) / h);
                if (i == 0) {
                    g.fill(x0 + a, y0 + row, x1 - a, y0 + row + 1, col);
                } else {
                    int b = Math.max(a + 1, Math.round(1 + inset(Math.max(0, r - 1), i - 1)));
                    b = Math.min(b, w / 2);
                    g.fill(x0 + a, y0 + row, x0 + b, y0 + row + 1, col);
                    g.fill(x1 - b, y0 + row, x1 - a, y0 + row + 1, col);
                }
            }
        }
        if (h - 2 * ri > 0) {
            int ca = lerp(c0, c1, (float) ri / h), cb = lerp(c0, c1, (float) (h - ri) / h);
            g.fillGradient(x0, y0 + ri, x0 + 1, y1 - ri, ca, cb);
            g.fillGradient(x1 - 1, y0 + ri, x1, y1 - ri, ca, cb);
        }
    }

    // ---------------------------------------------------------------- text

    private static final FontDescription UI_FONT = new FontDescription.Resource(Identifier.fromNamespaceAndPath("liquid_music", "ui"));

    private static Component styled(String s) {
        return Component.literal(s).withStyle(st -> st.withFont(UI_FONT));
    }

    static void text(GuiGraphicsExtractor g, String s, float x, float y, int argb) {
        if ((argb >>> 24) < 4) return;
        g.text(font(), styled(s), Math.round(x), Math.round(y), argb, false);
    }

    static int width(String s) { return font().width(styled(s)); }

    static void textCentered(GuiGraphicsExtractor g, String s, float cx, float y, int argb) {
        text(g, s, cx - width(s) / 2f, y, argb);
    }

    static void textRight(GuiGraphicsExtractor g, String s, float rx, float y, int argb) {
        text(g, s, rx - width(s), y, argb);
    }

    static String ellipsize(String s, float maxW) {
        if (width(s) <= maxW) return s;
        String dots = "...";
        int n = s.length();
        while (n > 1 && width(s.substring(0, n)) + width(dots) > maxW) n--;
        return s.substring(0, n) + dots;
    }

    // ---------------------------------------------------------------- icons (cx, cy is the centre, s the size)

    static void tri(GuiGraphicsExtractor g, float x, float cy, float w, float h, boolean right, int col) {
        int hh = Math.max(2, Math.round(h));
        int y0 = Math.round(cy - hh / 2f);
        for (int i = 0; i < hh; i++) {
            float t = 1f - Math.abs((i + 0.5f) - hh / 2f) / (hh / 2f);
            int len = Math.max(1, Math.round(w * t));
            int xs = Math.round(x);
            if (right) g.fill(xs, y0 + i, xs + len, y0 + i + 1, col);
            else g.fill(Math.round(x + w) - len, y0 + i, Math.round(x + w), y0 + i + 1, col);
        }
    }

    static void play(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        hi(g, k -> playRaw(g, cx * k, cy * k, s * k, col));
    }

    private static void playRaw(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        tri(g, cx - s * 0.32f, cy, s * 0.8f, s, true, col);
    }

    static void pause(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        hi(g, k -> pauseRaw(g, cx * k, cy * k, s * k, col));
    }

    private static void pauseRaw(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        float bw = Math.max(2, s * 0.28f), h = s * 0.95f, gap = Math.max(2, s * 0.22f);
        rrect(g, cx - gap / 2f - bw, cy - h / 2f, bw, h, bw / 2f, col);
        rrect(g, cx + gap / 2f, cy - h / 2f, bw, h, bw / 2f, col);
    }

    static void next(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        hi(g, k -> nextRaw(g, cx * k, cy * k, s * k, col));
    }

    private static void nextRaw(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        tri(g, cx - s * 0.46f, cy, s * 0.7f, s * 0.9f, true, col);
        g.fill(Math.round(cx + s * 0.28f), Math.round(cy - s * 0.45f), Math.round(cx + s * 0.28f) + Math.max(2, Math.round(s * 0.18f)), Math.round(cy + s * 0.45f), col);
    }

    static void prev(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        hi(g, k -> prevRaw(g, cx * k, cy * k, s * k, col));
    }

    private static void prevRaw(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        tri(g, cx - s * 0.24f, cy, s * 0.7f, s * 0.9f, false, col);
        int bw = Math.max(2, Math.round(s * 0.18f));
        g.fill(Math.round(cx - s * 0.28f) - bw, Math.round(cy - s * 0.45f), Math.round(cx - s * 0.28f), Math.round(cy + s * 0.45f), col);
    }

    static void gear(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        hi(g, k -> gearRaw(g, cx * k, cy * k, s * k, col));
    }

    private static void gearRaw(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        float R = s * 0.34f, r = s * 0.16f;
        int icx = Math.round(cx), icy = Math.round(cy);
        int ri = (int) Math.ceil(R);
        for (int dy = -ri; dy <= ri; dy++) {
            float yy = dy + 0.5f;
            if (Math.abs(yy) > R) continue;
            int ox = Math.round((float) Math.sqrt(R * R - yy * yy));
            int ix = Math.abs(yy) < r ? Math.round((float) Math.sqrt(r * r - yy * yy)) : 0;
            if (ix == 0) g.fill(icx - ox, icy + dy, icx + ox, icy + dy + 1, col);
            else {
                g.fill(icx - ox, icy + dy, icx - ix, icy + dy + 1, col);
                g.fill(icx + ix, icy + dy, icx + ox, icy + dy + 1, col);
            }
        }
        int t = Math.max(2, Math.round(s * 0.2f));
        float d = R + s * 0.08f;
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4;
            int tx = icx + (int) Math.round(Math.cos(a) * d) - t / 2, ty = icy + (int) Math.round(Math.sin(a) * d) - t / 2;
            g.fill(tx, ty, tx + t, ty + t, col);
        }
    }

    static void grid(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        hi(g, k -> gridRaw(g, cx * k, cy * k, s * k, col));
    }

    private static void gridRaw(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        float q = s * 0.4f, gap = s * 0.12f;
        for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++)
            rrect(g, cx - q - gap / 2f + j * (q + gap), cy - q - gap / 2f + i * (q + gap), q, q, Math.max(1, q * 0.28f), col);
    }

    static void list(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        hi(g, k -> listRaw(g, cx * k, cy * k, s * k, col));
    }

    private static void listRaw(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        float h = Math.max(2, s * 0.16f), w = s * 0.9f;
        for (int i = -1; i <= 1; i++) rrect(g, cx - w / 2f, cy + i * s * 0.3f - h / 2f, w, h, h / 2f, col);
    }

    static void playlist(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        hi(g, k -> playlistRaw(g, cx * k, cy * k, s * k, col));
    }

    private static void playlistRaw(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        float h = Math.max(2, s * 0.15f);
        for (int i = -1; i <= 1; i++) rrect(g, cx - s * 0.46f, cy + i * s * 0.3f - h / 2f, s * (i == 1 ? 0.4f : 0.7f), h, h / 2f, col);
        float d = s * 0.3f;
        rrect(g, cx + s * 0.14f, cy + s * 0.3f - d / 2f, d, d, d / 2f, col);
        g.fill(Math.round(cx + s * 0.14f + d - 2), Math.round(cy - s * 0.05f), Math.round(cx + s * 0.14f + d), Math.round(cy + s * 0.3f), col);
    }

    static void plus(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        hi(g, k -> plusRaw(g, cx * k, cy * k, s * k, col));
    }

    private static void plusRaw(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        float t = Math.max(2, s * 0.17f);
        rrect(g, cx - s * 0.4f, cy - t / 2f, s * 0.8f, t, t / 2f, col);
        rrect(g, cx - t / 2f, cy - s * 0.4f, t, s * 0.8f, t / 2f, col);
    }

    static void line(GuiGraphicsExtractor g, float x0, float y0, float x1, float y1, int col) {
        hi(g, k -> lineRaw(g, x0 * k, y0 * k, x1 * k, y1 * k, col));
    }

    private static void lineRaw(GuiGraphicsExtractor g, float x0, float y0, float x1, float y1, int col) {
        int n = (int) Math.ceil(Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
        for (int i = 0; i <= n; i++) {
            float t = n == 0 ? 0 : (float) i / n;
            int x = Math.round(x0 + (x1 - x0) * t), y = Math.round(y0 + (y1 - y0) * t);
            g.fill(x, y, x + pen, y + pen, col);
        }
    }

    static void cross(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        hi(g, k -> crossRaw(g, cx * k, cy * k, s * k, col));
    }

    private static void crossRaw(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        line(g, cx - s * 0.3f, cy - s * 0.3f, cx + s * 0.3f, cy + s * 0.3f, col);
        line(g, cx - s * 0.3f, cy + s * 0.3f, cx + s * 0.3f, cy - s * 0.3f, col);
        line(g, cx - s * 0.3f + 1, cy - s * 0.3f, cx + s * 0.3f + 1, cy + s * 0.3f, col);
        line(g, cx - s * 0.3f + 1, cy + s * 0.3f, cx + s * 0.3f + 1, cy - s * 0.3f, col);
    }

    static void back(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        hi(g, k -> backRaw(g, cx * k, cy * k, s * k, col));
    }

    private static void backRaw(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        for (int k = 0; k < 2; k++) {
            line(g, cx + s * 0.18f + k, cy - s * 0.34f, cx - s * 0.2f + k, cy, col);
            line(g, cx - s * 0.2f + k, cy, cx + s * 0.18f + k, cy + s * 0.34f, col);
        }
    }

    static void shuffle(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        hi(g, k -> shuffleRaw(g, cx * k, cy * k, s * k, col));
    }

    private static void shuffleRaw(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        line(g, cx - s * 0.42f, cy - s * 0.25f, cx + s * 0.3f, cy + s * 0.25f, col);
        line(g, cx - s * 0.42f, cy + s * 0.25f, cx + s * 0.3f, cy - s * 0.25f, col);
        tri(g, cx + s * 0.22f, cy + s * 0.25f, s * 0.24f, s * 0.3f, true, col);
        tri(g, cx + s * 0.22f, cy - s * 0.25f, s * 0.24f, s * 0.3f, true, col);
    }

    static void repeat(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        hi(g, k -> repeatRaw(g, cx * k, cy * k, s * k, col));
    }

    private static void repeatRaw(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        float w = s * 0.86f, h = s * 0.56f, t = pen;
        g.fill(Math.round(cx - w / 2), Math.round(cy - h / 2), Math.round(cx + w / 2 - s * 0.2f), Math.round(cy - h / 2 + t), col);
        g.fill(Math.round(cx - w / 2), Math.round(cy + h / 2 - t), Math.round(cx + w / 2), Math.round(cy + h / 2), col);
        g.fill(Math.round(cx - w / 2), Math.round(cy - h / 2), Math.round(cx - w / 2 + t), Math.round(cy + h / 2), col);
        g.fill(Math.round(cx + w / 2 - t), Math.round(cy - h / 2 + s * 0.2f), Math.round(cx + w / 2), Math.round(cy + h / 2), col);
        tri(g, cx + w / 2 - s * 0.32f, cy - h / 2 + s * 0.02f, s * 0.26f, s * 0.34f, true, col);
    }

    static void mic(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        hi(g, k -> micRaw(g, cx * k, cy * k, s * k, col));
    }

    private static void micRaw(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        float bw = s * 0.32f, bh = s * 0.52f;
        rrect(g, cx - bw / 2, cy - s * 0.46f, bw, bh, bw / 2, col);
        int y = Math.round(cy + s * 0.12f);
        g.fill(Math.round(cx - s * 0.3f), Math.round(cy - s * 0.08f), Math.round(cx - s * 0.3f) + pen, y, col);
        g.fill(Math.round(cx + s * 0.3f) - pen, Math.round(cy - s * 0.08f), Math.round(cx + s * 0.3f), y, col);
        g.fill(Math.round(cx - s * 0.3f), y, Math.round(cx + s * 0.3f), y + pen, col);
        g.fill(Math.round(cx) , y, Math.round(cx) + pen, Math.round(cy + s * 0.4f), col);
        g.fill(Math.round(cx - s * 0.2f), Math.round(cy + s * 0.4f), Math.round(cx + s * 0.2f), Math.round(cy + s * 0.4f) + pen, col);
    }

    static void heart(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        hi(g, k -> heartRaw(g, cx * k, cy * k, s * k, col));
    }

    private static void heartRaw(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        int n = Math.max(6, Math.round(s));
        float half = n / 2f;
        int x0 = Math.round(cx - half), y0 = Math.round(cy - half);
        for (int py = 0; py < n; py++) {
            int start = -1;
            for (int px = 0; px <= n; px++) {
                boolean in = false;
                if (px < n) {
                    float nx = ((px + 0.5f) - half) / half * 1.15f;
                    float ny = -((py + 0.5f) - half * 1.05f) / half * 1.15f;
                    float a = nx * nx + ny * ny - 1;
                    in = a * a * a - nx * nx * ny * ny * ny <= 0;
                }
                if (in && start < 0) start = px;
                if (!in && start >= 0) { g.fill(x0 + start, y0 + py, x0 + px, y0 + py + 1, col); start = -1; }
            }
        }
    }

    /** the liquid glass panel background, size w x h at the origin of the current transform */
    static void glassPanel(GuiGraphicsExtractor g, int w, int h, float a, float op, float corner, int accent, float time) {
        float R = corner + 6;
        for (int i = 1; i <= 4; i++) rrect(g, -i * 2, -i * 2 + 4, w + i * 4, h + i * 4, R + i * 2, rgba(0x000000, 0.045f * a));
        rrect(g, 0, 0, w, h, R, rgba(0x2C3E63, (0.30f + 0.40f * op) * a), rgba(0x0F1626, (0.38f + 0.50f * op) * a));
        rrect(g, 0, 0, w, h * 0.5f, R, rgba(0xFFFFFF, 0.17f * a), rgba(0xFFFFFF, 0f));
        rrect(g, 0, h * 0.68f, w, h * 0.32f, R, rgba(accent, 0f), rgba(accent, 0.12f * a));
        outline(g, 0, 0, w, h, R, rgba(0xFFFFFF, 0.6f * a), rgba(0xFFFFFF, 0.14f * a));
        outline(g, 1, 1, w - 2, h - 2, R - 1, rgba(0xFFFFFF, 0.10f * a), rgba(0xFFFFFF, 0.02f * a));
        float gx = R + ((time * 40f) % (w * 1.6f)) - w * 0.3f;
        float x0 = Math.max(R, gx), x1 = Math.min(w - R, gx + 46);
        if (x1 > x0) rrect(g, x0, 1, x1 - x0, 1, 0, rgba(0xFFFFFF, 0.4f * a));
    }
}
