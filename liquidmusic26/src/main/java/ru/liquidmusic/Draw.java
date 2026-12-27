package ru.liquidmusic;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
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

    private static final Map<String, Identifier> CACHE = new HashMap<>();

    static int textureCount() { return CACHE.size(); }

    private interface Coverage { boolean inside(float x, float y); }

    /** a white texture whose alpha is the (anti-aliased) shape; made once and kept */
    private static Identifier texture(String key, int size, int samples, Coverage shape) {
        Identifier id = CACHE.get(key);
        if (id != null) return id;
        NativeImage img = new NativeImage(size, size, false);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int n = 0;
                for (int i = 0; i < samples; i++)
                    for (int j = 0; j < samples; j++)
                        if (shape.inside(x + (i + 0.5f) / samples, y + (j + 0.5f) / samples)) n++;
                img.setPixel(x, y, ((255 * n / (samples * samples)) << 24) | 0xFFFFFF);
            }
        }
        id = Identifier.fromNamespaceAndPath("liquid_music", "gen/" + key);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "liquid_music shape", img));
        CACHE.put(key, id);
        return id;
    }

    /** the four rounded corners, sliced into a few bands when the colour changes with height */
    private static void corners(GuiGraphicsExtractor g, Identifier tex, int x0, int y0, int x1, int y1, int r, int c0, int c1) {
        int h = y1 - y0, bands = c0 == c1 ? 1 : Math.min(r, 6);
        for (int i = 0; i < bands; i++) {
            int a = r * i / bands, b = r * (i + 1) / bands;
            if (b <= a) continue;
            int top = lerp(c0, c1, (y0 + (a + b) / 2f - y0) / h);
            int bot = lerp(c0, c1, (h - r + (a + b) / 2f) / h);
            g.blit(RenderPipelines.GUI_TEXTURED, tex, x0, y0 + a, 0, a, r, b - a, r, b - a, 2 * r, 2 * r, top);
            g.blit(RenderPipelines.GUI_TEXTURED, tex, x1 - r, y0 + a, r, a, r, b - a, r, b - a, 2 * r, 2 * r, top);
            g.blit(RenderPipelines.GUI_TEXTURED, tex, x0, y1 - r + a, 0, r + a, r, b - a, r, b - a, 2 * r, 2 * r, bot);
            g.blit(RenderPipelines.GUI_TEXTURED, tex, x1 - r, y1 - r + a, r, r + a, r, b - a, r, b - a, 2 * r, 2 * r, bot);
        }
    }

    private static void area(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int c0, int c1) {
        if (x1 <= x0 || y1 <= y0) return;
        if (c0 == c1) g.fill(x0, y0, x1, y1, c0);
        else g.fillGradient(x0, y0, x1, y1, c0, c1);
    }

    /** filled rounded rectangle with a vertical gradient from c0 (top) to c1 (bottom) */
    static void rrect(GuiGraphicsExtractor g, float fx, float fy, float fw, float fh, float fr, int c0, int c1) {
        if ((c0 >>> 24) == 0 && (c1 >>> 24) == 0) return;
        hi(g, k -> {
            int x0 = Math.round(fx * k), y0 = Math.round(fy * k), x1 = Math.round((fx + fw) * k), y1 = Math.round((fy + fh) * k);
            int w = x1 - x0, h = y1 - y0;
            if (w <= 0 || h <= 0) return;
            int r = Math.min(Math.round(fr * k), Math.min(w, h) / 2);
            if (r < 1) { area(g, x0, y0, x1, y1, c0, c1); return; }
            Identifier disc = texture("d" + r, 2 * r, 3, (x, y) -> (x - r) * (x - r) + (y - r) * (y - r) <= (float) r * r);
            corners(g, disc, x0, y0, x1, y1, r, c0, c1);
            area(g, x0 + r, y0, x1 - r, y1, c0, c1);
            int ca = lerp(c0, c1, (float) r / h), cb = lerp(c0, c1, (float) (h - r) / h);
            area(g, x0, y0 + r, x0 + r, y1 - r, ca, cb);
            area(g, x1 - r, y0 + r, x1, y1 - r, ca, cb);
        });
    }

    static void rrect(GuiGraphicsExtractor g, float x, float y, float w, float h, float r, int c) {
        rrect(g, x, y, w, h, r, c, c);
    }

    /** thin outline of a rounded rectangle, gradient from c0 (top) to c1 (bottom) */
    static void outline(GuiGraphicsExtractor g, float fx, float fy, float fw, float fh, float fr, int c0, int c1) {
        hi(g, k -> {
            int x0 = Math.round(fx * k), y0 = Math.round(fy * k), x1 = Math.round((fx + fw) * k), y1 = Math.round((fy + fh) * k);
            int w = x1 - x0, h = y1 - y0, t = pen;
            if (w <= 2 * t || h <= 2 * t) return;
            int r = Math.max(t + 1, Math.min(Math.round(fr * k), Math.min(w, h) / 2));
            r = Math.min(r, Math.min(w, h) / 2);
            if (r < 1) return;
            int rr = r, in = r - t;
            Identifier ring = texture("r" + r + "_" + t, 2 * r, 3, (x, y) -> {
                float d = (x - rr) * (x - rr) + (y - rr) * (y - rr);
                return d <= (float) rr * rr && d >= (float) in * in;
            });
            corners(g, ring, x0, y0, x1, y1, r, c0, c1);
            area(g, x0 + r, y0, x1 - r, y0 + t, c0, c0);
            area(g, x0 + r, y1 - t, x1 - r, y1, c1, c1);
            int ca = lerp(c0, c1, (float) r / h), cb = lerp(c0, c1, (float) (h - r) / h);
            area(g, x0, y0 + r, x0 + t, y1 - r, ca, cb);
            area(g, x1 - t, y0 + r, x1, y1 - r, ca, cb);
        });
    }

    // ---------------------------------------------------------------- text

    private static final FontDescription UI_FONT = new FontDescription.Resource(Identifier.fromNamespaceAndPath("liquid_music", "ui"));

    // text is measured and cut many times a frame: remember the results
    private static <V> Map<String, V> recent() {
        return new LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) { return size() > 512; }
        };
    }

    private static final Map<String, Component> STYLED = recent();
    private static final Map<String, Integer> WIDTHS = recent();
    private static final Map<String, String> CUT = recent();

    private static Component styled(String s) {
        Component c = STYLED.get(s);
        if (c == null) STYLED.put(s, c = Component.literal(s).withStyle(st -> st.withFont(UI_FONT)));
        return c;
    }

    static void text(GuiGraphicsExtractor g, String s, float x, float y, int argb) {
        if ((argb >>> 24) < 4) return;
        g.text(font(), styled(s), Math.round(x), Math.round(y), argb, false);
    }

    static int width(String s) {
        Integer w = WIDTHS.get(s);
        if (w == null) WIDTHS.put(s, w = font().width(styled(s)));
        return w;
    }

    static void textCentered(GuiGraphicsExtractor g, String s, float cx, float y, int argb) {
        text(g, s, cx - width(s) / 2f, y, argb);
    }

    static void textRight(GuiGraphicsExtractor g, String s, float rx, float y, int argb) {
        text(g, s, rx - width(s), y, argb);
    }

    static String ellipsize(String s, float maxW) {
        if (width(s) <= maxW) return s;
        String key = (int) maxW + "|" + s;
        String cut = CUT.get(key);
        if (cut == null) {
            int lo = 1, hi = s.length(), dots = width("...");
            while (lo < hi) {                       // binary search for the longest start that fits
                int mid = (lo + hi + 1) / 2;
                if (width(s.substring(0, mid)) + dots <= maxW) lo = mid; else hi = mid - 1;
            }
            CUT.put(key, cut = s.substring(0, lo) + "...");
        }
        return cut;
    }

    // ---------------------------------------------------------------- icons (cx, cy is the centre, s the size)

    private static boolean box(float x, float y, float cx, float cy, float w, float h, float r) {
        float dx = Math.max(Math.abs(x - cx) - (w / 2 - r), 0), dy = Math.max(Math.abs(y - cy) - (h / 2 - r), 0);
        return dx * dx + dy * dy <= r * r && Math.abs(x - cx) <= w / 2 && Math.abs(y - cy) <= h / 2;
    }

    private static boolean seg(float x, float y, float ax, float ay, float bx, float by, float half) {
        float vx = bx - ax, vy = by - ay;
        float t = clamp(((x - ax) * vx + (y - ay) * vy) / (vx * vx + vy * vy), 0, 1);
        float dx = x - ax - vx * t, dy = y - ay - vy * t;
        return dx * dx + dy * dy <= half * half;
    }

    /** triangle with a vertical base at baseX and its tip at tipX */
    private static boolean wedge(float x, float y, float baseX, float tipX, float cy, float h) {
        float t = (x - baseX) / (tipX - baseX);
        return t >= 0 && t <= 1 && Math.abs(y - cy) <= h / 2 * (1 - t);
    }

    private static void glyph(GuiGraphicsExtractor g, String name, float cx, float cy, float s, int col, Coverage shape) {
        hi(g, k -> {
            int px = Math.max(8, Math.round(s * k / 2) * 2);
            int size = Math.round(px * 1.2f);
            Identifier id = texture(name + px, size, 4, (x, y) -> shape.inside((x - size / 2f) / px, (y - size / 2f) / px));
            g.blit(RenderPipelines.GUI_TEXTURED, id, Math.round(cx * k - size / 2f), Math.round(cy * k - size / 2f), 0, 0, size, size, size, size, size, size, col);
        });
    }

    static void play(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        glyph(g, "play", cx, cy, s, col, (x, y) -> wedge(x, y, -0.3f, 0.48f, 0, 0.98f));
    }

    static void pause(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        glyph(g, "pause", cx, cy, s, col, (x, y) -> box(x, y, -0.25f, 0, 0.28f, 0.95f, 0.12f) || box(x, y, 0.25f, 0, 0.28f, 0.95f, 0.12f));
    }

    static void next(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        glyph(g, "next", cx, cy, s, col, (x, y) -> wedge(x, y, -0.46f, 0.24f, 0, 0.9f) || box(x, y, 0.37f, 0, 0.18f, 0.9f, 0.07f));
    }

    static void prev(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        glyph(g, "prev", cx, cy, s, col, (x, y) -> wedge(x, y, 0.46f, -0.24f, 0, 0.9f) || box(x, y, -0.37f, 0, 0.18f, 0.9f, 0.07f));
    }

    static void gear(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        glyph(g, "gear", cx, cy, s, col, (x, y) -> {
            float d = (float) Math.sqrt(x * x + y * y);
            if (d >= 0.15f && d <= 0.35f) return true;
            double step = Math.PI / 4, a = Math.atan2(y, x);
            double off = a - Math.round(a / step) * step;
            return d > 0.3f && d < 0.5f && Math.abs(Math.sin(off) * d) < 0.09f;
        });
    }

    static void grid(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        glyph(g, "grid", cx, cy, s, col, (x, y) -> box(Math.abs(x), Math.abs(y), 0.26f, 0.26f, 0.4f, 0.4f, 0.11f));
    }

    static void list(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        glyph(g, "list", cx, cy, s, col, (x, y) -> box(x, y, 0, -0.3f, 0.9f, 0.16f, 0.08f) || box(x, y, 0, 0, 0.9f, 0.16f, 0.08f) || box(x, y, 0, 0.3f, 0.9f, 0.16f, 0.08f));
    }

    static void playlist(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        glyph(g, "playlist", cx, cy, s, col, (x, y) -> box(x, y, -0.11f, -0.3f, 0.7f, 0.15f, 0.07f) || box(x, y, -0.11f, 0, 0.7f, 0.15f, 0.07f)
                || box(x, y, -0.26f, 0.3f, 0.4f, 0.15f, 0.07f) || (x - 0.25f) * (x - 0.25f) + (y - 0.3f) * (y - 0.3f) <= 0.0256f
                || box(x, y, 0.38f, 0.1f, 0.08f, 0.42f, 0.03f));
    }

    static void plus(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        glyph(g, "plus", cx, cy, s, col, (x, y) -> box(x, y, 0, 0, 0.8f, 0.17f, 0.08f) || box(x, y, 0, 0, 0.17f, 0.8f, 0.08f));
    }

    static void cross(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        glyph(g, "cross", cx, cy, s, col, (x, y) -> seg(x, y, -0.3f, -0.3f, 0.3f, 0.3f, 0.08f) || seg(x, y, -0.3f, 0.3f, 0.3f, -0.3f, 0.08f));
    }

    static void back(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        glyph(g, "back", cx, cy, s, col, (x, y) -> seg(x, y, 0.16f, -0.34f, -0.18f, 0, 0.08f) || seg(x, y, -0.18f, 0, 0.16f, 0.34f, 0.08f));
    }

    static void shuffle(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        glyph(g, "shuffle", cx, cy, s, col, (x, y) -> seg(x, y, -0.42f, -0.25f, 0.28f, 0.25f, 0.055f) || seg(x, y, -0.42f, 0.25f, 0.28f, -0.25f, 0.055f)
                || wedge(x, y, 0.22f, 0.48f, 0.25f, 0.32f) || wedge(x, y, 0.22f, 0.48f, -0.25f, 0.32f));
    }

    static void repeat(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        glyph(g, "repeat", cx, cy, s, col, (x, y) -> (box(x, y, 0, 0, 0.88f, 0.6f, 0.16f) && !box(x, y, 0, 0, 0.72f, 0.44f, 0.09f)
                && !(x > 0.02f && x < 0.3f && y < 0)) || wedge(x, y, 0.06f, 0.34f, -0.26f, 0.36f));
    }

    static void mic(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        glyph(g, "mic", cx, cy, s, col, (x, y) -> {
            float d = (float) Math.sqrt(x * x + (y + 0.05f) * (y + 0.05f));
            return box(x, y, 0, -0.2f, 0.32f, 0.54f, 0.16f) || (y > -0.05f && d > 0.24f && d < 0.32f)
                    || box(x, y, 0, 0.33f, 0.08f, 0.14f, 0.02f) || box(x, y, 0, 0.42f, 0.42f, 0.08f, 0.04f);
        });
    }

    static void heart(GuiGraphicsExtractor g, float cx, float cy, float s, int col) {
        glyph(g, "heart", cx, cy, s, col, (x, y) -> {
            float nx = x * 2.3f, ny = -(y - 0.04f) * 2.3f;
            float a = nx * nx + ny * ny - 1;
            return a * a * a - nx * nx * ny * ny * ny <= 0;
        });
    }

    static void line(GuiGraphicsExtractor g, float x0, float y0, float x1, float y1, int col) {
        float mx = (x0 + x1) / 2, my = (y0 + y1) / 2, s = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        float ax = (x0 - mx) / s, ay = (y0 - my) / s;
        glyph(g, "line" + Math.round(ax * 10) + "_" + Math.round(ay * 10) + "_", mx, my, s, col, (x, y) -> seg(x, y, ax, ay, -ax, -ay, 0.08f));
    }

    /** a picture stretched over a rounded rectangle (the corners are cut row by row) */
    static void image(GuiGraphicsExtractor g, Identifier tex, float fx, float fy, float fw, float fh, float fr, int col) {
        if ((col >>> 24) == 0) return;
        hi(g, k -> {
            int x0 = Math.round(fx * k), y0 = Math.round(fy * k), w = Math.round((fx + fw) * k) - x0, h = Math.round((fy + fh) * k) - y0;
            if (w <= 0 || h <= 0) return;
            int r = Math.min(Math.round(fr * k), Math.min(w, h) / 2);
            for (int row = 0; row < r; row++) {
                int in = Math.round(inset(r, row));
                g.blit(RenderPipelines.GUI_TEXTURED, tex, x0 + in, y0 + row, in, row, w - 2 * in, 1, w - 2 * in, 1, w, h, col);
                g.blit(RenderPipelines.GUI_TEXTURED, tex, x0 + in, y0 + h - 1 - row, in, h - 1 - row, w - 2 * in, 1, w - 2 * in, 1, w, h, col);
            }
            if (h > 2 * r) g.blit(RenderPipelines.GUI_TEXTURED, tex, x0, y0 + r, 0, r, w, h - 2 * r, w, h - 2 * r, w, h, col);
        });
    }

    /** the play triangle (m = 0) flowing into the two pause bars (m = 1) */
    static void playPause(GuiGraphicsExtractor g, float cx, float cy, float s, float m, int col) {
        int step = Math.round(clamp(m, 0, 1) * 10);
        float t = step / 10f;
        float[] left = mix(new float[]{-0.30f, -0.49f, 0.09f, -0.245f, 0.09f, 0.245f, -0.30f, 0.49f},
                new float[]{-0.39f, -0.47f, -0.11f, -0.47f, -0.11f, 0.47f, -0.39f, 0.47f}, t);
        float[] right = mix(new float[]{0.08f, -0.25f, 0.48f, 0f, 0.48f, 0f, 0.08f, 0.25f},
                new float[]{0.11f, -0.47f, 0.39f, -0.47f, 0.39f, 0.47f, 0.11f, 0.47f}, t);
        glyph(g, "pp" + step + "_", cx, cy, s, col, (x, y) -> inside(left, x, y) || inside(right, x, y));
    }

    private static float[] mix(float[] a, float[] b, float t) {
        float[] o = new float[a.length];
        for (int i = 0; i < a.length; i++) o[i] = a[i] + (b[i] - a[i]) * t;
        return o;
    }

    /** even-odd test for a polygon given as x, y pairs */
    private static boolean inside(float[] p, float x, float y) {
        boolean in = false;
        for (int i = 0, j = p.length - 2; i < p.length; j = i, i += 2) {
            if ((p[i + 1] > y) != (p[j + 1] > y) && x < (p[j] - p[i]) * (y - p[i + 1]) / (p[j + 1] - p[i + 1]) + p[i]) in = !in;
        }
        return in;
    }
}
