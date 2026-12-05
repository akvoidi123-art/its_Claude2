package ru.voicetext;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** One phrase floating in the world, letter by letter. */
final class Subtitle {
    private static final int FULL_BRIGHT = 0xF000F0;
    /** font units per world block factor: 1 font pixel = BASE * size blocks */
    private static final float BASE = 0.03f;
    private static final int MAX_LINE_CHARS = 22;

    private static final class Letter {
        Component comp;
        float x, y;            // position in font units, relative to the text center
        float vx, vy;          // random scatter direction
        float delay;           // 0..1, when this letter starts to leave
        float order;           // 0..1, dissolve order
        float spin;
    }

    final Vec3 anchor;
    final long bornMs;
    final Config.EffectChoice effect;
    private final List<Letter> letters = new ArrayList<>();
    private long lifeMs;
    private final long fadeMs;
    private int rgbOverride = -1;

    /** marks this phrase as an AI answer: own colour and its own time on screen */
    Subtitle ai(int rgb, long lifeMs) { this.rgbOverride = rgb; this.lifeMs = lifeMs; return this; }

    Subtitle(String text, Vec3 anchor, Config cfg, FontChoiceResolver resolver) {
        Random rnd = new Random();
        this.anchor = anchor;
        this.bornMs = System.currentTimeMillis();
        this.lifeMs = (long) (cfg.lifetime * 1000f);
        this.fadeMs = (long) (cfg.fade * 1000f);
        Config.EffectChoice e = cfg.effect;
        if (e == Config.EffectChoice.RANDOM) {
            Config.EffectChoice[] all = {Config.EffectChoice.SCATTER, Config.EffectChoice.FALL,
                    Config.EffectChoice.FADE, Config.EffectChoice.DISSOLVE};
            e = all[rnd.nextInt(all.length)];
        }
        this.effect = e;

        Style style = Style.EMPTY;
        Identifier fontId = resolver.fontId(cfg.font);
        if (fontId != null) style = style.withFont(new FontDescription.Resource(fontId));

        Font font = Minecraft.getInstance().font;
        List<String> lines = wrap(text.trim());
        float lineH = 11f;
        float totalH = lines.size() * lineH;
        for (int li = 0; li < lines.size(); li++) {
            String line = lines.get(li);
            List<Component> comps = new ArrayList<>();
            float[] w = new float[line.length()];
            float total = 0;
            for (int i = 0; i < line.length(); i++) {
                Component c = Component.literal(String.valueOf(line.charAt(i))).withStyle(style);
                comps.add(c);
                w[i] = font.width(c);
                total += w[i];
            }
            float x = -total / 2f;
            for (int i = 0; i < line.length(); i++) {
                Letter l = new Letter();
                l.comp = comps.get(i);
                l.x = x;
                l.y = li * lineH - totalH / 2f;
                x += w[i];
                float ang = (float) (rnd.nextDouble() * Math.PI * 2);
                float sp = 10f + rnd.nextFloat() * 28f;
                l.vx = (float) Math.cos(ang) * sp;
                l.vy = (float) Math.sin(ang) * sp - 8f;   // a bit upward
                l.delay = rnd.nextFloat();
                l.order = rnd.nextFloat();
                l.spin = rnd.nextFloat();
                letters.add(l);
            }
        }
    }

    interface FontChoiceResolver { Identifier fontId(Config.FontChoice c); }

    private static List<String> wrap(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String word : text.split("\\s+")) {
            if (cur.length() > 0 && cur.length() + 1 + word.length() > MAX_LINE_CHARS) {
                out.add(cur.toString());
                cur.setLength(0);
            }
            if (cur.length() > 0) cur.append(' ');
            cur.append(word);
        }
        if (cur.length() > 0) out.add(cur.toString());
        if (out.isEmpty()) out.add(" ");
        return out;
    }

    boolean expired(long now) { return now - bornMs > lifeMs + fadeMs; }

    private static float clamp01(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }

    /** Draws the subtitle. Camera-relative coordinates, the same way a name tag is drawn. */
    void render(Config cfg, Vec3 cam, Quaternionf camRot, MultiBufferSource buffers, long now) {
        Font font = Minecraft.getInstance().font;
        float age = now - bornMs;
        float appear = clamp01(age / 220f);                           // soft fade-in
        float p = clamp01((age - lifeMs) / (float) Math.max(1, fadeMs)); // 0 while visible, 1 at the end
        float s = BASE * cfg.size;

        Matrix4f base = new Matrix4f()
                .translation((float) (anchor.x - cam.x), (float) (anchor.y - cam.y), (float) (anchor.z - cam.z))
                .rotate(camRot)
                .scale(s, -s, s);

        Font.DisplayMode mode = cfg.seeThrough ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.NORMAL;
        int rgb = rgbOverride >= 0 ? rgbOverride : cfg.color.rgb;

        for (Letter l : letters) {
            float alpha = appear;
            float dx = 0, dy = 0;
            float bob = (float) Math.sin((age / 700f) + l.spin * 6.28f) * 0.6f;   // gentle floating while visible
            dy += bob * (1f - p);

            if (p > 0f) {
                switch (effect) {
                    case SCATTER -> {
                        float t = clamp01((p - l.delay * 0.45f) / 0.55f);
                        dx += l.vx * t * 2.2f;
                        dy += l.vy * t * 2.2f;
                        alpha *= 1f - t * t;
                    }
                    case FALL -> {
                        float t = clamp01((p - l.delay * 0.5f) / 0.5f);
                        dy += 140f * t * t;
                        dx += (l.spin - 0.5f) * 10f * t;
                        alpha *= 1f - t * t * t;
                    }
                    case FADE -> alpha *= 1f - p;
                    case DISSOLVE -> {
                        float t = clamp01((p - l.order * 0.8f) / 0.2f);
                        alpha *= 1f - t;
                        dy -= 3f * t;
                    }
                    default -> { }
                }
            }
            int a = (int) (clamp01(alpha) * 255f);
            if (a <= 4) continue;                     // fully transparent letters are not drawn
            int argb = (a << 24) | rgb;
            Matrix4f m = new Matrix4f(base).translate(l.x + dx, l.y + dy, 0f);
            font.drawInBatch(l.comp, 0f, 0f, argb, cfg.shadow, m, buffers, mode, 0, FULL_BRIGHT);
        }
    }
}
