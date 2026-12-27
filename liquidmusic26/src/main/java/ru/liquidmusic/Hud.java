package ru.liquidmusic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Locale;

/**
 * "Now playing" on top of the game: a full card slides in, crumples into a small square with the
 * equalizer and the time left, the square stays for a while and slides off.
 */
public final class Hud {
    private Hud() { }

    private static final float CARD_W = 208, CARD_H = 56, SQ = 60;
    private static final float IN = 0.55f, MORPH = 0.65f, OUT = 0.45f;

    private static Track shown;
    private static int dir = 1;
    private static long start, lastNs;
    private static final float[] bars = new float[Spectrum.BARS];

    /** for the screenshot test: pretend the track started this many seconds ago */
    static void testAge(float seconds) { start = System.nanoTime() - (long) (seconds * 1e9); }

    static void draw(GuiGraphicsExtractor g) {
        Hotkeys.poll(Minecraft.getInstance());
        Config cfg = Config.get();
        AudioEngine engine = AudioEngine.I;
        Track cur = engine.current();
        long now = System.nanoTime();
        float dt = lastNs == 0 ? 0.016f : Math.min(0.05f, (now - lastNs) / 1e9f);
        lastNs = now;
        if (cur != shown) {
            List<Track> ctx = engine.context();
            int a = shown == null ? -1 : ctx.indexOf(shown), b = cur == null ? -1 : ctx.indexOf(cur);
            dir = a >= 0 && b >= 0 && b < a && !(a == ctx.size() - 1 && b == 0) ? -1 : 1;
            shown = cur;
            start = now;
        }
        if (cur == null || !cfg.hud) return;

        float t = (now - start) / 1e9f;
        float morphAt = IN + cfg.hudCardSec;
        boolean forever = cfg.hudSquareSec > 60;
        float outAt = morphAt + MORPH + cfg.hudSquareSec;
        long dur = engine.durationMs(), pos = engine.positionMs();
        boolean over = !engine.isPlaying() && dur > 0 && pos >= dur - 600;
        if ((!forever && t > outAt + OUT) || (forever && over && t > morphAt + MORPH)) return;

        float[] target = engine.spectrum();
        for (int i = 0; i < bars.length; i++) bars[i] += (target[i] - bars[i]) * Math.min(1, dt * (target[i] > bars[i] ? 28 : 9));

        float m = smooth((t - morphAt) / MORPH);
        // the card squashes on the way, as if it were being crumpled
        float squash = (float) Math.sin(Math.PI * m);
        float w = CARD_W + (SQ - CARD_W) * m - 10 * squash;
        float h = CARD_H + (SQ - CARD_H) * m - 9 * squash;

        float hide = forever ? 0 : smooth((t - outAt) / OUT);
        float appear = back(Math.min(1, t / IN));
        int screenW = g.guiWidth();
        float x = screenW - 8 - w + (w + 16) * (1 - appear) + (w + 16) * hide;
        float y = 8 + (SQ - h) / 2;
        var player = Minecraft.getInstance().player;
        if (player != null && !player.getActiveEffects().isEmpty()) y += 50;       // below the effect icons

        Draw.K = (float) Minecraft.getInstance().getWindow().getGuiScale();
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        int accent = cfg.accent & 0xFFFFFF;
        Glass.panel(g, Math.round(w), Math.round(h), 1f, Math.min(cfg.corner, 14) - 4);

        float card = Draw.clamp(1 - m * 2.2f, 0, 1);
        if (card > 0.02f) {
            Identifier id = Library.cover(cur);
            int tw = id.equals(Library.DEFAULT_COVER) ? 256 : Covers.SIZE;
            int cs = Math.round(44 * (1 - 0.5f * m));
            float q = back(Draw.clamp((t - 0.15f) / 0.5f, 0, 1));
            g.pose().pushMatrix();
            g.pose().translate(6 + cs / 2f + dir * cs * 0.7f * (1 - q), h / 2);
            g.pose().scale(Math.max(0.05f, q), 1);
            g.blit(RenderPipelines.GUI_TEXTURED, id, -cs / 2, -cs / 2, 0f, 0f, cs, cs, tw, tw, tw, tw, Draw.rgba(0xFFFFFF, card));
            g.pose().popMatrix();
            Draw.text(g, Draw.ellipsize(cur.name, 100), 56, 11, Draw.rgba(0xFFFFFF, 0.98f * card));
            float frac = dur > 0 ? Draw.clamp((float) pos / dur, 0, 1) : 0;
            Draw.rrect(g, 56, 29, 100, 3, 1.5f, Draw.rgba(0xFFFFFF, 0.2f * card));
            Draw.rrect(g, 56, 29, Math.max(3, 100 * frac), 3, 1.5f, Draw.rgba(accent, card));
            Draw.text(g, time(pos), 56, 37, Draw.rgba(0xFFFFFF, 0.75f * card));
        }

        // the equalizer travels from the right side of the card into the middle of the square
        float eqW = 38 + (44 - 38) * m, eqH = 34;
        float eqX = (CARD_W - 46) * (1 - m) + (SQ - 44) / 2 * m;
        eqX = Math.min(eqX, w - eqW - 6);
        float base = (CARD_H - 11) * (1 - m) + (SQ - 18) * m - 5 * squash;
        float step = eqW / bars.length;
        for (int i = 0; i < bars.length; i++) {
            float bh = 2 + bars[i] * (eqH - 2);
            Draw.rrect(g, eqX + i * step, base - bh, step - 1.4f, bh, 1.3f, Draw.rgba(Draw.lerp(0xFF000000 | accent, 0xFFFFFFFF, 0.35f), 1f), Draw.rgba(accent, 0.9f));
        }
        float sq = Draw.clamp(m * 2.2f - 1.2f, 0, 1);
        if (sq > 0.02f) Draw.textCentered(g, time(dur > 0 ? dur - pos : pos), w / 2, h - 13, Draw.rgba(0xFFFFFF, 0.9f * sq));
        g.pose().popMatrix();
    }

    private static float smooth(float v) {
        v = Draw.clamp(v, 0, 1);
        return v * v * (3 - 2 * v);
    }

    /** eases in with a small overshoot */
    private static float back(float v) {
        float u = v - 1;
        return 1 + u * u * (2.4f * u + 1.4f);
    }

    private static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        return (s / 60) + ":" + String.format(Locale.ROOT, "%02d", s % 60);
    }
}
