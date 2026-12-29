package ru.itemlook;

import com.mojang.blaze3d.platform.NativeImage;
import java.awt.image.BufferedImage;
import java.awt.EventQueue;
import javax.swing.JFileChooser;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class Menu extends Screen {
    private static final int W = 500, H = 280;
    private static final String[] TABS = {"Мечи", "Тотемы", "Яблоки", "Звуки", "Эффекты", "GUI"};
    private static final String[][] NAMES = {
            {"Меч с картинкой", "Кнут", "Выкл", "Своя"}, {"Круглый", "Тотем", "Выкл", "Своё"}, {"Яблоко", "Без фона", "Выкл", "Своя"}};
    private record Hit(int x, int y, int w, int h, Runnable run) { }
    private record Art(Identifier id, int size, int frames) { }
    private final List<Hit> hits = new ArrayList<>();
    private final Art[][] arts = new Art[3][4];
    private final float[][] lift = new float[3][4];
    private int tab, sub, bowSub, gearCat, slider = -1, guiIndex;
    private boolean settings, guiPicker;
    private final long opened = System.nanoTime();
    private long switched = opened, domeAt, pressedAt, painted, last = opened, toastAt;
    private float tabPos, scale = 1, ox, oy, alpha = 1;
    // Horizontal offset applied to hitboxes while the page content slides in.
    private int hitOffsetX;
    private String toast = "";
    private DynamicTexture glass;
    private static final Identifier GLASS = Identifier.fromNamespaceAndPath("itemlook", "gen/glass");

    public Menu() { super(Component.literal("Plushki Visuals")); }

    /** used by the game test to show a given page */
    void show(int tab, int sub, int bowSub) { this.tab = tab; this.sub = sub; this.bowSub = bowSub; settings = false; }

    @Override protected void init() {
        for (int c = 0; c < 3; c++) for (int m = 0; m < 4; m++) rebuild(c, m);
    }
    private void rebuild(int c, int m) {
        arts[c][m] = null;
        BufferedImage img = ItemLook.art(c, m);
        if (img == null) return;
        NativeImage n = new NativeImage(img.getWidth(), img.getHeight(), false);
        for (int y = 0; y < img.getHeight(); y++) for (int x = 0; x < img.getWidth(); x++) n.setPixel(x, y, img.getRGB(x, y));
        Identifier id = Identifier.fromNamespaceAndPath("itemlook", "gen/a" + c + m);
        minecraft.getTextureManager().register(id, new DynamicTexture(() -> "itemlook", n));
        arts[c][m] = new Art(id, img.getWidth(), img.getHeight() / img.getWidth());
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
    @Override public void removed() {
        ItemLook.save();
        if (ItemLook.dirty) { ItemLook.dirty = false; ItemLook.applyNow = true; }
    }

    private static float ease(float t) { t = Math.max(0, Math.min(1, t)); return t * t * (3 - 2 * t); }
    private static float since(long t) { return (System.nanoTime() - t) / 1e9f; }
    private int col(int rgb, float a) { return (Math.round(Math.max(0, Math.min(1, a * alpha)) * 255) << 24) | rgb; }

    private void round(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
        r = Math.min(r, Math.min(w, h) / 2);
        for (int i = 0; i < r; i++) {
            int in = r - (int) Math.sqrt(r * r - (r - i - .5) * (r - i - .5));
            g.fill(x + in, y + i, x + w - in, y + i + 1, color);
            g.fill(x + in, y + h - i - 1, x + w - in, y + h - i, color);
        }
        g.fill(x, y + r, x + w, y + h - r, color);
    }
    private void text(GuiGraphics g, String s, int cx, int cy, float a) {
        if (a * alpha > .05f) g.drawString(font, s, cx - font.width(s) / 2, cy - 4, col(0xFFFFFF, a));
    }
    private void button(int x, int y, int w, int h, Runnable run) {
        hits.add(new Hit(x + hitOffsetX, y, w, h, run));
    }

    /** shimmering glass, cached and refreshed at a modest 10 FPS; the corner radius is baked into the picture */
    private void glass(GuiGraphics g, int x, int y, int w, int h, float radius) {
        final int tw = 125, th = 70;
        if (glass == null) {
            glass = new DynamicTexture(() -> "itemlook glass", new NativeImage(tw, th, false));
            minecraft.getTextureManager().register(GLASS, glass);
        }
        if (System.nanoTime() - painted > 100_000_000L) {
            painted = System.nanoTime();
            float t = since(opened), r = radius * tw / w, glint = (t * .45f) % 2.6f - .5f;
            int[] colors = {0x2B5CFF, 0x9A45FF, 0xFF5FA2, 0x19C6C0};
            float[] sx = new float[4], sy = new float[4];
            for (int i = 0; i < 4; i++) {
                double a = t * (1 + .25 * i) + i * 1.7;
                sx[i] = (float) ((i % 2 == 0 ? .22 : .78) + .24 * Math.sin(a));
                sy[i] = (float) ((i < 2 ? .25 : .75) + .24 * Math.cos(a * 1.3));
            }
            NativeImage img = glass.getPixels();
            for (int py = 0; py < th; py++) for (int px = 0; px < tw; px++) {
                float u = px / (float) tw, v = py / (float) th;
                int c = 0xFF3B4FB8;
                for (int i = 0; i < 4; i++) {
                    float dx = u - sx[i], dy = (v - sy[i]) * .72f, k = 1 - (dx * dx + dy * dy) / .38f;
                    if (k > 0) c = ItemLook.mix(c, colors[i], k * k);
                }
                float d = Math.abs(u + v * .35f - glint), light = .14f * Math.max(0, 1 - v * 2.4f);
                if (d < .2f) light += .18f * (1 - d / .2f) * (1 - d / .2f);
                c = ItemLook.mix(c, 0xFFFFFF, light);
                float cx = Math.max(Math.max(r - px, px - (tw - r)), 0), cy = Math.max(Math.max(r - py, py - (th - r)), 0);
                img.setPixel(px, py, cx * cx + cy * cy > r * r ? 0 : c);
            }
            glass.upload();
        }
        g.blit(RenderPipelines.GUI_TEXTURED, GLASS, x, y, 0f, 0f, w, h, tw, th, tw, th, -1);
    }

    private void picture(GuiGraphics g, Art a, int x, int y, int size, int tint) {
        if (a == null) return;
        int frame = (int) (since(opened) * 10) % a.frames;
        g.blit(RenderPipelines.GUI_TEXTURED, a.id, x, y, 0f, frame * a.size, size, size, a.size, a.size, a.size, a.size * a.frames, tint);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        float dt = Math.min(.1f, since(last));
        last = System.nanoTime();
        hits.clear();
        alpha = 1;
        scale = Math.min(1.6f, Math.min(width / 520f, height / 300f));
        ox = (width - W * scale) / 2;
        oy = (height - H * scale) / 2;
        if (pressedAt != 0) {
            float t = since(pressedAt);
            ox += (float) Math.sin(t * 70) * 8;
            oy += (float) Math.cos(t * 55) * 8;
            if (t > 1.05f) minecraft.setScreen(null);
        }
        int lx = (int) ((mx - ox) / scale), ly = (int) ((my - oy) / scale);
        g.pose().pushMatrix();
        g.pose().translate(ox, oy);
        g.pose().scale(scale, scale);

        float open = ease(since(opened) / .7f);
        if (open < 1) {          // a circle flies out of the centre and unfolds into the window
            float grow = ease(open * 2), unfold = ease(open * 2 - 1);
            int h = Math.max(4, (int) (H * grow)), w = (int) (h + (W - H) * unfold);
            glass(g, (W - w) / 2, (H - h) / 2, w, h, h / 2f + (16 - h / 2f) * unfold);
            g.pose().popMatrix();
            return;
        }
        // Soft outer frame and a restrained highlight keep the glass panel readable.
        round(g, -2, -2, W + 4, H + 4, 19, col(0x080D1B, .42f));
        glass(g, 0, 0, W, H, 16);
        round(g, 1, 1, W - 2, 2, 1, col(0xFFFFFF, .18f));
        tabs(g, dt);
        float k = ease(since(switched) / .35f);
        alpha = k;
        hitOffsetX = Math.round((1 - k) * 90);
        g.enableScissor(2, 44, W - 2, H - 2);
        g.pose().pushMatrix();
        g.pose().translate(hitOffsetX, 0);
        if (settings) settings(g);
        else if (tab == 3) sounds(g);
        else if (tab == 4) effects(g);
        else if (tab == 5) guiSkins(g);
        else cards(g, lx, ly, dt);
        g.pose().popMatrix();
        g.disableScissor();
        hitOffsetX = 0;
        // Brand line is deliberately outside the card grid, so it never crowds controls.
        if (!settings && tab < 3) {
            round(g, 196, 46, 108, 1, 1, col(0xFFFFFF, .28f));
            text(g, "PLUSHKI", 250, 52, .9f);
        }
        alpha = 1;

        // gear
        round(g, 12, H - 36, 24, 24, 12, col(0xFFFFFF, settings ? .55f : .25f));
        text(g, "⚙", 24, H - 24, 1);
        button(12, H - 36, 24, 24, () -> { settings = !settings; gearCat = Math.min(2, tab); switched = System.nanoTime(); });
        destruct(g);
        if (since(toastAt) < 2.5f) {
            round(g, W / 2 - 130, H - 34, 260, 20, 10, col(0x0F1626, .85f));
            text(g, toast, W / 2, H - 24, 1);
        }
        if (pressedAt != 0) {
            float burst = since(pressedAt);
            g.fill(0, 0, W, H, col(0xFF1E1E, Math.min(.45f, burst * .5f)));
            for (int i = 0; i < 24; i++) {
                double angle = i * 2.399;
                float distance = burst * (24 + (i % 5) * 7);
                int px = (int) (W / 2.0 + Math.cos(angle) * distance);
                int py = (int) (H / 2.0 + Math.sin(angle) * distance);
                int size = Math.max(1, 4 - (int) (burst * 4));
                g.fill(px, py, px + size, py + size, col(i % 3 == 0 ? 0xFF526D : 0xB45AFF, Math.max(0, 1 - burst)));
            }
        }
        g.pose().popMatrix();
    }

    private void tabs(GuiGraphics g, float dt) {
        // Time-based easing keeps the indicator equally smooth at different FPS.
        tabPos += (tab - tabPos) * (1f - (float) Math.exp(-18f * dt));
        round(g, 12, 12, 432, 28, 14, col(0xFFFFFF, .15f));
        round(g, 14 + Math.round(tabPos * 72), 15, 69, 22, 11, col(0xFFFFFF, .4f));
        for (int i = 0; i < TABS.length; i++) {
            final int n = i;
            text(g, TABS[i], 48 + i * 72, 26, tab == i ? 1 : .75f);
            button(14 + i * 72, 15, 69, 22, () -> { if (tab != n || settings) { tab = n; settings = false; switched = System.nanoTime(); } });
        }
    }

    private void check(GuiGraphics g, int cx, int cy, boolean on) {
        round(g, cx - 10, cy - 10, 20, 20, 10, col(0xFFFFFF, on ? .95f : .2f));
        if (on) text2(g, "✔", cx, cy);
    }
    private void text2(GuiGraphics g, String s, int cx, int cy) {
        g.drawString(font, s, cx - font.width(s) / 2, cy - 4, col(0x1E5AC8, 1), false);
    }

    private void cards(GuiGraphics g, int lx, int ly, float dt) {
        for (int i = 0; i < 4; i++) {
            final int mode = i;
            int x = 17 + i * 119;
            boolean on = ItemLook.get("look." + tab, 0) == i;
            boolean hover = lx - hitOffsetX >= x && lx - hitOffsetX < x + 109 && ly >= 60 && ly < 205;
            lift[tab][i] += ((on || hover ? 1 : 0) - lift[tab][i]) * Math.min(1, dt * 12);
            int floatPhase = (int) Math.round(Math.sin(since(opened) * 2.15f + i * .82f) * 2.0f);
            int y = 62 - Math.round(lift[tab][i] * 5) + floatPhase;
            // A soft offset shadow separates each tile from the animated glass behind it.
            round(g, x + 1, y + 4, 109, 145, 12, col(0x070B18, .34f));
            if (on) round(g, x - 3, y - 3, 115, 151, 15, col(0x8FD0FF, .72f));
            round(g, x, y, 109, 145, 12, col(0xFFFFFF, on ? .34f : .16f + .1f * lift[tab][i]));
            round(g, x + 2, y + 2, 105, 1, 1, col(0xFFFFFF, on ? .38f : .16f));
            int bob = (int) (Math.sin(since(opened) * 2.15f + i * .82f) * 2.0f);
            Art a = arts[tab][i];
            if (i == 2) text(g, "✕", x + 54, y + 60, .8f);
            else if (a == null) {
                text(g, "+", x + 54, y + 50, 1);
                text(g, "перетащи файл", x + 54, y + 72, .8f);
            } else if (tab == 2) {
                picture(g, a, x + 24, y + 12 + bob, 62, col(0xFFFFFF, 1));
                picture(g, a, x + 33, y + 74 + bob, 44, col(0xB45AFF, 1));
            } else picture(g, a, x + 17, y + 25 + bob, 75, col(0xFFFFFF, 1));
            text(g, NAMES[tab][i], x + 54, y + 131, 1);
            check(g, x + 54, 224, on);
            button(x, 60, 109, 175, () -> ItemLook.set("look." + tab, mode));
        }
        if (ItemLook.get("look." + tab, 0) == 3) {
            int def = tab == 1 ? 0 : 1, shape = ItemLook.get("shape." + tab, def);
            String label = tab == 1 ? (shape == 0 ? "Форма: круг" : "Форма: тотем") : (shape == 1 ? "Форма: предмет" : "Форма: картинка");
            round(g, 190, 246, 120, 18, 9, col(0xFFFFFF, .3f));
            text(g, label, 250, 255, 1);
            button(190, 246, 120, 18, () -> { ItemLook.set("shape." + tab, 1 - shape); rebuild(tab, 3); });
            if (tab < 2) {
                round(g, 320, 246, 162, 18, 9, col(0x8FD0FF, .38f));
                text(g, "Выбрать фото из папки", 401, 255, .82f);
                button(320, 246, 162, 18, () -> chooseItemImage(tab));
            }
        }
    }

    private void pills(GuiGraphics g, String[] names, int selected, int y, int w, java.util.function.IntConsumer pick) {
        int x0 = (W - names.length * (w + 6) + 6) / 2;
        for (int i = 0; i < names.length; i++) {
            final int n = i;
            int x = x0 + i * (w + 6);
            round(g, x, y, w, 18, 9, col(0xFFFFFF, selected == i ? .45f : .15f));
            text(g, names[i], x + w / 2, y + 9, 1);
            button(x, y, w, 18, () -> pick.accept(n));
        }
    }

    /** the sound being edited: sword, totem, apple, one of the three bow sounds or the mace */
    private int soundCat() {
        return sub < 3 ? sub : sub == 3 ? ItemLook.SHOT + bowSub : ItemLook.MACE;
    }

    private void sounds(GuiGraphics g) {
        pills(g, new String[]{"Меч", "Тотем", "Яблоко", "Лук-арбалет", "Булава"}, sub, 48, 86, n -> { sub = n; switched = System.nanoTime(); });
        boolean bow = sub == 3;
        if (bow) pills(g, new String[]{"Выстрел", "Попадание", "Убийство"}, bowSub, 70, 86, n -> { bowSub = n; switched = System.nanoTime(); });
        int cat = soundCat();
        int top = bow ? 94 : 82, height = 207 - top, mid = top + height / 2 - 9;
        String[] names = {"Свой звук", "Обычный", "Загрузить"};
        for (int i = 0; i < 3; i++) {
            final int mode = i;
            int x = 40 + i * 147;
            boolean on = ItemLook.get("snd." + cat, 0) == i;
            if (on) round(g, x - 2, top - 2, 130, height + 4, 14, col(0x8FD0FF, .9f));
            round(g, x, top, 126, height, 12, col(0xFFFFFF, on ? .3f : .15f));
            if (i == 2) text(g, "+ .ogg", x + 63, mid, 1);
            else for (int j = 0; j < 11; j++) {
                int h = on ? 4 + (int) (Math.abs(Math.sin(since(opened) * 7 + j * .9)) * 24) : 3 * (j % 3) + 3;
                round(g, x + 22 + j * 8, mid - h, 4, h * 2, 2, col(0xFFFFFF, on ? .95f : .5f));
            }
            text(g, names[i], x + 63, 192, 1);
            check(g, x + 63, 224, on);
            button(x, top, 126, 237 - top, () -> {
                if (mode == 2 && !Files.exists(ItemLook.dir().resolve("sound_" + ItemLook.CATS[cat] + ".ogg"))) say("Перетащи сюда файл .ogg");
                else {
                    ItemLook.set("snd." + cat, mode);
                }
            });
        }
    }

    private void effects(GuiGraphics g) {
        round(g, 28, 58, 444, 78, 14, col(0xFFFFFF, .15f));
        text(g, "Предупреждение о низком здоровье", 250, 76, 1);
        text(g, "3,5 сердца — обычно; 1,5 сердца — критически", 250, 96, .8f);
        pills(g, new String[]{"Выключено", "Включено"}, ItemLook.get("effect.health", 1), 110, 110,
                n -> { ItemLook.set("effect.health", n); Effects.resetHealth(); });
        round(g, 28, 148, 444, 118, 14, col(0xFFFFFF, .15f));
        text(g, "Посмертные фразочки", 250, 164, 1);
        text(g, "Чёрный экран, фраза и автореспавн через 2,5 секунды", 250, 183, .8f);
        pills(g, new String[]{"Выкл.", "Агрессивный", "Спокойный"}, ItemLook.get("effect.death", 0), 201, 104,
                n -> {
                    ItemLook.set("effect.death", n);
                    ItemLook.set("effect.autorespawn", n == 0 ? 0 : 1);
                    Effects.resetDeath();
                });
        text(g, "Автореспавн", 250, 229, .85f);
        pills(g, new String[]{"Выключен", "Включён"}, ItemLook.get("effect.autorespawn", ItemLook.get("effect.death", 0) == 0 ? 0 : 1), 244, 112,
                n -> {
                    ItemLook.set("effect.autorespawn", n);
                    if (n == 0) ItemLook.set("effect.death", 0);
                    Effects.resetDeath();
                });
        text(g, "Фраза держится 3 секунды; исходные картинки не меняются", 250, 273, .7f);
    }

    private void guiSkins(GuiGraphics g) {
        String id = GuiSkins.IDS[guiIndex];
        String label = GuiSkins.LABELS[guiIndex];
        round(g, 18, 49, 464, 27, 12, col(0xFFFFFF, .14f));
        text(g, "ФОН ИНТЕРФЕЙСА", 91, 63, .85f);
        round(g, 174, 51, 205, 23, 11, col(0xFFFFFF, guiPicker ? .42f : .22f));
        text(g, guiPicker ? "Выбери интерфейс ↓" : label + "  ▾", 276, 63, 1);
        button(174, 51, 205, 23, () -> guiPicker = !guiPicker);
        round(g, 389, 51, 38, 23, 11, col(0xFFFFFF, .2f));
        text(g, "‹", 408, 63, 1);
        button(389, 51, 38, 23, () -> { guiIndex = (guiIndex + GuiSkins.IDS.length - 1) % GuiSkins.IDS.length; guiPicker = false; switched = System.nanoTime(); });
        round(g, 432, 51, 38, 23, 11, col(0xFFFFFF, .2f));
        text(g, "›", 451, 63, 1);
        button(432, 51, 38, 23, () -> { guiIndex = (guiIndex + 1) % GuiSkins.IDS.length; guiPicker = false; switched = System.nanoTime(); });

        if (guiPicker) {
            round(g, 18, 82, 464, 185, 12, col(0x111827, .94f));
            for (int i = 0; i < GuiSkins.LABELS.length; i++) {
                final int selected = i;
                int colIndex = i % 3, rowIndex = i / 3;
                int x = 27 + colIndex * 151, y = 90 + rowIndex * 24;
                boolean active = i == guiIndex;
                round(g, x, y, 143, 20, 8, col(0xFFFFFF, active ? .48f : .13f));
                text(g, GuiSkins.LABELS[i], x + 71, y + 10, 1);
                button(x, y, 143, 20, () -> { guiIndex = selected; guiPicker = false; switched = System.nanoTime(); });
            }
            return;
        }

        round(g, 18, 82, 184, 137, 12, col(0xFFFFFF, .15f));
        GuiSkins.preview(g, id, 27, 91, 166, 119);
        if (!GuiSkins.hasImage(id)) {
            text(g, "Добавь фото ниже", 110, 145, .95f);
            text(g, "для этого интерфейса", 110, 162, .75f);
        }
        round(g, 212, 82, 270, 137, 12, col(0xFFFFFF, .12f));
        String[] keys = {"opacity", "scale", "x", "y"};
        String[] names = {"Прозрачность", "Размер", "Смещение X", "Смещение Y"};
        int[] defs = {58, 100, 0, 0};
        int[] mins = {10, 50, -40, -40}, maxs = {100, 150, 40, 40};
        for (int i = 0; i < keys.length; i++) {
            final int n = i;
            int y = 101 + i * 29;
            int value = ItemLook.get("gui." + keys[i] + "." + id, defs[i]);
            text(g, names[i], 278, y, .9f);
            text(g, i == 0 ? value + "%" : i == 1 ? value + "%" : (value > 0 ? "+" : "") + value, 422, y, .9f);
            round(g, 442, y - 10, 17, 17, 8, col(0xFFFFFF, .18f));
            text(g, "−", 450, y - 1, 1);
            button(442, y - 10, 17, 17, () -> ItemLook.set("gui." + keys[n] + "." + id,
                    Math.max(mins[n], ItemLook.get("gui." + keys[n] + "." + id, defs[n]) - 5)));
            round(g, 462, y - 10, 17, 17, 8, col(0xFFFFFF, .18f));
            text(g, "+", 470, y - 1, 1);
            button(462, y - 10, 17, 17, () -> ItemLook.set("gui." + keys[n] + "." + id,
                    Math.min(maxs[n], ItemLook.get("gui." + keys[n] + "." + id, defs[n]) + 5)));
        }
        round(g, 18, 226, 145, 18, 9, col(0x8FD0FF, .48f));
        text(g, GuiSkins.hasImage(id) ? "Заменить фото" : "＋ Добавить фото", 90, 235, .95f);
        button(18, 226, 145, 18, () -> chooseGuiImage(id));
        round(g, 170, 226, 312, 18, 9, col(0xFFFFFF, .13f));
        text(g, "Можно также перетащить PNG/JPG в окно", 326, 235, .8f);
        round(g, 18, 247, 224, 18, 9, col(0xFFFFFF, .22f));
        text(g, "Применить ко всем", 130, 256, .85f);
        button(18, 247, 224, 18, () -> {
            if (GuiSkins.applyToAll(id, false)) say("Фон применён ко всем интерфейсам");
            else say("Сначала добавь изображение");
        });
        round(g, 250, 247, 232, 18, 9, col(0xFFFFFF, .22f));
        text(g, "Только без своего фона", 366, 256, .85f);
        button(250, 247, 232, 18, () -> {
            if (GuiSkins.applyToAll(id, true)) say("Фон добавлен в пустые интерфейсы");
            else say("Сначала добавь изображение");
        });
    }

    /** Opens the system image picker; the selected screen id is captured before the dialog opens. */
    private void chooseGuiImage(String id) {
        EventQueue.invokeLater(() -> {
            JFileChooser chooser = new JFileChooser(ImageLibrary.folder("gui").toFile());
            chooser.setDialogTitle("Выбери изображение для интерфейса: " + GuiSkins.LABELS[Arrays.asList(GuiSkins.IDS).indexOf(id)]);
            chooser.setFileFilter(new FileNameExtensionFilter("Изображения PNG и JPG", "png", "jpg", "jpeg"));
            chooser.setAcceptAllFileFilterUsed(false);
            if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return;
            Path selected = chooser.getSelectedFile().toPath();
            minecraft.execute(() -> {
                try {
                    String name = selected.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (!name.matches(".*\\.(png|jpg|jpeg)$")) { say("Нужен файл PNG или JPG"); return; }
                    ImageLibrary.importImage(selected, "gui");
                    Files.copy(selected, GuiSkins.path(id), StandardCopyOption.REPLACE_EXISTING);
                    GuiSkins.reload(id);
                    ItemLook.dirty = true;
                    say("Фото добавлено: " + GuiSkins.LABELS[Arrays.asList(GuiSkins.IDS).indexOf(id)]);
                } catch (IOException ex) { say("Не получилось прочитать файл"); }
            });
        });
    }

    private void chooseItemImage(int cat) {
        String category = cat == 0 ? "swords" : "totems";
        EventQueue.invokeLater(() -> {
            JFileChooser chooser = new JFileChooser(ImageLibrary.folder(category).toFile());
            chooser.setDialogTitle(cat == 0 ? "Выбери изображение для меча" : "Выбери изображение для тотема");
            chooser.setFileFilter(new FileNameExtensionFilter("Изображения PNG, JPG и GIF", "png", "jpg", "jpeg", "gif"));
            chooser.setAcceptAllFileFilterUsed(false);
            if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return;
            Path selected = chooser.getSelectedFile().toPath();
            minecraft.execute(() -> {
                try {
                    String name = selected.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (!name.matches(".*\\.(png|jpg|jpeg|gif)$")) { say("Нужен PNG, JPG или GIF"); return; }
                    ImageLibrary.importImage(selected, category);
                    Files.copy(selected, ItemLook.custom(cat), StandardCopyOption.REPLACE_EXISTING);
                    ItemLook.set("look." + cat, 3);
                    rebuild(cat, 3);
                    ItemLook.dirty = true;
                    say(cat == 0 ? "Фото меча выбрано" : "Фото тотема выбрано");
                } catch (IOException ex) { say("Не получилось прочитать файл"); }
            });
        });
    }

    private void settings(GuiGraphics g) {
        pills(g, new String[]{"Меч", "Тотем", "Яблоко"}, gearCat, 50, 76, n -> { gearCat = n; switched = System.nanoTime(); });
        round(g, 16, 76, 150, 160, 12, col(0xFFFFFF, .15f));
        Art a = arts[gearCat][ItemLook.get("look." + gearCat, 0)];
        int s = (int) (80 * ItemLook.get("size." + gearCat, 100) / 100f * (1 + ItemLook.get("z." + gearCat, 0) / 400f));
        picture(g, a, 91 - s / 2 + ItemLook.get("x." + gearCat, 0) / 5, 156 - s / 2 - ItemLook.get("y." + gearCat, 0) / 5, s, col(0xFFFFFF, 1));
        if (a == null) text(g, "выключено", 91, 156, .8f);
        round(g, 174, 76, 310, 160, 12, col(0xFFFFFF, .12f));
        String[] keys = {"size", "x", "y", "z"}, names = {"Размер", "X", "Y", "Z"};
        for (int i = 0; i < 4; i++) {
            int y = 98 + i * 38, min = i == 0 ? 50 : -100, max = i == 0 ? 200 : 100;
            int v = ItemLook.get(keys[i] + "." + gearCat, i == 0 ? 100 : 0);
            float k = (v - min) / (float) (max - min);
            text(g, names[i], 204, y, 1);
            round(g, 236, y - 2, 200, 4, 2, col(0xFFFFFF, .3f));
            round(g, 236, y - 2, Math.max(4, (int) (200 * k)), 4, 2, col(0x8FD0FF, 1));
            round(g, 230 + (int) (200 * k), y - 6, 12, 12, 6, col(0xFFFFFF, 1));
            text(g, i == 0 ? v + "%" : (v > 0 ? "+" : "") + v, 462, y, 1);
            final int n = i;
            button(230, y - 10, 212, 20, () -> slider = n);
        }
        round(g, 200, 246, 100, 18, 9, col(0xFFFFFF, .3f));
        text(g, "Сбросить", 250, 255, 1);
        button(200, 246, 100, 18, () -> {
            ItemLook.set("size." + gearCat, 100);
            for (String key : new String[]{"x", "y", "z"}) ItemLook.set(key + "." + gearCat, 0);
        });
    }

    /** top right corner: first click lifts the dome, second click presses the button */
    private void destruct(GuiGraphics g) {
        int cx = 470, cy = 32;
        if (domeAt != 0 && since(domeAt) > 5 && pressedAt == 0) domeAt = 0;
        float open = domeAt == 0 ? 0 : ease(since(domeAt) / .5f);
        if (open > 0) round(g, cx - 19, cy - 15, 38, 28, 14, col(0xFF2828, open * (.35f + .25f * (float) Math.sin(since(opened) * 6))));
        round(g, cx - 17, cy - 2, 34, 14, 7, col(0x2D303E, 1));
        int down = pressedAt != 0 ? 3 : 0;
        round(g, cx - 11, cy - 8 + down, 22, 14, 7, col(0x96141E, 1));
        round(g, cx - 11, cy - 11 + down, 22, 13, 6, col(0xEB323C, 1));
        g.pose().pushMatrix();                      // glass dome, hinged on the right
        g.pose().translate(cx + 18, cy + 3);
        g.pose().rotate(open * 1.9f);
        for (int i = 0; i < 18; i++) {
            int half = (int) Math.sqrt(18 * 18 - (18 - i) * (18 - i));
            g.fill(-18 - half, -18 + i, -18 + half, -17 + i, col(0xDCF0FF, .28f));
        }
        g.fill(-28, -13, -22, -11, col(0xFFFFFF, .9f));
        g.pose().popMatrix();
        button(cx - 19, cy - 18, 38, 32, () -> {
            if (domeAt == 0) domeAt = System.nanoTime();
            else if (since(domeAt) > .4f && pressedAt == 0) pressedAt = System.nanoTime();
        });
    }

    private void say(String s) { toast = s; toastAt = System.nanoTime(); }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
        if (e.button() != 0) return super.mouseClicked(e, dbl);
        double x = (e.x() - ox) / scale, y = (e.y() - oy) / scale;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (x >= h.x && x < h.x + h.w && y >= h.y && y < h.y + h.h) {
                h.run.run();
                if (slider >= 0) drag(e.x());
                return true;
            }
        }
        return true;
    }
    private void drag(double mouseX) {
        double k = Math.max(0, Math.min(1, ((mouseX - ox) / scale - 236) / 200));
        String[] keys = {"size", "x", "y", "z"};
        int min = slider == 0 ? 50 : -100, max = slider == 0 ? 200 : 100;
        ItemLook.set(keys[slider] + "." + gearCat, (int) Math.round(min + k * (max - min)));
    }
    @Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (slider >= 0) drag(e.x());
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e) {
        slider = -1;
        return super.mouseReleased(e);
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        if (files.isEmpty()) return;
        Path f = files.get(0);
        String name = f.getFileName().toString().toLowerCase(Locale.ROOT);
        try {
            Files.createDirectories(ItemLook.dir());
            if (tab == 3) {
                if (!name.endsWith(".ogg") || !ItemLook.isVorbis(f)) { say("Нужен .ogg со звуком Vorbis, без видео"); return; }
                Files.copy(f, ItemLook.dir().resolve("sound_" + ItemLook.CATS[soundCat()] + ".ogg"), StandardCopyOption.REPLACE_EXISTING);
                ItemLook.set("snd." + soundCat(), 2);
            } else if (tab == 5) {
                if (!name.matches(".*\\.(png|jpg|jpeg)$")) { say("Для фона GUI нужен PNG или JPG"); return; }
                ImageLibrary.importImage(f, "gui");
                Files.copy(f, GuiSkins.path(GuiSkins.IDS[guiIndex]), StandardCopyOption.REPLACE_EXISTING);
                GuiSkins.reload(GuiSkins.IDS[guiIndex]);
            } else {
                if (!name.matches(".*\\.(png|jpg|jpeg|gif)$")) { say("Нужен PNG, JPG или GIF"); return; }
                ImageLibrary.importImage(f, tab == 0 ? "swords" : "totems");
                Files.copy(f, ItemLook.custom(tab), StandardCopyOption.REPLACE_EXISTING);
                ItemLook.set("look." + tab, 3);
                rebuild(tab, 3);
            }
            ItemLook.dirty = true;
            say("Загружено");
        } catch (IOException ex) { say("Не получилось прочитать файл"); }
    }
}
