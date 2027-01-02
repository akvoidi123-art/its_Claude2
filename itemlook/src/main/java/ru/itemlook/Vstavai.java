package ru.itemlook;

import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** "Вставай": low health frames with a heartbeat, and the eye animation on death. */
public final class Vstavai {
    private Vstavai() { }

    private static final int[] FRAMES = {5, 3, 3};          // for 2, 3 and 4 hearts
    private static final long STEP = 200, DEATH = 5000, FLASH = 4200, FADE = 600;
    private static int level, shown, preload;               // level 0 = healthy, else 4, 3 or 2 hearts
    private static long since, healedAt, deathAt = -1;
    private static boolean wasDead, flashed, hurt;
    private static SimpleSoundInstance heart, wake;

    static boolean on() { return ItemLook.get("vstavai.on", 1) == 1; }
    static boolean dying() { return deathAt >= 0 && System.currentTimeMillis() - deathAt < DEATH; }

    public static void hurt() { hurt = true; hurtAt = System.currentTimeMillis(); }

    private static long hurtAt;
    private static float lastHp = 20;
    private static boolean lastSpectator;
    private static net.minecraft.world.phys.Vec3 lastPos;

    /** starts the death animation; also called straight from the server's packets */
    public static void die() {
        if (!on() || wasDead || dying()) return;
        wasDead = true;
        deathAt = System.currentTimeMillis();
        flashed = false;
        stop(wake);
        wake = sound("wake", false);
    }

    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("itemlook", path); }
    private static Identifier frame(int i) { return id("textures/vstavai/f" + (i < 10 ? "0" : "") + i + ".png"); }

    private static SimpleSoundInstance sound(String name, boolean loop) {
        var s = new SimpleSoundInstance(id(name), SoundSource.MASTER, 1f, 1f, SoundInstance.createUnseededRandom(),
                loop, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        Minecraft.getInstance().getSoundManager().play(s);
        return s;
    }

    private static void stop(SoundInstance s) { if (s != null) Minecraft.getInstance().getSoundManager().stop(s); }

    static void tick(Minecraft mc) {
        var p = mc.player;
        if (p == null || mc.level == null || !on()) { reset(); return; }
        // one frame is loaded per tick, so the death animation does not stutter
        if (preload < 25) mc.getTextureManager().getTexture(frame(preload++));
        long now = System.currentTimeMillis();
        boolean dead = p.isDeadOrDying();
        // servers that fake a death: right after low health or a hit you become a spectator,
        // or are fully healed and moved away in the same tick
        boolean danger = lastHp <= 8 || now - hurtAt < 1000;
        boolean toSpectator = p.isSpectator() && !lastSpectator && danger;
        boolean healedAway = lastPos != null && lastHp <= 8 && now - hurtAt < 1500
                && p.getHealth() >= p.getMaxHealth() && p.position().distanceToSqr(lastPos) > 64;
        if (dead || toSpectator || healedAway) die();
        wasDead = dead;
        lastHp = p.getHealth();
        lastSpectator = p.isSpectator();
        lastPos = p.position();
        if (deathAt >= 0 && !flashed && now - deathAt >= FLASH) { flashed = true; sound("flash", false); }

        float hp = p.getHealth();
        int next = dead || p.isCreative() || p.isSpectator() || dying() ? 0 : hp > 8 ? 0 : hp > 6 ? 4 : hp > 4 ? 3 : 2;
        if (next != level) {
            stop(heart);
            heart = null;
            if (next > 0) { shown = next; since = now; heart = sound("heart" + next, true); }
            else healedAt = dead ? 0 : now;
            level = next;
        }
        if (hurt && level > 0 && ThreadLocalRandom.current().nextInt(5) == 0) sound("stun", false);
        hurt = false;
    }

    private static void reset() {
        stop(heart);
        stop(wake);
        heart = null;
        wake = null;
        level = shown = 0;
        deathAt = -1;
        wasDead = hurt = false;
        hurtAt = 0;
        lastHp = 20;
        lastSpectator = false;
        lastPos = null;
    }

    private static void blit(GuiGraphics g, Identifier tex, int tw, int th, float alpha) {
        int a = Math.max(0, Math.min(255, (int) (alpha * 255)));
        if (a > 3) g.blit(RenderPipelines.GUI_TEXTURED, tex, 0, 0, 0f, 0f, g.guiWidth(), g.guiHeight(),
                tw, th, tw, th, (a << 24) | 0xFFFFFF);
    }

    /** the red frame around the view: plays once and stays on its last picture */
    static void renderHearts(GuiGraphics g) {
        if (!on() || shown == 0 || dying()) return;
        long now = System.currentTimeMillis();
        float alpha = level > 0 ? Math.min(1f, (now - since) / 300f) : 1f - (now - healedAt) / (float) FADE;
        if (alpha <= 0) { shown = 0; return; }
        int last = FRAMES[shown - 2] - 1;
        float at = level > 0 ? Math.min(last, (now - since) / (float) STEP) : last;
        int i = (int) at;
        blit(g, id("textures/vstavai/h" + shown + "_" + i + ".png"), 640, 360, alpha);
        if (i < last) blit(g, id("textures/vstavai/h" + shown + "_" + (i + 1) + ".png"), 640, 360, alpha * (at - i));
    }

    /** the death animation, 25 frames in 5 seconds with soft transitions, over everything */
    public static void renderDeath(GuiGraphics g) {
        if (!on() || !dying()) return;
        float at = (System.currentTimeMillis() - deathAt) / (float) STEP;
        int i = Math.min(24, (int) at);
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0xFF000000);
        blit(g, frame(i), 960, 540, 1f);
        if (i < 24) blit(g, frame(i + 1), 960, 540, at - i);
    }
}
