package ru.liquidmusic;

import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Util;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The liquid glass player. Everything is drawn by hand (no vanilla widgets) in "immediate mode":
 * each frame draws the page and registers the clickable areas, mouse events use the areas of the last frame.
 */
public final class PlayerScreen extends Screen {
    static final int W = 440, H = 300;

    enum Page { MAIN, SETTINGS, PLAYLISTS }
    private enum Phase { OPENING, IDLE, SWITCH_OUT, SWITCH_IN, CLOSING }

    private static final int[] PALETTE = {0x7CC4FF, 0x9B8CFF, 0xFF7AB6, 0xFF9F6B, 0xFFD36B, 0x7BE3A4, 0x5ADBD0, 0xE6EDF7};

    private static final class Hit {
        float x, y, w, h;
        float[] clip;
        Runnable click;
        Consumer<Float> drag;
        Runnable release;
        String tip;
        String id;
    }

    private final AudioEngine engine = AudioEngine.I;
    private final Config cfg = Config.get();

    private Page page = Page.MAIN, nextPage = Page.MAIN;
    private Phase phase = Phase.OPENING;
    private float p, pv;                       // spring: 0 = small at the edge (or centre), 1 = full size in the centre
    private long lastNs;
    private float time;
    private float frameDt = 0.016f;
    private float px, py, sc = 1;              // panel centre and scale on screen
    private float lmx, lmy;                    // mouse in panel coordinates
    private boolean inter;
    private float alpha = 1;

    private final List<Hit> hits = new ArrayList<>();
    private final Map<String, Float> anims = new HashMap<>();
    private float[] clip;
    private Hit dragging;
    private String curTip, lastTip;
    private float tipTime;

    private String query = "";
    private boolean searchFocus, favOnly;
    private float scroll, scrollShown, contentH, viewTop, viewBottom;
    private String openPlaylist;
    private boolean creating;
    private String newName = "";
    private Track popupTrack;
    private float popupX, popupY;
    private String toast = "";
    private long toastUntil;
    private float seekPreview = -1;
    private int assigning = -1;                 // the digit a track is being chosen for

    // little effects
    private static final class Heart { float x, y, vx, vy, age; }
    private final List<Heart> hearts = new ArrayList<>();
    private String pressId = "";
    private float pressT = 9, pressX, pressY;
    private float listSince;                    // when the list last appeared, for the wave
    private Page shownPage;
    private String shownList = "";
    private Track lastTrack;
    private float trackT = 9;                   // seconds since the track changed
    private int trackDir = 1;                   // which way it went: forward or back
    private final float[] blob = new float[4];  // the liquid highlight: left, top, right, bottom
    private boolean blobReady;

    // where dropped files can land (rebuilt every frame)
    private record Spot(float x, float y, float w, float h, Track track, String playlist) { }
    private final List<Spot> spots = new ArrayList<>();

    private int guide = -1;                     // step of the first-run tour, -1 = not showing

    public PlayerScreen() {
        super(Component.literal("Liquid Music"));
    }

    @Override
    protected void init() {
        Library.refresh();
    }

    private boolean typing;

    /** switches the game's text input (keyboard / IME) on or off */
    private void textInput(boolean on) {
        if (on == typing) return;
        typing = on;
        Minecraft.getInstance().onTextInputFocusChange(this, on);
    }

    @Override
    public void removed() {
        if (gameVolumeChanged) Minecraft.getInstance().options.save();
        textInput(false);
        super.removed();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private static String t(String k) { return I18n.t(k); }

    // ------------------------------------------------------------------ animation

    private void step(float dt) {
        float target = (phase == Phase.OPENING || phase == Phase.SWITCH_IN || phase == Phase.IDLE) ? 1f : 0f;
        float k = target == 1f ? 190f : 520f, c = target == 1f ? 15f : 44f;
        float h = dt * Math.max(0.3f, cfg.animSpeed) / 4f;
        for (int i = 0; i < 4; i++) {
            float acc = -k * (p - target) - c * pv;
            pv += acc * h;
            p += pv * h;
        }
        boolean settled = Math.abs(p - 1) < 0.008f && Math.abs(pv) < 0.06f;
        switch (phase) {
            case OPENING, SWITCH_IN -> { if (settled) phase = Phase.IDLE; }
            case SWITCH_OUT -> {
                if (p < 0.04f) {
                    page = nextPage;
                    scroll = scrollShown = 0;
                    searchFocus = false;
                    creating = false;
                    popupTrack = null;
                    assigning = -1;
                    p = 0.02f;
                    pv = 0;
                    phase = Phase.SWITCH_IN;
                }
            }
            case CLOSING -> { if (p < 0.04f) { Config.save(); super.onClose(); } }
            default -> { }
        }
    }

    void goTo(Page pg) {
        if (phase != Phase.IDLE || pg == page) return;
        nextPage = pg;
        phase = Phase.SWITCH_OUT;
    }

    private void startClose() {
        if (phase == Phase.CLOSING) return;
        if (guide >= 0) endGuide();
        phase = Phase.CLOSING;
    }

    @Override
    public void onClose() { startClose(); }

    // ------------------------------------------------------------------ frame

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float pt) { }

    private static long renderNs, renderCount;

    void testScroll(float to) { scroll = to; }

    static double averageRenderMs() { return renderCount == 0 ? 0 : renderNs / 1e6 / renderCount; }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float pt) {
        long begin = System.nanoTime();
        drawFrame(g, mx, my);
        renderNs += System.nanoTime() - begin;
        renderCount++;
    }

    private void drawFrame(GuiGraphicsExtractor g, int mx, int my) {
        long now = System.nanoTime();
        float dt = lastNs == 0 ? 0.016f : Math.min(0.05f, (now - lastNs) / 1e9f);
        lastNs = now;
        time += dt;
        frameDt = dt;
        textInput((searchFocus || creating) && phase != Phase.CLOSING);
        step(dt);
        if (phase == Phase.CLOSING && p < 0.04f) return;

        if (cfg.blur && p > 0.02f) extractBlurredBackground(g);

        // where the panel is: it flies from the chosen edge (or the centre) to the centre
        float ax = width / 2f, ay = height / 2f;
        if (phase != Phase.SWITCH_OUT && phase != Phase.SWITCH_IN) {
            switch (cfg.side) {
                case "left" -> ax = 24;
                case "top" -> ay = 24;
                case "bottom" -> ay = height - 24;
                default -> ax = width - 24;
            }
        }
        px = ax + (width / 2f - ax) * p;
        py = ay + (height / 2f - ay) * p;
        float fit = Math.min(width / (W + 16f), height / (H + 16f));
        float base = Math.min(cfg.menuScale, Math.max(0.35f, fit));
        sc = Math.max(0.02f, base * (0.1f + 0.9f * p));
        alpha = Draw.clamp(p * 1.6f, 0, 1);
        lmx = (mx - px) / sc + W / 2f;
        lmy = (my - py) / sc + H / 2f;
        inter = phase == Phase.IDLE || (phase == Phase.OPENING && p > 0.8f);

        hits.clear();
        spots.clear();
        pressT += dt;
        trackT += dt;
        noticeTrack();
        String listKey = page + "|" + openPlaylist + "|" + favOnly + "|" + cfg.grid;
        if (!listKey.equals(shownList) || page != shownPage) {
            shownList = listKey;
            shownPage = page;
            listSince = time;
            blobReady = false;
        }
        String problem = engine.takeError();
        if (problem != null) toast(problem);
        curTip = null;
        clip = null;
        scrollShown += (scroll - scrollShown) * Math.min(1, dt * 14);

        float gs = (float) Minecraft.getInstance().getWindow().getGuiScale();
        Draw.K = gs * base;
        g.pose().pushMatrix();
        g.pose().translate(px, py);
        g.pose().scale(sc, sc);
        g.pose().translate(-W / 2f, -H / 2f);

        Glass.panel(g, W, H, alpha, cfg.corner);
        boolean popup = popupTrack != null;
        boolean saved = inter;
        if (guide < 0 && !cfg.guideSeen && page == Page.MAIN && phase == Phase.IDLE) guide = 0;
        boolean touring = guide >= 0 && page == Page.MAIN && phase == Phase.IDLE;
        if (popup || touring) inter = false;
        switch (page) {
            case MAIN -> drawMain(g);
            case SETTINGS -> drawSettings(g);
            case PLAYLISTS -> drawPlaylists(g);
        }
        inter = saved;
        if (popup) drawPopup(g);
        drawHearts(g);
        if (touring) drawGuide(g);
        g.pose().popMatrix();
        Draw.K = gs;

        // tooltip in screen coordinates, shown after the mouse rests on a button for a moment
        if (curTip != null && curTip.equals(lastTip)) tipTime += dt; else tipTime = 0;
        lastTip = curTip;
        if (curTip != null && tipTime > 0.35f && inter) drawTip(g, curTip, mx, my);
        if (System.currentTimeMillis() < toastUntil && !toast.isEmpty()) {
            float tw = Draw.width(toast) + 20;
            float bx = (width - tw) / 2f, by = height - 40;
            Draw.rrect(g, bx, by, tw, 22, 11, Draw.rgba(0x0F1626, 0.82f), Draw.rgba(0x0F1626, 0.7f));
            Draw.outline(g, bx, by, tw, 22, 11, Draw.rgba(0xFFFFFF, 0.35f), Draw.rgba(0xFFFFFF, 0.1f));
            Draw.text(g, toast, bx + 10, by + 7, 0xFFFFFFFF);
        }
    }

    private void drawTip(GuiGraphicsExtractor g, String s, int mx, int my) {
        int w = Draw.width(s) + 14;
        int x = Math.min(width - w - 4, mx + 10), y = my + 16;
        if (y + 22 > height) y = my - 26;
        Draw.rrect(g, x, y, w, 20, 8, Draw.rgba(0x0F1626, 0.9f), Draw.rgba(0x0A0F1A, 0.9f));
        Draw.outline(g, x, y, w, 20, 8, Draw.rgba(0xFFFFFF, 0.4f), Draw.rgba(0xFFFFFF, 0.1f));
        Draw.text(g, s, x + 7, y + 6, 0xFFFFFFFF);
    }

    // ------------------------------------------------------------------ glass

    private int accent() { return cfg.accent & 0xFFFFFF; }

    // ------------------------------------------------------------------ immediate mode helpers

    private float anim(String key, float target, float speed) {
        float cur = anims.getOrDefault(key, target);
        cur += (target - cur) * Math.min(1f, frameDt * speed);
        if (Math.abs(target - cur) < 0.002f) cur = target;
        anims.put(key, cur);
        return cur;
    }

    private boolean over(float x, float y, float w, float h) {
        if (!inter) return false;
        if (lmx < x || lmx >= x + w || lmy < y || lmy >= y + h) return false;
        return clip == null || (lmx >= clip[0] && lmx < clip[2] && lmy >= clip[1] && lmy < clip[3]);
    }

    private Hit hit(float x, float y, float w, float h, Runnable click, String tip) {
        Hit ht = new Hit();
        ht.x = x; ht.y = y; ht.w = w; ht.h = h;
        ht.clip = clip;
        ht.click = click;
        ht.tip = tip;
        if (inter) hits.add(ht);
        if (tip != null && over(x, y, w, h)) curTip = tip;
        return ht;
    }

    private int white(float a) { return Draw.rgba(0xFFFFFF, a * alpha); }

    /** a small glass chip (button background); returns how hovered it is, 0..1 */
    private float chip(String id, float x, float y, float w, float h, float r, boolean active, Runnable click, String tip) {
        boolean ov = over(x, y, w, h);
        float hv = anim(id + "#h", ov ? 1 : 0, 16);
        if (click != null || tip != null) hit(x, y, w, h, click, tip).id = id;
        float act = anim(id + "#a", active ? 1 : 0, 14);
        if (id.equals(pressId) && pressT < 0.28f) {
            float k = (float) Math.sin(Math.PI * pressT / 0.28f) * Math.min(3f, h * 0.08f);
            x += k; y += k; w -= 2 * k; h -= 2 * k;
        }
        int c0 = Draw.lerp(white(0.12f + 0.12f * hv), Draw.rgba(accent(), (0.50f + 0.12f * hv) * alpha), act);
        int c1 = Draw.lerp(white(0.05f + 0.08f * hv), Draw.rgba(accent(), (0.30f + 0.10f * hv) * alpha), act);
        Draw.rrect(sg, x, y, w, h, r, c0, c1);
        Draw.rrect(sg, x + 2, y + 1, w - 4, h * 0.45f, Math.min(r, h * 0.22f), white(0.16f + 0.06f * hv), white(0f));
        Draw.outline(sg, x, y, w, h, r, white(0.45f + 0.3f * hv), white(0.12f + 0.08f * hv));
        if (id.equals(pressId) && pressT < 0.5f) {
            float q = 1 - (1 - pressT / 0.5f) * (1 - pressT / 0.5f);
            float sx0 = Draw.clamp(pressX - 6, x, x + w - 12), sy0 = Draw.clamp(pressY - 6, y, y + h - 12);
            float rw = Math.min(12, w), rh = Math.min(12, h);
            Draw.rrect(sg, sx0 + (x - sx0) * q, sy0 + (y - sy0) * q, rw + (w - rw) * q, rh + (h - rh) * q, r, white(0.35f * (1 - pressT / 0.5f)));
        }
        return hv;
    }

    private GuiGraphicsExtractor sg;      // graphics of the frame being drawn

    private enum Icon { PLAY, PAUSE, NEXT, PREV, GEAR, GRID, LIST, PLAYLIST, PLUS, CROSS, BACK, SHUFFLE, REPEAT, MIC, HEART }

    private void icon(Icon ic, float cx, float cy, float s, int col) {
        GuiGraphicsExtractor g = sg;
        switch (ic) {
            case PLAY -> Draw.play(g, cx, cy, s, col);
            case PAUSE -> Draw.pause(g, cx, cy, s, col);
            case NEXT -> Draw.next(g, cx, cy, s, col);
            case PREV -> Draw.prev(g, cx, cy, s, col);
            case GEAR -> Draw.gear(g, cx, cy, s, col);
            case GRID -> Draw.grid(g, cx, cy, s, col);
            case LIST -> Draw.list(g, cx, cy, s, col);
            case PLAYLIST -> Draw.playlist(g, cx, cy, s, col);
            case PLUS -> Draw.plus(g, cx, cy, s, col);
            case CROSS -> Draw.cross(g, cx, cy, s, col);
            case BACK -> Draw.back(g, cx, cy, s, col);
            case SHUFFLE -> Draw.shuffle(g, cx, cy, s, col);
            case REPEAT -> Draw.repeat(g, cx, cy, s, col);
            case MIC -> Draw.mic(g, cx, cy, s, col);
            case HEART -> Draw.heart(g, cx, cy, s, col);
        }
    }

    /** round glass button with an icon */
    private void iconButton(String id, float cx, float cy, float size, Icon ic, float is, Runnable click, String tip, boolean active) {
        float hv = chip(id, cx - size / 2, cy - size / 2, size, size, size / 2, active, click, tip);
        icon(ic, cx, cy, is, white(0.78f + 0.2f * hv));
    }

    /** an icon without a background, with a bigger hit area */
    private void bareIcon(String id, float cx, float cy, float hitSize, Icon ic, float is, int col, int hoverCol, Runnable click, String tip) {
        boolean ov = over(cx - hitSize / 2, cy - hitSize / 2, hitSize, hitSize);
        float hv = anim(id + "#h", ov ? 1 : 0, 16);
        hit(cx - hitSize / 2, cy - hitSize / 2, hitSize, hitSize, click, tip).id = id;
        if (id.equals(pressId) && pressT < 0.28f) is *= 1 - 0.3f * (float) Math.sin(Math.PI * pressT / 0.28f);
        icon(ic, cx, cy, is * (1 + 0.1f * hv), Draw.lerp(col, hoverCol, hv));
    }

    private static String fmt(long ms) {
        long s = Math.max(0, ms / 1000);
        return (s / 60) + ":" + String.format(Locale.ROOT, "%02d", s % 60);
    }

    private void drawCover(Track t, float x, float y, float size, float a) {
        Identifier id = Library.cover(t);
        int tw = id.equals(Library.DEFAULT_COVER) ? 256 : Covers.SIZE;
        sg.blit(RenderPipelines.GUI_TEXTURED, id, Math.round(x), Math.round(y), 0f, 0f, Math.round(size), Math.round(size), tw, tw, tw, tw, Draw.rgba(0xFFFFFF, a * alpha));
    }

    private void toast(String s) {
        toast = s;
        toastUntil = System.currentTimeMillis() + 5000;
    }

    // ------------------------------------------------------------------ controls

    private float slider(String id, float x, float y, float w, float v01, Consumer<Float> set, String tip) {
        float cy = y + 8;
        boolean ov = over(x - 6, y - 2, w + 12, 20) || dragging != null && id.equals(dragId);
        Hit ht = hit(x - 6, y - 2, w + 12, 20, null, tip);
        ht.drag = lx -> set.accept(Draw.clamp((lx - x) / w, 0, 1));
        ht.id = id;
        float disp = anim(id + "#d", v01, 18);
        float hv = anim(id + "#h", ov ? 1 : 0, 14);
        Draw.rrect(sg, x, cy - 2.5f, w, 5, 2.5f, white(0.16f));
        float fillX = x + w * disp;
        if (fillX - x > 1) Draw.rrect(sg, x, cy - 2.5f, Math.max(5, fillX - x), 5, 2.5f, Draw.rgba(accent(), 0.85f * alpha));
        // the knob smears into a drop between where it is shown and where it is going
        float a = x + w * Math.min(disp, v01), b = x + w * Math.max(disp, v01);
        float kw = 14 + (b - a);
        float kh = 14 - Math.min(4, (b - a) * 0.12f);
        Draw.rrect(sg, a - 7, cy - kh / 2, kw, kh, kh / 2, white(0.30f), white(0.12f));
        float cx = x + w * disp;
        Draw.rrect(sg, cx - 6 - hv, cy - 6 - hv, 12 + 2 * hv, 12 + 2 * hv, 6 + hv, white(0.98f), white(0.8f));
        return disp;
    }

    private String dragId;

    private void toggle(String id, float x, float y, boolean on, Runnable flip, String tip) {
        float w = 38, h = 20;
        boolean ov = over(x, y, w, h);
        float hv = anim(id + "#h", ov ? 1 : 0, 14);
        hit(x, y, w, h, flip, tip);
        float pos = anim(id + "#p", on ? 1 : 0, 13);
        int c0 = Draw.lerp(white(0.14f), Draw.rgba(accent(), 0.8f * alpha), pos);
        int c1 = Draw.lerp(white(0.08f), Draw.rgba(accent(), 0.55f * alpha), pos);
        Draw.rrect(sg, x, y, w, h, 10, c0, c1);
        Draw.outline(sg, x, y, w, h, 10, white(0.35f + 0.2f * hv), white(0.1f));
        float target = on ? 1 : 0;
        float lo = Math.min(pos, target), hi = Math.max(pos, target);
        float kx0 = x + 2 + (w - 4 - 16) * lo, kx1 = x + 2 + (w - 4 - 16) * hi;
        Draw.rrect(sg, kx0, y + 2, 16 + (kx1 - kx0), 16, 8, white(0.35f), white(0.15f));
        Draw.rrect(sg, x + 2 + (w - 4 - 16) * pos, y + 2, 16, 16, 8, white(1f), white(0.82f));
    }

    private void segmented(String id, float x, float y, float w, String[] labels, int sel, java.util.function.IntConsumer set, String tip) {
        float h = 22;
        int n = labels.length;
        float sw = w / n;
        Draw.rrect(sg, x, y, w, h, 11, white(0.10f), white(0.05f));
        Draw.outline(sg, x, y, w, h, 11, white(0.28f), white(0.08f));
        float pos = anim(id + "#s", sel, 12);
        float lo = Math.min(pos, sel), hi = Math.max(pos, sel);
        float bx0 = x + 2 + lo * sw, bx1 = x + 2 + hi * sw + sw - 4;
        Draw.rrect(sg, bx0, y + 2, bx1 - bx0, h - 4, (h - 4) / 2, Draw.rgba(accent(), 0.72f * alpha), Draw.rgba(accent(), 0.5f * alpha));
        for (int i = 0; i < n; i++) {
            final int idx = i;
            boolean ov = over(x + i * sw, y, sw, h);
            hit(x + i * sw, y, sw, h, () -> set.accept(idx), tip);
            Draw.textCentered(sg, labels[i], x + i * sw + sw / 2, y + 7, white(i == sel ? 1f : (ov ? 0.95f : 0.7f)));
        }
    }

    private boolean textButton(String id, float x, float y, float w, float h, String label, Runnable click, String tip) {
        float hv = chip(id, x, y, w, h, h / 2, false, click, tip);
        Draw.textCentered(sg, label, x + w / 2, y + (h - 8) / 2f, white(0.85f + 0.15f * hv));
        return hv > 0.5f;
    }

    // ------------------------------------------------------------------ effects

    private void noticeTrack() {
        Track cur = engine.current();
        if (cur == lastTrack) return;
        if (lastTrack != null && cur != null) {
            List<Track> c = engine.context();
            int a = c.indexOf(lastTrack), b = c.indexOf(cur);
            trackDir = a < 0 || b < 0 || b == a + 1 || (a == c.size() - 1 && b == 0) || b > a + 1 ? 1 : -1;
            trackT = 0;
        }
        lastTrack = cur;
    }

    /** eases in with a small springy overshoot */
    private static float back(float v) {
        float u = Draw.clamp(v, 0, 1) - 1;
        return 1 + u * u * (2.4f * u + 1.4f);
    }

    private void burst(float x, float y) {
        for (int i = 0; i < 8; i++) {
            Heart h = new Heart();
            double a = i * Math.PI / 4 + 0.2;
            h.x = x;
            h.y = y;
            h.vx = (float) Math.cos(a) * 70;
            h.vy = (float) Math.sin(a) * 70 - 20;
            hearts.add(h);
        }
    }

    private void drawHearts(GuiGraphicsExtractor g) {
        for (int i = hearts.size() - 1; i >= 0; i--) {
            Heart h = hearts.get(i);
            h.age += frameDt;
            if (h.age > 0.7f) { hearts.remove(i); continue; }
            h.x += h.vx * frameDt;
            h.y += h.vy * frameDt;
            h.vx *= 1 - 3 * frameDt;
            h.vy = h.vy * (1 - 3 * frameDt) + 60 * frameDt;
            Draw.heart(g, h.x, h.y, 9, Draw.rgba(0xFF7AA8, (1 - h.age / 0.7f) * alpha));
        }
    }

    private void favorite(Track t, float x, float y) {
        cfg.toggleFavorite(t.id);
        if (cfg.isFavorite(t.id)) burst(x, y);
    }

    /** the highlight of the playing track: the edge in front runs ahead, so it stretches like a drop */
    private void liquid(float x, float y, float w, float h, float scrollNow) {
        float[] to = {x, y + scrollNow, x + w, y + h + scrollNow};
        if (!blobReady) {
            System.arraycopy(to, 0, blob, 0, 4);
            blobReady = true;
        }
        for (int i = 0; i < 4; i++) {
            boolean horizontal = i % 2 == 0;
            float other = blob[horizontal ? 0 : 1], goal = to[horizontal ? 0 : 1];
            boolean forward = goal > other;
            boolean leading = forward == (i >= 2);      // right and bottom lead when going forward
            blob[i] += (to[i] - blob[i]) * Math.min(1, frameDt * (leading ? 17 : 8));
        }
        float bx = blob[0], by = blob[1] - scrollNow, bw = blob[2] - blob[0], bh = blob[3] - blob[1];
        Draw.rrect(sg, bx, by, bw, bh, 14, Draw.rgba(accent(), 0.62f * alpha), Draw.rgba(accent(), 0.36f * alpha));
        Draw.rrect(sg, bx + 3, by + 1, bw - 6, Math.min(bh * 0.4f, 16), 8, white(0.22f), white(0f));
        Draw.outline(sg, bx, by, bw, bh, 14, white(0.65f), white(0.18f));
    }

    /** the cover of the playing track flips in from the side it came from */
    private void flipCover(Track t, float x, float y, float size, float a) {
        float q = t == engine.current() ? back(trackT / 0.45f) : 1;
        if (q >= 0.999f) { drawCover(t, x, y, size, a); return; }
        sg.pose().pushMatrix();
        sg.pose().translate(x + size / 2 + trackDir * size * 0.7f * (1 - q), y + size / 2);
        sg.pose().scale(Math.max(0.05f, q), 1);
        sg.pose().translate(-size / 2, -size / 2);
        drawCover(t, 0, 0, size, a * Draw.clamp(trackT / 0.2f, 0, 1));
        sg.pose().popMatrix();
    }

    // ------------------------------------------------------------------ helpers for the data

    private List<Track> shown() {
        List<Track> all = Library.tracks();
        List<Track> out = new ArrayList<>();
        String q = query.toLowerCase(Locale.ROOT).trim();
        for (Track t : all) {
            if (favOnly && !cfg.isFavorite(t.id)) continue;
            if (!q.isEmpty() && !t.name.toLowerCase(Locale.ROOT).contains(q)) continue;
            out.add(t);
        }
        return out;
    }

    private void playTrack(Track t, List<Track> ctx) {
        if (t == engine.current()) engine.toggle();
        else engine.play(t, ctx);
    }

    // ------------------------------------------------------------------ MAIN page

    private void drawMain(GuiGraphicsExtractor g) {
        sg = g;
        Track cur = engine.current();
        boolean playing = engine.isPlaying();

        // header
        iconButton("set", 29, 27, 30, Icon.GEAR, 18, () -> goTo(Page.SETTINGS), t("settings"), false);
        iconButton("pls", 63, 27, 30, Icon.PLAYLIST, 18, () -> { openPlaylist = null; goTo(Page.PLAYLISTS); }, t("playlists"), false);
        iconButton("fav", 97, 27, 30, Icon.HEART, 14, () -> { favOnly = !favOnly; scroll = 0; }, t("fav_filter"), favOnly);

        float pw = 126, pxl = W - 14 - pw;
        Draw.rrect(g, pxl, 12, pw, 30, 15, white(0.10f), white(0.05f));
        Draw.outline(g, pxl, 12, pw, 30, 15, white(0.35f), white(0.08f));
        bareIcon("prev", pxl + 20, 27, 28, Icon.PREV, 14, white(0.8f), white(1f), engine::prev, t("prev"));
        float hvp = chip("playbtn", pxl + 36, 14, 26, 26, 13, true, engine::toggle, t(playing ? "pause" : "play"));
        Draw.playPause(g, pxl + 49, 27, 12, anim("morph", playing ? 1 : 0, 12), white(1f));
        bareIcon("next", pxl + 77, 27, 28, Icon.NEXT, 14, white(0.8f), white(1f), engine::next, t("next"));
        bareIcon("lay", pxl + 106, 27, 28, cfg.grid ? Icon.LIST : Icon.GRID, 15, white(0.8f), white(1f), () -> { cfg.grid = !cfg.grid; scroll = 0; Config.save(); }, t(cfg.grid ? "view_list" : "view_grid"));

        // search field
        float sx = 116, sw = pxl - 8 - sx;
        boolean sOv = over(sx, 12, sw, 30);
        float sh = anim("search#h", searchFocus ? 1 : (sOv ? 0.5f : 0), 14);
        hit(sx, 12, sw, 30, () -> searchFocus = true, null);
        Draw.rrect(g, sx, 12, sw, 30, 15, white(0.07f + 0.05f * sh), white(0.03f));
        Draw.outline(g, sx, 12, sw, 30, 15, searchFocus ? Draw.rgba(accent(), 0.9f * alpha) : white(0.25f + 0.1f * sh), white(0.08f));
        String shownQ = query.isEmpty() && !searchFocus ? t("search") : query;
        int tcol = query.isEmpty() ? white(0.45f) : white(0.95f);
        String vis = Draw.ellipsize(shownQ, sw - 26);
        if (searchFocus && !query.isEmpty()) {
            // keep the end of the text visible while typing
            vis = shownQ;
            while (Draw.width(vis) > sw - 26 && vis.length() > 1) vis = vis.substring(1);
        }
        Draw.text(g, vis, sx + 13, 23, tcol);
        if (searchFocus && ((int) (time * 2)) % 2 == 0) {
            int cxp = Math.round(sx + 13 + Draw.width(vis));
            g.fill(cxp, 21, cxp + 1, 33, white(0.9f));
        }

        // body: the tracks
        float top = 52, bottom = H - 56;
        drawTrackArea(g, top, bottom, shown(), true);

        // footer
        footer(g);
    }

    private void footer(GuiGraphicsExtractor g) {
        Track cur = engine.current();
        String nm = cur == null ? t("nothing_playing") : cur.name;
        float slide = back(trackT / 0.45f);
        Draw.text(g, Draw.ellipsize(nm, W - 28 - 96), 16 + trackDir * 40 * (1 - slide), H - 52 + 4, white((cur == null ? 0.5f : 0.95f) * Draw.clamp(trackT / 0.25f, 0, 1)));
        float ry = H - 44;
        bareIcon("shuf", W - 14 - 74, ry, 22, Icon.SHUFFLE, 15, cfg.shuffle ? Draw.rgba(accent(), alpha) : white(0.55f), cfg.shuffle ? white(1f) : white(0.95f),
                () -> { cfg.shuffle = !cfg.shuffle; Config.save(); }, t("shuffle"));
        String rep = cfg.repeat == 0 ? "repeat_off" : cfg.repeat == 1 ? "repeat_all" : "repeat_one";
        bareIcon("rep", W - 14 - 48, ry, 22, Icon.REPEAT, 15, cfg.repeat > 0 ? Draw.rgba(accent(), alpha) : white(0.55f), white(0.95f),
                () -> { cfg.repeat = (cfg.repeat + 1) % 3; Config.save(); }, t(rep));
        if (cfg.repeat == 2) Draw.textCentered(g, "1", W - 14 - 48, ry - 3, white(1f));
        bareIcon("vc", W - 14 - 22, ry, 22, Icon.MIC, 15, cfg.voice ? Draw.rgba(accent(), alpha) : white(0.4f), white(0.95f),
                () -> { cfg.voice = !cfg.voice; Config.save(); }, t(cfg.voice ? "voice_on" : "voice_off"));
        if (!cfg.voice) {
            Draw.line(g, W - 14 - 29, ry + 7, W - 14 - 15, ry - 7, white(0.8f));
        }

        // progress bar
        float by = H - 22;
        long pos = engine.positionMs(), dur = engine.durationMs();
        float frac = dur > 0 ? Draw.clamp((float) pos / dur, 0, 1) : 0;
        if (seekPreview >= 0) { frac = seekPreview; pos = (long) (seekPreview * dur); }
        Draw.text(g, fmt(pos), 16, by - 4, white(0.7f));
        Draw.textRight(g, fmt(dur), W - 16, by - 4, white(0.7f));
        float bx = 52, bw = W - 52 * 2;
        boolean ov = over(bx - 6, by - 9, bw + 12, 18) || seekPreview >= 0;
        float hv = anim("prog#h", ov ? 1 : 0, 14);
        Hit ht = hit(bx - 6, by - 9, bw + 12, 18, null, null);
        ht.drag = lx -> { if (dur > 0) seekPreview = Draw.clamp((lx - bx) / bw, 0, 1); };
        ht.release = () -> { if (seekPreview >= 0 && dur > 0) engine.seek((long) (seekPreview * dur)); seekPreview = -1; };
        float th = 4 + 2 * hv;
        Draw.rrect(g, bx, by - th / 2, bw, th, th / 2, white(0.16f));
        if (frac > 0) Draw.rrect(g, bx, by - th / 2, Math.max(th, bw * frac), th, th / 2, Draw.rgba(accent(), 0.9f * alpha));
        float kr = 4 + 2 * hv;
        Draw.rrect(g, bx + bw * frac - kr, by - kr, kr * 2, kr * 2, kr, white(1f), white(0.85f));
    }

    /** the scrolling list or grid of tracks; ctxList is what next/previous will walk through */
    private void drawTrackArea(GuiGraphicsExtractor g, float top, float bottom, List<Track> list, boolean allowGrid) {
        float vh = bottom - top;
        viewTop = top;
        viewBottom = bottom;
        if (list.isEmpty()) {
            boolean noFiles = Library.tracks().isEmpty();
            Draw.textCentered(g, t(noFiles ? "no_tracks" : "nothing_found"), W / 2f, top + vh / 2 - (noFiles ? 14 : 4), white(0.8f));
            if (noFiles) {
                Draw.textCentered(g, t("no_tracks_hint"), W / 2f, top + vh / 2 - 2, white(0.5f));
                String path = Library.dir().toString();
                String shown = path;
                while (Draw.width(shown) > W - 40 && shown.length() > 8) shown = shown.substring(1);
                if (!shown.equals(path)) shown = "..." + shown;
                Draw.textCentered(g, shown, W / 2f, top + vh / 2 + 10, Draw.rgba(accent(), 0.95f * alpha));
            }
            contentH = 0;
            return;
        }
        boolean grid = allowGrid && cfg.grid;
        float cardW = (W - 28 - 16) / 3f, cardH = 128, rowH = 46, gap = grid ? 8 : 6;
        int cols = grid ? 3 : 1;
        int rows = (list.size() + cols - 1) / cols;
        float pitch = (grid ? cardH : rowH) + gap;
        contentH = rows * pitch - gap + 4;
        float maxScroll = Math.max(0, contentH - vh);
        scroll = Draw.clamp(scroll, 0, maxScroll);

        g.enableScissor(Math.round(8), Math.round(top), Math.round(W - 8), Math.round(bottom));
        float[] oldClip = clip;
        clip = new float[]{8, top, W - 8, bottom};
        float listW = W - 28 - (maxScroll > 0 ? 6 : 0);
        int at = list.indexOf(engine.current());
        if (at >= 0) {
            float bx = grid ? 14 + (at % cols) * (cardW + gap) : 14;
            float by = top + 2 + (at / cols) * pitch - scrollShown;
            liquid(bx, by, grid ? cardW : listW, grid ? cardH : rowH, scrollShown);
        } else blobReady = false;
        int first = Math.max(0, (int) (scrollShown / pitch));
        for (int i = 0; i < list.size(); i++) {
            int r = i / cols, c = i % cols;
            float y = top + 2 + r * pitch - scrollShown;
            float h = grid ? cardH : rowH;
            if (y + h < top - 2 || y > bottom + 2) continue;
            // the wave: every next one arrives a moment later, with a little bounce
            float age = time - listSince - Math.max(0, i - first * cols) * 0.055f;
            float off = (1 - back(age / 0.5f)) * W * 0.55f;
            float keep = alpha;
            alpha *= Draw.clamp(age / 0.25f, 0, 1);
            if (grid) drawCard(g, list.get(i), list, 14 + c * (cardW + gap) + off, y, cardW, h);
            else drawRow(g, list.get(i), list, 14 + off, y, listW, h);
            alpha = keep;
        }
        clip = oldClip;
        g.disableScissor();
        scrollbar(g, top, bottom);
    }

    /** the bar on the right of a list; it can be grabbed and pulled with the mouse */
    private void scrollbar(GuiGraphicsExtractor g, float top, float bottom) {
        float vh = bottom - top, max = contentH - vh;
        if (max <= 0) return;
        float th = Math.max(16, vh * vh / contentH);
        float ty = top + (vh - th) * Draw.clamp(scrollShown / max, 0, 1);
        boolean active = dragging != null && "scrollbar".equals(dragId);
        float hv = anim("scrollbar#h", active || over(W - 17, top, 15, vh) ? 1 : 0, 14);
        Hit ht = hit(W - 17, top, 15, vh, null, null);
        ht.id = "scrollbar";
        float[] grab = {Float.NaN};            // where inside the thumb it was taken
        ht.drag = lx -> {
            if (Float.isNaN(grab[0])) grab[0] = lmy >= ty && lmy < ty + th ? lmy - ty : th / 2;
            scroll = Draw.clamp((lmy - grab[0] - top) / (vh - th), 0, 1) * max;
            scrollShown = scroll;
        };
        float bw = 3 + 3 * hv;
        Draw.rrect(g, W - 9.5f - bw / 2, ty, bw, th, bw / 2, white(0.35f + 0.35f * hv));
    }

    private void drawRow(GuiGraphicsExtractor g, Track t, List<Track> ctx, float x, float y, float w, float h) {
        boolean cur = t == engine.current();
        boolean playing = cur && engine.isPlaying();
        String id = "row" + t.id;
        spot(x, y, w, h, t, openPlaylist);
        chip(id, x, y, w, h, 14, false, () -> playTrack(t, ctx), null);
        flipCover(t, x + 6, y + (h - 36) / 2, 36, 1f);
        float tx = x + 50, maxTx = w - 50 - 100;
        Draw.text(g, Draw.ellipsize(t.name, maxTx), tx, y + 9, white(0.98f));
        // the line under the name is the progress of the track
        float ly = y + 25, lw = maxTx;
        Draw.rrect(g, tx, ly, lw, 3, 1.5f, white(0.18f));
        if (cur && t.durationMs > 0) {
            float f = Draw.clamp((float) engine.positionMs() / t.durationMs, 0, 1);
            if (f > 0) Draw.rrect(g, tx, ly, Math.max(3, lw * f), 3, 1.5f, Draw.rgba(accent(), 0.95f * alpha));
        }
        Draw.text(g, fmt(t.durationMs), tx, y + 31, white(0.55f));

        boolean fav = cfg.isFavorite(t.id);
        bareIcon(id + "f", x + w - 80, y + h / 2, 24, Icon.HEART, 13, fav ? Draw.rgba(0xFF5C8A, alpha) : white(0.35f), fav ? Draw.rgba(0xFF8AAC, alpha) : white(0.8f),
                () -> favorite(t, x + w - 80, y + h / 2), t(fav ? "fav_remove" : "fav_add"));
        bareIcon(id + "p", x + w - 54, y + h / 2, 24, Icon.PLUS, 14, white(0.6f), white(1f),
                () -> { popupTrack = t; popupX = x + w - 54; popupY = y + h / 2 + 10; }, t("add_pl"));
        float hvp = chip(id + "b", x + w - 38, y + h / 2 - 15, 30, 30, 15, false, () -> playTrack(t, ctx), t(playing ? "pause" : "play"));
        icon(playing ? Icon.PAUSE : Icon.PLAY, x + w - 23, y + h / 2, 12, white(0.95f));
    }

    private void drawCard(GuiGraphicsExtractor g, Track t, List<Track> ctx, float x, float y, float w, float h) {
        boolean cur = t == engine.current();
        boolean playing = cur && engine.isPlaying();
        String id = "card" + t.id;
        spot(x, y, w, h, t, openPlaylist);
        chip(id, x, y, w, h, 14, false, () -> playTrack(t, ctx), null);
        float cs = 76;
        flipCover(t, x + (w - cs) / 2, y + 8, cs, 1f);
        float ix = x + (w - cs) / 2;
        boolean fav = cfg.isFavorite(t.id);
        bareIcon(id + "f", ix + cs - 8, y + 16, 18, Icon.HEART, 11, fav ? Draw.rgba(0xFF5C8A, alpha) : white(0.55f), fav ? Draw.rgba(0xFF8AAC, alpha) : white(1f),
                () -> favorite(t, ix + cs - 8, y + 16), t(fav ? "fav_remove" : "fav_add"));
        bareIcon(id + "p", ix + 8, y + 16, 18, Icon.PLUS, 11, white(0.75f), white(1f),
                () -> { popupTrack = t; popupX = ix + 8; popupY = y + 28; }, t("add_pl"));
        Draw.textCentered(g, Draw.ellipsize(t.name, w - 14), x + w / 2, y + 90, white(0.98f));
        float lw = w - 24;
        Draw.rrect(g, x + 12, y + 102, lw, 3, 1.5f, white(0.18f));
        if (cur && t.durationMs > 0) {
            float f = Draw.clamp((float) engine.positionMs() / t.durationMs, 0, 1);
            if (f > 0) Draw.rrect(g, x + 12, y + 102, Math.max(3, lw * f), 3, 1.5f, Draw.rgba(accent(), 0.95f * alpha));
        }
        float cy = y + 116;
        bareIcon(id + "pr", x + w / 2 - 34, cy, 22, Icon.PREV, 11, white(0.7f), white(1f), engine::prev, t("prev"));
        float hvp = chip(id + "b", x + w / 2 - 11, cy - 11, 22, 22, 11, false, () -> playTrack(t, ctx), t(playing ? "pause" : "play"));
        icon(playing ? Icon.PAUSE : Icon.PLAY, x + w / 2, cy, 10, white(0.95f));
        bareIcon(id + "nx", x + w / 2 + 34, cy, 22, Icon.NEXT, 11, white(0.7f), white(1f), engine::next, t("next"));
    }

    // ------------------------------------------------------------------ popup: add a track to a playlist

    private void drawPopup(GuiGraphicsExtractor g) {
        sg = g;
        Track t = popupTrack;
        List<String> names = new ArrayList<>(cfg.playlists.keySet());
        float w = 170, rowH = 24;
        float h = names.isEmpty() ? 34 : names.size() * rowH + 10;
        h = Math.min(h, 150);
        float x = Draw.clamp(popupX - w + 14, 8, W - w - 8), y = Draw.clamp(popupY, 8, H - h - 8);
        boolean saved = inter;
        inter = phase == Phase.IDLE;
        // click outside closes it
        Hit bg = hit(0, 0, W, H, () -> popupTrack = null, null);
        for (int i = 1; i <= 3; i++) Draw.rrect(g, x - i, y - i + 2, w + 2 * i, h + 2 * i, 12 + i, Draw.rgba(0, 0.06f * alpha));
        Draw.rrect(g, x, y, w, h, 12, Draw.rgba(0x23314F, 0.96f * alpha), Draw.rgba(0x121A2C, 0.96f * alpha));
        Draw.outline(g, x, y, w, h, 12, white(0.5f), white(0.12f));
        hit(x, y, w, h, () -> { }, null);
        if (names.isEmpty()) {
            Draw.textCentered(g, t("make_pl_first"), x + w / 2, y + 13, white(0.75f));
        } else {
            float cy = y + 5;
            for (String n : names) {
                if (cy + rowH > y + h) break;
                List<String> ids = cfg.playlists.get(n);
                boolean in = ids != null && ids.contains(t.id);
                float hv = chip("pp" + n, x + 5, cy, w - 10, rowH - 2, 9, in, () -> {
                    List<String> l = cfg.playlists.computeIfAbsent(n, k -> new ArrayList<>());
                    if (!l.remove(t.id)) l.add(t.id);
                    Config.save();
                }, null);
                Draw.text(g, Draw.ellipsize(n, w - 40), x + 12, cy + 8, white(0.95f));
                if (in) Draw.textRight(g, "+", x + w - 12, cy + 8, white(1f));
                cy += rowH;
            }
        }
        inter = saved;
    }

    // ------------------------------------------------------------------ PLAYLISTS page

    private void header(GuiGraphicsExtractor g, String title) {
        iconButton("back", 29, 27, 30, Icon.BACK, 16, () -> {
            if (assigning >= 0) { assigning = -1; scroll = scrollShown = 0; }
            else if (page == Page.PLAYLISTS && openPlaylist != null) { openPlaylist = null; scroll = scrollShown = 0; }
            else goTo(Page.MAIN);
        }, t("back"), false);
        Draw.text(g, title, 52, 23, white(1f));
    }

    private List<Track> tracksOf(String name) {
        List<Track> out = new ArrayList<>();
        List<String> ids = "\u0000fav".equals(name) ? cfg.favorites : cfg.playlists.get(name);
        if (ids == null) return out;
        for (String id : ids) {
            Track t = Library.byId(id);
            if (t != null) out.add(t);
        }
        return out;
    }

    private void drawPlaylists(GuiGraphicsExtractor g) {
        sg = g;
        if (openPlaylist != null) { drawPlaylistTracks(g); return; }
        header(g, t("playlists"));
        iconButton("newpl", W - 29, 27, 30, Icon.PLUS, 16, () -> { creating = true; newName = ""; }, t("new_playlist"), creating);
        float top = 52, bottom = H - 14;
        viewTop = top;
        viewBottom = bottom;
        List<String> names = new ArrayList<>();
        names.add("\u0000fav");
        names.add("\u0000all");
        names.addAll(cfg.playlists.keySet());
        float rowH = 42, gap = 6;
        float y0 = top + 2;
        if (creating) {
            float w = W - 28;
            Draw.rrect(g, 14, y0, w, 36, 13, white(0.10f), white(0.05f));
            Draw.outline(g, 14, y0, w, 36, 13, Draw.rgba(accent(), 0.9f * alpha), white(0.1f));
            String shownN = newName.isEmpty() ? t("playlist_name") : newName;
            Draw.text(g, Draw.ellipsize(shownN, w - 110), 26, y0 + 14, white(newName.isEmpty() ? 0.45f : 0.98f));
            if (((int) (time * 2)) % 2 == 0) {
                int cxp = Math.round(26 + (newName.isEmpty() ? 0 : Draw.width(Draw.ellipsize(newName, w - 110))));
                g.fill(cxp, Math.round(y0 + 12), cxp + 1, Math.round(y0 + 25), white(0.9f));
            }
            textButton("mk", 14 + w - 86, y0 + 5, 78, 26, t("create"), this::createPlaylist, null);
            y0 += 42;
        }
        contentH = names.size() * (rowH + gap) + (creating ? 42 : 0);
        float maxScroll = Math.max(0, contentH - (bottom - top));
        scroll = Draw.clamp(scroll, 0, maxScroll);
        g.enableScissor(8, Math.round(top), W - 8, Math.round(bottom));
        float[] oc = clip;
        clip = new float[]{8, top, W - 8, bottom};
        for (int i = 0; i < names.size(); i++) {
            String n = names.get(i);
            float y = y0 + i * (rowH + gap) - (creating ? 0 : 0) - scrollShown;
            if (y + rowH < top || y > bottom) continue;
            boolean virtual = n.startsWith("\u0000");
            String title = n.equals("\u0000fav") ? t("favorites") : n.equals("\u0000all") ? t("all_tracks") : n;
            List<Track> tr = n.equals("\u0000all") ? Library.tracks() : tracksOf(n);
            float w = W - 28 - (maxScroll > 0 ? 6 : 0);
            spot(14, y, w, rowH, null, n);
            chip("pl" + n, 14, y, w, rowH, 14, false, () -> { openPlaylist = n; scroll = scrollShown = 0; }, null);
            if (n.equals("\u0000fav")) icon(Icon.HEART, 36, y + rowH / 2, 15, Draw.rgba(0xFF5C8A, alpha));
            else icon(Icon.PLAYLIST, 36, y + rowH / 2, 16, white(0.8f));
            Draw.text(g, Draw.ellipsize(title, w - 150), 56, y + 10, white(0.98f));
            Draw.text(g, tr.size() + " " + t("tracks"), 56, y + 23, white(0.5f));
            float bx = 14 + w - 36;
            float hv = chip("plp" + n, bx, y + 6, 30, 30, 15, false, () -> { if (!tr.isEmpty()) engine.play(tr.get(0), tr); }, t("play_all"));
            icon(Icon.PLAY, bx + 15 + 1, y + 21, 12, white(0.95f));
            if (!virtual) {
                bareIcon("pld" + n, bx - 26, y + rowH / 2, 24, Icon.CROSS, 11, white(0.45f), Draw.rgba(0xFF6B6B, alpha), () -> {
                    cfg.playlists.remove(n);
                    Config.save();
                }, t("delete"));
            }
        }
        clip = oc;
        g.disableScissor();
        scrollbar(g, top, bottom);
    }

    private void createPlaylist() {
        String n = newName.trim();
        if (n.isEmpty() || cfg.playlists.containsKey(n)) return;
        cfg.playlists.put(n, new ArrayList<>());
        Config.save();
        creating = false;
        newName = "";
    }

    private void drawPlaylistTracks(GuiGraphicsExtractor g) {
        String n = openPlaylist;
        String title = n.equals("\u0000fav") ? t("favorites") : n.equals("\u0000all") ? t("all_tracks") : n;
        header(g, Draw.ellipsize(title, W - 150));
        List<Track> list = n.equals("\u0000all") ? Library.tracks() : tracksOf(n);
        float hvp = chip("plall", W - 29 - 15, 12, 30, 30, 15, true, () -> { if (!list.isEmpty()) engine.play(list.get(0), list); }, t("play_all"));
        icon(Icon.PLAY, W - 29 + 1, 27, 13, white(1f));
        drawTrackArea(g, 52, H - 14, list, false);
    }

    // ------------------------------------------------------------------ SETTINGS page

    private void drawSettings(GuiGraphicsExtractor g) {
        sg = g;
        if (assigning >= 0) { drawHotkeyPicker(g); return; }
        header(g, t("settings"));
        float top = 52, bottom = H - 14;
        viewTop = top;
        viewBottom = bottom;
        float rowH = 34;
        float y = top + 2 - scrollShown;
        float x0 = 20, cx = 232, cw = W - 20 - cx - 6;
        g.enableScissor(8, Math.round(top), W - 8, Math.round(bottom));
        float[] oc = clip;
        clip = new float[]{8, top, W - 8, bottom};
        float start = y;

        y = section(g, "sec_graphics", y);
        // side
        Draw.text(g, t("s_side"), x0, y + 11, white(0.95f));
        String[] sides = {"right", "left", "top", "bottom"};
        int si = java.util.Arrays.asList(sides).indexOf(cfg.side);
        segmented("side", cx, y + 6, cw, new String[]{t("side_right"), t("side_left"), t("side_top"), t("side_bottom")}, Math.max(0, si), i -> { cfg.side = sides[i]; Config.save(); }, t("tip_side"));
        y += rowH;

        y = sliderRow(g, "sz", t("s_size"), t("tip_size"), x0, cx, cw, y, rowH, 0.5f, 1.6f, cfg.menuScale, v -> cfg.menuScale = v, v -> Math.round(v * 100) + "%");
        y = sliderRow(g, "op", t("s_opacity"), t("tip_opacity"), x0, cx, cw, y, rowH, 0f, 0.9f, 1f - cfg.opacity, v -> cfg.opacity = 1f - v, v -> Math.round(v * 100) + "%");
        Draw.text(g, t("s_theme"), x0, y + 11, white(0.95f));
        String[] themes = new String[Glass.NAMES.length];
        for (int i = 0; i < themes.length; i++) themes[i] = t(Glass.NAMES[i]);
        segmented("theme", cx, y + 6, cw, themes, Glass.theme(), i -> { cfg.theme = i; cfg.accent = Glass.ACCENTS[i]; Config.save(); }, t("tip_theme"));
        y += rowH;
        y = toggleRow(g, "live", t("s_live"), t("tip_live"), x0, cx, y, rowH, cfg.live, () -> { cfg.live = !cfg.live; Config.save(); });
        y = toggleRow(g, "beat", t("s_beat"), t("tip_beat"), x0, cx, y, rowH, cfg.beat, () -> { cfg.beat = !cfg.beat; Config.save(); });
        y = sliderRow(g, "cr", t("s_corner"), t("tip_corner"), x0, cx, cw, y, rowH, 4f, 22f, cfg.corner, v -> cfg.corner = v, v -> Math.round(v) + "");
        y = sliderRow(g, "an", t("s_anim"), t("tip_anim"), x0, cx, cw, y, rowH, 0.5f, 2f, cfg.animSpeed, v -> cfg.animSpeed = v, v -> String.format(Locale.ROOT, "%.1fx", v));

        // accent colour
        Draw.text(g, t("s_color"), x0, y + 11, white(0.95f));
        for (int i = 0; i < PALETTE.length; i++) {
            int col = PALETTE[i];
            float sx = cx + i * (cw / PALETTE.length) + 2, sy = y + 8;
            boolean sel = (cfg.accent & 0xFFFFFF) == col;
            boolean ov = over(sx - 2, sy - 2, 22, 22);
            float hv = anim("sw" + i, ov ? 1 : 0, 14);
            float sel01 = anim("sws" + i, sel ? 1 : 0, 14);
            hit(sx - 2, sy - 2, 22, 22, () -> { cfg.accent = col; Config.save(); }, t("tip_color"));
            float r = 9 + hv * 1.5f;
            if (sel01 > 0.02f) Draw.rrect(g, sx + 8 - r - 3 * sel01, sy + 8 - r - 3 * sel01, 2 * (r + 3 * sel01), 2 * (r + 3 * sel01), r + 3 * sel01, white(0.5f * sel01), white(0.5f * sel01));
            Draw.rrect(g, sx + 8 - r, sy + 8 - r, 2 * r, 2 * r, r, Draw.rgba(col, alpha), Draw.rgba(Draw.lerp(0xFF000000 | col, 0xFF000000, 0.35f), alpha));
        }
        y += rowH;

        y = toggleRow(g, "bl", t("s_blur"), t("tip_blur"), x0, cx, y, rowH, cfg.blur, () -> { cfg.blur = !cfg.blur; Config.save(); });

        y = section(g, "sec_sound", y);
        y = sliderRow(g, "gv", t("s_game_vol"), t("tip_game_vol"), x0, cx, cw, y, rowH, 0f, 1f, gameVolume(), this::setGameVolume, v -> Math.round(v * 100) + "%");
        y = toggleRow(g, "lo", t("s_local"), t("tip_local"), x0, cx, y, rowH, cfg.local, () -> { cfg.local = !cfg.local; Config.save(); });
        y = sliderRow(g, "lv", t("s_local_vol"), t("tip_local_vol"), x0, cx, cw, y, rowH, 0f, 1f, cfg.localVolume, v -> cfg.localVolume = v, v -> Math.round(v * 100) + "%");
        y = toggleRow(g, "vo", t("s_voice"), t("tip_voice"), x0, cx, y, rowH, cfg.voice, () -> { cfg.voice = !cfg.voice; Config.save(); });
        y = sliderRow(g, "vv", t("s_voice_vol"), t("tip_voice_vol"), x0, cx, cw, y, rowH, 0f, 1f, cfg.voiceVolume, v -> cfg.voiceVolume = v, v -> Math.round(v * 100) + "%");
        y = sliderRow(g, "cf", t("s_cross"), t("tip_cross"), x0, cx, cw, y, rowH, 0f, 4f, cfg.crossfade, v -> cfg.crossfade = v, v -> String.format(Locale.ROOT, "%.1f", v) + t("sec"));

        y = toggleRow(g, "dk", t("s_duck"), t("tip_duck"), x0, cx, y, rowH, cfg.duck, () -> { cfg.duck = !cfg.duck; Config.save(); });

        y = section(g, "sec_card", y);
        y = toggleRow(g, "hud", t("s_hud"), t("tip_hud"), x0, cx, y, rowH, cfg.hud, () -> { cfg.hud = !cfg.hud; Config.save(); });
        y = sliderRow(g, "hc", t("s_card_sec"), t("tip_card_sec"), x0, cx, cw, y, rowH, 1f, 15f, cfg.hudCardSec, v -> cfg.hudCardSec = Math.round(v), v -> Math.round(v) + t("sec"));
        y = sliderRow(g, "hs", t("s_square_sec"), t("tip_square_sec"), x0, cx, cw, y, rowH, 3f, 61f, cfg.hudSquareSec, v -> cfg.hudSquareSec = Math.round(v), v -> v > 60 ? t("whole_track") : Math.round(v) + t("sec"));

        y = section(g, "sec_keys", y);
        for (int k = 1; k <= 10; k++) {
            int d = k % 10;
            String id = cfg.hotkeys.get(String.valueOf(d));
            Track tr = id == null ? null : Library.byId(id);
            Draw.text(g, "Alt + " + d, x0, y + 9, white(0.95f));
            String label = tr == null ? t("not_set") : Draw.ellipsize(tr.name, W - 100 - 36);
            textButton("hk" + d, 90, y + 2, W - 90 - 22, 22, label, () -> { assigning = d; scroll = scrollShown = 0; }, t("tip_hotkey"));
            y += 28;
        }
        y += 6;

        y = section(g, "sec_other", y);
        Draw.text(g, t("s_lang"), x0, y + 11, white(0.95f));
        String[] langs = {"auto", "ru", "en"};
        int li = Math.max(0, java.util.Arrays.asList(langs).indexOf(cfg.lang));
        segmented("lang", cx, y + 6, cw, new String[]{t("lang_auto"), "Русский", "English"}, li, i -> { cfg.lang = langs[i]; Config.save(); }, t("tip_lang"));
        y += rowH;

        float bw = (W - 40 - 8) / 2f;
        textButton("tour", 20, y + 4, W - 40, 28, t("show_guide"), () -> { guide = 0; goTo(Page.MAIN); }, t("tip_guide"));
        y += 34;
        textButton("addmp3", 20, y + 4, bw, 28, t("add_mp3"), this::openFolder, t("tip_add_mp3"));
        textButton("refresh", 20 + bw + 8, y + 4, bw, 28, t("refresh"), Library::refresh, t("tip_refresh"));
        y += 40;
        Draw.text(g, Draw.ellipsize(t("folder_is") + " " + Library.dir(), W - 40), 20, y, white(0.4f));
        y += 16;
        Draw.text(g, "Проверка звука / sound check: " + engine.diagnostics(), 20, y, white(0.6f));
        y += 16;
        Draw.text(g, Draw.ellipsize(t(engine.voiceStatus()), W - 40), 20, y, white(0.6f));
        y += 16;

        contentH = y - start + 6;
        clip = oc;
        g.disableScissor();
        scroll = Draw.clamp(scroll, 0, Math.max(0, contentH - (bottom - top)));
        scrollbar(g, top, bottom);
    }

    private float section(GuiGraphicsExtractor g, String key, float y) {
        Draw.text(g, t(key), 20, y + 8, Draw.rgba(accent(), alpha));
        float from = 20 + Draw.width(t(key)) + 8;
        Draw.rrect(g, from, y + 11.5f, W - 26 - from, 1, 0, white(0.22f));
        return y + 26;
    }

    private void drawHotkeyPicker(GuiGraphicsExtractor g) {
        int digit = assigning;
        String key = String.valueOf(digit);
        header(g, t("pick_for") + " Alt + " + digit);
        float top = 52, bottom = H - 14;
        viewTop = top;
        viewBottom = bottom;
        List<Track> list = Library.tracks();
        contentH = (list.size() + 1) * 30 + 2;
        scroll = Draw.clamp(scroll, 0, Math.max(0, contentH - (bottom - top)));
        g.enableScissor(8, Math.round(top), W - 8, Math.round(bottom));
        float[] oc = clip;
        clip = new float[]{8, top, W - 8, bottom};
        String chosen = cfg.hotkeys.get(key);
        for (int i = 0; i <= list.size(); i++) {
            float y = top + 2 + i * 30 - scrollShown;
            if (y + 26 < top || y > bottom) continue;
            Track tr = i == 0 ? null : list.get(i - 1);
            boolean sel = tr == null ? chosen == null : tr.id.equals(chosen);
            chip("pk" + i, 14, y, W - 36, 26, 11, sel, () -> {
                if (tr == null) cfg.hotkeys.remove(key); else cfg.hotkeys.put(key, tr.id);
                Config.save();
                assigning = -1;
                scroll = scrollShown = 0;
            }, null);
            Draw.text(g, tr == null ? t("not_set") : Draw.ellipsize(tr.name, W - 60), 26, y + 9, white(0.97f));
        }
        clip = oc;
        g.disableScissor();
        scrollbar(g, top, bottom);
    }

    private static float gameVolume() {
        return Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.MASTER);
    }

    private void setGameVolume(float v) {
        Minecraft.getInstance().options.getSoundSourceOptionInstance(SoundSource.MASTER).set((double) v);
        gameVolumeChanged = true;
    }

    private boolean gameVolumeChanged;

    private float sliderRow(GuiGraphicsExtractor g, String id, String label, String tip, float x0, float cx, float cw, float y, float rowH,
                            float min, float max, float cur, Consumer<Float> set, java.util.function.Function<Float, String> fmt) {
        Draw.text(g, label, x0, y + 5, white(0.95f));
        Draw.text(g, fmt.apply(cur), x0, y + 17, white(0.5f));
        slider(id, cx, y + 6, cw, (cur - min) / (max - min), v -> { set.accept(min + v * (max - min)); }, tip);
        return y + rowH;
    }

    private float toggleRow(GuiGraphicsExtractor g, String id, String label, String tip, float x0, float cx, float y, float rowH, boolean on, Runnable flip) {
        Draw.text(g, Draw.ellipsize(label, cx - x0 - 8), x0, y + 11, white(0.95f));
        toggle(id, cx, y + 6, on, flip, tip);
        return y + rowH;
    }

    private void openFolder() {
        try {
            java.nio.file.Files.createDirectories(Library.dir());
            Object os = Util.getPlatform();
            try {
                os.getClass().getMethod("openPath", java.nio.file.Path.class).invoke(os, Library.dir());
            } catch (NoSuchMethodException e) {           // 26.3 opens links through SDL
                Class.forName("org.lwjgl.sdl.SDLMisc").getMethod("SDL_OpenURL", CharSequence.class)
                        .invoke(null, Library.dir().toUri().toString());
            }
        } catch (Throwable e) {
            LiquidMusic.LOG.warn("Could not open the folder", e);
        }
        toast(t("folder_is") + " " + Library.dir());
    }

    // ------------------------------------------------------------------ dropped files

    private void spot(float x, float y, float w, float h, Track t, String playlist) {
        if (clip != null) {
            float x0 = Math.max(x, clip[0]), y0 = Math.max(y, clip[1]), x1 = Math.min(x + w, clip[2]), y1 = Math.min(y + h, clip[3]);
            if (x1 <= x0 || y1 <= y0) return;
            x = x0; y = y0; w = x1 - x0; h = y1 - y0;
        }
        spots.add(new Spot(x, y, w, h, t, playlist));
    }

    @Override
    public void onFilesDrop(List<java.nio.file.Path> files) {
        Minecraft mc = Minecraft.getInstance();
        var win = mc.getWindow();
        updateMouse(mc.mouseHandler.xpos() * win.getGuiScaledWidth() / win.getScreenWidth(),
                mc.mouseHandler.ypos() * win.getGuiScaledHeight() / win.getScreenHeight());
        dropAt(files, lmx, lmy);
    }

    /** x and y are in panel coordinates */
    void dropAt(List<java.nio.file.Path> files, float x, float y) {
        Spot target = null;
        for (Spot s : spots) if (x >= s.x && x < s.x + s.w && y >= s.y && y < s.y + s.h) target = s;
        // a playlist that can be written to: the row under the mouse, or the one that is open
        String into = target != null && target.playlist != null ? target.playlist : page == Page.PLAYLISTS ? openPlaylist : null;
        int added = 0, failed = 0;
        String covered = null;
        for (java.nio.file.Path p : files) {
            String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
            try {
                if (name.endsWith(".mp3")) {
                    String id = Library.add(p);
                    if ("\u0000fav".equals(into)) {
                        if (!cfg.isFavorite(id)) cfg.favorites.add(id);
                    } else if (into != null && cfg.playlists.containsKey(into)) {
                        List<String> ids = cfg.playlists.get(into);
                        if (!ids.contains(id)) ids.add(id);
                    }
                    added++;
                } else if ((name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg")) && target != null && target.track != null) {
                    if (Library.setCover(target.track, p)) covered = target.track.name; else failed++;
                } else failed++;
            } catch (Exception e) {
                LiquidMusic.LOG.warn("Could not take the dropped file", e);
                failed++;
            }
        }
        if (added > 0) {
            Config.save();
            Library.refresh();
            listSince = time;
            boolean named = into != null && !into.startsWith("\u0000");
            toast(t("added") + " " + added + (named ? " → " + into : ""));
        } else if (covered != null) toast(t("cover_set") + " " + covered);
        else if (failed > 0) toast(t("drop_bad"));
    }

    // ------------------------------------------------------------------ first-run tour

    private static final int GUIDE_STEPS = 9;

    private float[] guideHole(int step) {
        return switch (step) {
            case 1 -> new float[]{12, 10, 102, 34};
            case 2 -> new float[]{W - 14 - 126, 10, 126, 34};
            case 3 -> new float[]{114, 10, W - 14 - 126 - 8 - 112, 34};
            case 4, 7 -> new float[]{10, 50, W - 20, H - 108};
            case 5 -> new float[]{W - 102, H - 56, 92, 24};
            case 6 -> new float[]{10, H - 31, W - 20, 19};
            default -> null;
        };
    }

    void startGuide(int step) { guide = step; }

    private void endGuide() {
        guide = -1;
        cfg.guideSeen = true;
        Config.save();
    }

    private void drawGuide(GuiGraphicsExtractor g) {
        sg = g;
        inter = true;
        hit(0, 0, W, H, () -> { }, null);                       // nothing below can be clicked
        float[] hole = guideHole(guide);
        int dim = Draw.rgba(0x050814, 0.62f * alpha);
        if (hole == null) Draw.rrect(g, 0, 0, W, H, cfg.corner + 6, dim);
        else {
            float hx = hole[0], hy = hole[1], hw = hole[2], hh = hole[3];
            Draw.rrect(g, 2, 2, W - 4, hy - 2, 0, dim);
            Draw.rrect(g, 2, hy + hh, W - 4, H - 2 - hy - hh, 0, dim);
            Draw.rrect(g, 2, hy, hx - 2, hh, 0, dim);
            Draw.rrect(g, hx + hw, hy, W - 2 - hx - hw, hh, 0, dim);
            float pulse = 0.6f + 0.4f * (float) Math.sin(time * 4);
            Draw.outline(g, hx, hy, hw, hh, 10, Draw.rgba(accent(), pulse * alpha), Draw.rgba(accent(), pulse * alpha));
        }
        float bw = 320;
        List<String> lines = wrap(t("guide" + guide), bw - 28);
        float bh = 52 + lines.size() * 12;
        float bx = (W - bw) / 2;
        float by = hole == null ? (H - bh) / 2 : hole[1] + hole[3] / 2 < H / 2f ? Math.min(H - bh - 8, hole[1] + hole[3] + 8) : Math.max(8, hole[1] - bh - 8);
        if (guide == 4 || guide == 7) by = H - bh - 8;
        Draw.rrect(g, bx, by, bw, bh, 14, Draw.rgba(0x2A3560, 0.97f * alpha), Draw.rgba(0x161D38, 0.97f * alpha));
        Draw.outline(g, bx, by, bw, bh, 14, white(0.7f), white(0.18f));
        float ty = by + 11;
        for (String line : lines) {
            Draw.text(g, line, bx + 14, ty, white(0.97f));
            ty += 12;
        }
        float btn = by + bh - 30;
        Draw.text(g, (guide + 1) + " / " + GUIDE_STEPS, bx + 14, btn + 7, white(0.55f));
        textButton("gskip", bx + bw - 232, btn, 80, 22, t("skip"), this::endGuide, null);
        if (guide > 0) textButton("gback", bx + bw - 146, btn, 60, 22, t("back"), () -> guide--, null);
        textButton("gnext", bx + bw - 80, btn, 70, 22, t(guide == GUIDE_STEPS - 1 ? "done" : "further"), () -> {
            if (guide >= GUIDE_STEPS - 1) endGuide(); else guide++;
        }, null);
    }

    private static List<String> wrap(String s, float max) {
        List<String> out = new ArrayList<>();
        String line = "";
        for (String word : s.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (Draw.width(next) > max && !line.isEmpty()) {
                out.add(line);
                line = word;
            } else line = next;
        }
        if (!line.isEmpty()) out.add(line);
        return out;
    }

    // ------------------------------------------------------------------ input

    private Hit findHit() {
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (lmx < h.x || lmx >= h.x + h.w || lmy < h.y || lmy >= h.y + h.h) continue;
            if (h.clip != null && (lmx < h.clip[0] || lmx >= h.clip[2] || lmy < h.clip[1] || lmy >= h.clip[3])) continue;
            if (h.click == null && h.drag == null) continue;
            return h;
        }
        return null;
    }

    private void updateMouse(double mx, double my) {
        lmx = (float) ((mx - px) / sc + W / 2f);
        lmy = (float) ((my - py) / sc + H / 2f);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
        if (!inter) return true;
        updateMouse(e.x(), e.y());
        if (e.button() != 0) return true;
        Hit h = findHit();
        boolean insidePanel = lmx >= 0 && lmx < W && lmy >= 0 && lmy < H;
        if (h == null) {
            searchFocus = false;
            creating = creating && insidePanel;
            if (popupTrack != null) popupTrack = null;
            else if (!insidePanel) startClose();
            return true;
        }
        searchFocus = false;                                  // the search field turns it back on in its own click
        if (h.click != null && h.id != null) {
            pressId = h.id;
            pressT = 0;
            pressX = lmx;
            pressY = lmy;
        }
        if (h.drag != null) {
            dragging = h;
            dragId = h.id;
            h.drag.accept(lmx);
        }
        if (h.click != null) h.click.run();
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (dragging != null) {
            updateMouse(e.x(), e.y());
            dragging.drag.accept(lmx);
            return true;
        }
        return super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        if (dragging != null) {
            Hit h = dragging;
            dragging = null;
            dragId = null;
            if (h.release != null) h.release.run();
            Config.save();
            return true;
        }
        return super.mouseReleased(e);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (!inter || guide >= 0 && page == Page.MAIN) return true;
        updateMouse(mx, my);
        if (lmx >= 0 && lmx < W && lmy >= viewTop && lmy < viewBottom) {
            float maxScroll = Math.max(0, contentH - (viewBottom - viewTop));
            scroll = Draw.clamp(scroll - (float) sy * 34f, 0, maxScroll);
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        int key = e.key();
        if (key == InputConstants.KEY_ESCAPE) {                                   // escape
            if (guide >= 0) endGuide();
            else if (popupTrack != null) popupTrack = null;
            else if (assigning >= 0) assigning = -1;
            else if (searchFocus) searchFocus = false;
            else if (creating) creating = false;
            else startClose();
            return true;
        }
        if (!searchFocus && !creating && LiquidMusic.menuKey != null && LiquidMusic.menuKey.matches(e)) {
            startClose();
            return true;
        }
        if (searchFocus || creating) {
            if (key == InputConstants.KEY_BACKSPACE) {                               // backspace
                if (searchFocus && !query.isEmpty()) { query = query.substring(0, query.length() - 1); scroll = 0; }
                else if (creating && !newName.isEmpty()) newName = newName.substring(0, newName.length() - 1);
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {                 // enter
                if (creating) createPlaylist(); else searchFocus = false;
                return true;
            }
        }
        return super.keyPressed(e);
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        if (!searchFocus && !creating) return super.charTyped(e);
        int cp = e.codepoint();
        if (Character.isISOControl(cp)) return true;
        String s = e.codepointAsString();
        if (searchFocus) { if (query.length() < 40) { query += s; scroll = 0; } }
        else if (newName.length() < 28) newName += s;
        return true;
    }
}
