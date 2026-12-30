package ru.itemlook;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;

/** Easing curves, per-element hover/press state and scaling around a centre. */
final class Anim {
    private Anim() { }

    static boolean on() { return ItemLook.get("visuals.animations", 1) != 0; }
    static float since(long t) { return (System.nanoTime() - t) / 1e9f; }

    /** 0..1 progress of an intro that starts after delay seconds; 1 when animations are off */
    static float at(long start, float delay, float length) {
        return on() ? Math.max(0, Math.min(1, (since(start) - delay) / length)) : 1;
    }

    static float out(float t) { float u = 1 - t; return 1 - u * u * u; }

    /** overshoots and settles */
    static float back(float t) {
        float u = t - 1;
        return 1 + 2.70158f * u * u * u + 1.70158f * u * u;
    }

    /** one soft overshoot (about 6 %) that settles without trembling */
    static float spring(float t) {
        if (t <= 0) return 0;
        if (t >= 1) return 1;
        double u = 1 - Math.exp(-6.5 * t) * (Math.cos(7.5 * t) + 6.5 / 7.5 * Math.sin(7.5 * t));
        // the last bit is blended so that the curve ends exactly at 1
        return (float) (u + (1 - u) * t * t * t);
    }

    private static final Map<String, float[]> STATE = new HashMap<>();   // hover, time of last click
    private static long last = System.nanoTime();
    private static float frame;

    static void frame() {
        long now = System.nanoTime();
        frame = Math.min(.05f, (now - last) / 1e9f);
        last = now;
    }

    static float delta() { return frame; }

    static float hover(String key, boolean over) {
        float[] s = STATE.computeIfAbsent(key, k -> new float[]{0, -10});
        float target = over ? 1 : 0;
        s[0] = on() ? s[0] + (target - s[0]) * Math.min(1, frame * 14) : target;
        return s[0];
    }

    static void press(String key) {
        STATE.computeIfAbsent(key, k -> new float[]{0, -10})[1] = (System.nanoTime() % 1_000_000_000_000L) / 1e9f;
    }

    /** size factor after a click: squeeze, then a small rebound */
    static float squish(String key) {
        float[] s = STATE.get(key);
        if (s == null || !on()) return 1;
        float t = (System.nanoTime() % 1_000_000_000_000L) / 1e9f - s[1];
        if (t < 0 || t > .35f) return 1;
        return 1 - .12f * (float) (Math.sin(t / .35f * Math.PI * 2) * (1 - t / .35f));
    }

    static void push(GuiGraphics g, float cx, float cy, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().scale(scale, scale);
        g.pose().translate(-cx, -cy);
    }

    static void pop(GuiGraphics g) { g.pose().popMatrix(); }
}
