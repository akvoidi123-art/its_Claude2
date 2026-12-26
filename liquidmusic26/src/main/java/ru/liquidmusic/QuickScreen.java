package ru.liquidmusic;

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
import java.util.List;
import java.util.Locale;

/** Compact "pick one track" list: type to search, arrows or mouse to choose, Enter or click to play. */
public final class QuickScreen extends Screen {
    private static final int W = 300, ROW = 30, MAX_ROWS = 7;

    private final Config cfg = Config.get();
    private final AudioEngine engine = AudioEngine.I;
    private float p, pv;
    private boolean closing;
    private long lastNs;
    private float time;
    private String query = "";
    private int sel, first;
    private float px, py, sc = 1, lmx, lmy;
    private int H = 100;

    public QuickScreen() {
        super(Component.literal("Liquid Music"));
    }

    @Override
    protected void init() { Library.refresh(); }

    private boolean typing;

    /** switches the game's text input (keyboard / IME) on or off */
    private void textInput(boolean on) {
        if (on == typing) return;
        typing = on;
        Minecraft.getInstance().onTextInputFocusChange(this, on);
    }

    @Override
    public void removed() {
        textInput(false);
        super.removed();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float pt) { }

    @Override
    public void onClose() { closing = true; }

    private List<Track> shown() {
        List<Track> out = new ArrayList<>();
        String q = query.toLowerCase(Locale.ROOT).trim();
        for (Track t : Library.tracks()) if (q.isEmpty() || t.name.toLowerCase(Locale.ROOT).contains(q)) out.add(t);
        return out;
    }

    private int rows(List<Track> list) { return Math.max(3, Math.min(MAX_ROWS, Library.tracks().size())); }

    private void choose(List<Track> list, int i) {
        if (i < 0 || i >= list.size()) return;
        engine.play(list.get(i), list);
        closing = true;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float pt) {
        long now = System.nanoTime();
        float dt = lastNs == 0 ? 0.016f : Math.min(0.05f, (now - lastNs) / 1e9f);
        lastNs = now;
        time += dt;
        textInput(!closing);
        float target = closing ? 0 : 1;
        float k = closing ? 520 : 190, c = closing ? 44 : 15;
        float h = dt * Math.max(0.3f, cfg.animSpeed) / 4f;
        for (int i = 0; i < 4; i++) { pv += (-k * (p - target) - c * pv) * h; p += pv * h; }
        if (closing && p < 0.04f) { super.onClose(); return; }

        List<Track> list = shown();
        int rows = rows(list);
        H = 12 + 30 + 8 + rows * ROW + 12;
        if (sel >= list.size()) sel = Math.max(0, list.size() - 1);
        if (sel < first) first = sel;
        if (sel >= first + rows) first = sel - rows + 1;
        first = Math.max(0, Math.min(first, Math.max(0, list.size() - rows)));

        if (cfg.blur && p > 0.02f) extractBlurredBackground(g);

        float ax = width / 2f, ay = height / 2f;
        switch (cfg.side) {
            case "left" -> ax = 24;
            case "top" -> ay = 24;
            case "bottom" -> ay = height - 24;
            default -> ax = width - 24;
        }
        px = ax + (width / 2f - ax) * p;
        py = ay + (height / 2f - ay) * p;
        float fit = Math.min(width / (W + 16f), height / (H + 16f));
        float base = Math.min(cfg.menuScale, Math.max(0.35f, fit));
        sc = Math.max(0.02f, base * (0.1f + 0.9f * p));
        float a = Draw.clamp(p * 1.6f, 0, 1);
        lmx = (mx - px) / sc + W / 2f;
        lmy = (my - py) / sc + H / 2f;
        int accent = cfg.accent & 0xFFFFFF;

        float gs = (float) Minecraft.getInstance().getWindow().getGuiScale();
        Draw.K = gs * base;
        g.pose().pushMatrix();
        g.pose().translate(px, py);
        g.pose().scale(sc, sc);
        g.pose().translate(-W / 2f, -H / 2f);
        Draw.glassPanel(g, W, H, a, cfg.opacity, cfg.corner, accent, time);

        // search
        Draw.rrect(g, 12, 12, W - 24, 30, 15, Draw.rgba(0xFFFFFF, 0.08f * a), Draw.rgba(0xFFFFFF, 0.03f * a));
        Draw.outline(g, 12, 12, W - 24, 30, 15, Draw.rgba(accent, 0.9f * a), Draw.rgba(0xFFFFFF, 0.08f * a));
        String shownQ = query.isEmpty() ? I18n.t("search") : query;
        while (Draw.width(shownQ) > W - 24 - 26 && shownQ.length() > 1) shownQ = shownQ.substring(1);
        Draw.text(g, shownQ, 25, 23, Draw.rgba(0xFFFFFF, (query.isEmpty() ? 0.45f : 0.98f) * a));
        if (((int) (time * 2)) % 2 == 0) {
            int cx = 25 + (query.isEmpty() ? 0 : Draw.width(shownQ));
            g.fill(cx, 21, cx + 1, 33, Draw.rgba(0xFFFFFF, 0.9f * a));
        }

        if (list.isEmpty()) {
            Draw.textCentered(g, I18n.t(Library.tracks().isEmpty() ? "no_tracks" : "nothing_found"), W / 2f, 62 + rows * ROW / 2f - 4, Draw.rgba(0xFFFFFF, 0.7f * a));
        }
        for (int r = 0; r < rows; r++) {
            int idx = first + r;
            if (idx >= list.size()) break;
            Track t = list.get(idx);
            float y = 50 + r * ROW;
            boolean hov = idx == sel;
            boolean cur = t == engine.current();
            int c0 = Draw.lerp(Draw.rgba(0xFFFFFF, 0.05f * a), Draw.rgba(accent, 0.5f * a), hov ? 1 : 0);
            Draw.rrect(g, 12, y, W - 24, ROW - 4, 11, c0, Draw.mul(c0, 0.6f));
            if (hov) Draw.outline(g, 12, y, W - 24, ROW - 4, 11, Draw.rgba(0xFFFFFF, 0.45f * a), Draw.rgba(0xFFFFFF, 0.1f * a));
            Identifier id = Library.cover(t);
            int tw = id.equals(Library.DEFAULT_COVER) ? 256 : Covers.SIZE;
            g.blit(RenderPipelines.GUI_TEXTURED, id, 18, Math.round(y + 2), 0f, 0f, 22, 22, tw, tw, tw, tw, Draw.rgba(0xFFFFFF, a));
            Draw.text(g, Draw.ellipsize(t.name, W - 24 - 60 - 30), 48, y + 9, Draw.rgba(0xFFFFFF, 0.97f * a));
            if (cur) Draw.rrect(g, W - 12 - 18, y + 9, 8, 8, 4, Draw.rgba(accent, a));
            Draw.textRight(g, "", W - 20, y + 9, 0);
        }
        g.pose().popMatrix();
        Draw.K = gs;
    }

    private int rowAt() {
        if (lmx < 12 || lmx > W - 12) return -1;
        float r = (lmy - 50) / ROW;
        if (r < 0) return -1;
        return first + (int) r;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
        if (closing || e.button() != 0) return true;
        lmx = (float) ((e.x() - px) / sc + W / 2f);
        lmy = (float) ((e.y() - py) / sc + H / 2f);
        List<Track> list = shown();
        int i = rowAt();
        if (i >= 0 && i < list.size() && i < first + rows(list)) choose(list, i);
        else if (lmx < 0 || lmx > W || lmy < 0 || lmy > H) closing = true;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        List<Track> list = shown();
        int rows = rows(list);
        first = Math.max(0, Math.min(first - (int) Math.signum(sy), Math.max(0, list.size() - rows)));
        if (sel < first) sel = first;
        if (sel >= first + rows) sel = first + rows - 1;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        int key = e.key();
        List<Track> list = shown();
        if (key == InputConstants.KEY_ESCAPE) { closing = true; return true; }
        if (key == InputConstants.KEY_DOWN) { sel = Math.min(list.size() - 1, sel + 1); return true; }
        if (key == InputConstants.KEY_UP) { sel = Math.max(0, sel - 1); return true; }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) { choose(list, sel); return true; }
        if (key == InputConstants.KEY_BACKSPACE) { if (!query.isEmpty()) { query = query.substring(0, query.length() - 1); sel = 0; first = 0; } return true; }
        return super.keyPressed(e);
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        if (Character.isISOControl(e.codepoint())) return true;
        if (query.length() < 40) { query += e.codepointAsString(); sel = 0; first = 0; }
        return true;
    }

    @Override
    public void mouseMoved(double mx, double my) {
        lmx = (float) ((mx - px) / sc + W / 2f);
        lmy = (float) ((my - py) / sc + H / 2f);
        int i = rowAt();
        List<Track> list = shown();
        if (i >= 0 && i < list.size() && i < first + rows(list)) sel = i;
    }
}
