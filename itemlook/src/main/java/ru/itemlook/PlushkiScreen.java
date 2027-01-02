package ru.itemlook;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

/**
 * The whole menu. The editor works on a draft copy of the settings;
 * nothing changes in the game until "Применить" is pressed.
 */
public final class PlushkiScreen extends Screen {
    private static final int W = 640, H = 360, ROWS = 5;
    private static final int[] ACCENTS = {0xA85CFF, 0xFF4FCB, 0x477BFF, 0x22B8D6, 0x45C878, 0xFFB347, 0xF04D70};
    private static final int[] SWATCHES = {0xFFFFFF, 0x9B4DFF, 0xD94DD9, 0xFF4F79, 0xF23A3A, 0xFF9A42,
            0xFFE04A, 0x45C878, 0x32C7D9, 0x438BFF, 0x9FC8FF, 0x555560};
    private static final String[] TABS = {"Мечи", "Инструменты", "Яблоки", "Еда", "Тотемы", "Зелья", "Броня", "Звуки", "Visuals", "Интерфейс"};
    private static final String[] TAB_ICONS = {"diamond_sword", "diamond_pickaxe", "apple", "bread", "totem_of_undying",
            "potion", "diamond_chestplate", "note_block", "nether_star", "chest"};
    private static final int SOUNDS = 7, EFFECTS = 8, GUI = 9;

    private record Hit(int x, int y, int w, int h, String key, Runnable action) { }
    private record Slider(int x, int y, int w, int min, int max, IntConsumer set) { }
    private record Thumb(Identifier id, int w, int h) { }

    private final List<Hit> hits = new ArrayList<>();
    private final List<Slider> sliders = new ArrayList<>();
    private final Map<String, Thumb> thumbs = new HashMap<>();
    private Properties draft = new Properties();
    private boolean editor, positionTab, confirmClose;
    private String side = "";                      // home side panel: "", "settings", "about"
    boolean worldPage, menuPage, playersPage, friendsPage, hudPage, hitPage;    // package: the game test opens them
    private boolean history;                    // the About panel shows the version list
    private int tab, scroll, pickerPage, guiIndex;
    private ItemCatalog.Entry selected = ItemCatalog.all().get(0);
    private float hue, sat, val = 1;
    private String picker = "", pickerKey = "";    // picker: "", "image", "sound"
    private Runnable afterPick = () -> { };
    private List<Path> files = List.of();
    private List<String> rejected = List.of();
    private Slider dragging;
    private String toast = "";
    private long toastAt, domeAt, pressedAt;
    private final long opened = System.nanoTime();
    private float scale = 1, ox, oy;
    private double mx, my;
    private int framesDrawn;
    private long homeAt, editAt, tabAt, pickerAt, sideAt;

    public PlushkiScreen() { super(Component.literal("Plushki Visuals")); }

    // ---------- small helpers ----------
    private static float since(long t) { return (System.nanoTime() - t) / 1e9f; }
    private int accent() { return ACCENTS[Math.floorMod(ItemLook.get("visuals.color", 0), ACCENTS.length)]; }
    private boolean animations() { return ItemLook.get("visuals.animations", 1) != 0; }
    private int d(String k, int def) { return ItemLook.get(draft, k, def); }
    private String d(String k, String def) { return draft.getProperty(k, def); }
    private void put(String k, Object v) { draft.setProperty(k, "" + v); confirmClose = false; }
    private boolean changed() { return editor && !draft.equals(ItemLook.CFG); }
    private void say(String s) { toast = s; toastAt = System.nanoTime(); }
    private void hit(int x, int y, int w, int h, Runnable r) { hits.add(new Hit(x, y, w, h, x + ":" + y + ":" + w, r)); }

    private boolean over(int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    /** a glass element that grows and lights up under the mouse and squeezes when clicked; close with Anim.pop */
    private float card(GuiGraphics g, int x, int y, int w, int h, int r, boolean active, float grow) {
        String key = x + ":" + y + ":" + w;
        float hover = Anim.hover(key, over(x, y, w, h));
        Anim.push(g, x + w / 2f, y + h / 2f, (1 + grow * hover) * Anim.squish(key));
        Ui.glass(g, x, y, w, h, r, accent(), Math.max(active ? 1 : 0, hover * .65f));
        return hover;
    }

    private void button(GuiGraphics g, String label, int x, int y, int w, int h, boolean active, Runnable r) {
        card(g, x, y, w, h, Math.min(14, h / 2), active, w > 180 ? .035f : .08f);
        Ui.center(g, Ui.fit(label, w - 6), x + w / 2, y + h / 2, 0xFFFFFFFF);
        Anim.pop(g);
        hit(x, y, w, h, r);
    }

    private void slider(GuiGraphics g, String name, int x, int y, int w, int value, int min, int max, IntConsumer set) {
        Ui.text(g, name, x, y, 0xFFE8E0FF);
        String v = "" + value;
        Ui.text(g, v, x + w - Ui.width(v), y, 0xFFC9B8F0);
        float k = Math.max(0, Math.min(1, (value - min) / (float) (max - min)));
        Ui.round(g, x, y + 8, w, 4, 2, 0x55FFFFFF);
        Ui.round(g, x, y + 8, Math.max(4, (int) (w * k)), 4, 2, Ui.argb(accent(), 1));
        Ui.round(g, x + (int) (w * k) - 4, y + 6, 8, 8, 4, 0xFFFFFFFF);
        sliders.add(new Slider(x, y + 4, w, min, max, set));
    }

    private void item(GuiGraphics g, String id, int x, int y, float k) {
        var found = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("minecraft", id));
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(k, k);
        g.renderItem(new ItemStack(found), 0, 0);
        g.pose().popMatrix();
    }

    private Thumb thumb(String key, Supplier<BufferedImage> source) {
        if (thumbs.containsKey(key)) return thumbs.get(key);
        Thumb result = null;
        try {
            BufferedImage img = source.get();
            if (img != null) {
                double k = Math.min(1, 96.0 / Math.max(img.getWidth(), img.getHeight()));
                int w = Math.max(1, (int) (img.getWidth() * k)), h = Math.max(1, (int) (img.getHeight() * k));
                NativeImage n = new NativeImage(w, h, false);
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
                    n.setPixel(x, y, img.getRGB((int) (x / k), (int) (y / k)));
                Identifier id = Identifier.fromNamespaceAndPath("itemlook", "thumb/" + thumbs.size());
                minecraft.getTextureManager().register(id, new DynamicTexture(() -> "Plushki thumb", n));
                result = new Thumb(id, w, h);
            }
        } catch (RuntimeException e) { e.printStackTrace(); }
        thumbs.put(key, result);
        return result;
    }

    private Thumb fileThumb(Path f) {
        return thumb("file:" + f, () -> {
            try { return ImageIO.read(f.toFile()); } catch (java.io.IOException e) { return null; }
        });
    }

    private void picture(GuiGraphics g, Thumb t, int x, int y, int size) {
        if (t == null) return;
        float k = size / (float) Math.max(t.w, t.h);
        int w = Math.max(1, (int) (t.w * k)), h = Math.max(1, (int) (t.h * k));
        g.blit(RenderPipelines.GUI_TEXTURED, t.id, x + (size - w) / 2, y + (size - h) / 2, 0f, 0f, w, h, t.w, t.h, t.w, t.h);
    }

    private void releaseThumbs() {
        for (Thumb t : thumbs.values()) if (t != null) minecraft.getTextureManager().release(t.id);
        thumbs.clear();
    }

    private static String version() {
        return FabricLoader.getInstance().getModContainer("itemlook")
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("");
    }

    // ---------- test access ----------
    void testPicker(String kind, String key) { openPicker(kind, key, () -> { }); }
    void testDome() { domeAt = System.nanoTime(); }
    void testSide(String which) { side = which; sideAt = System.nanoTime(); }

    // ---------- actions ----------
    void openEditor(int openTab) {
        draft = new Properties();
        draft.putAll(ItemLook.CFG);
        editor = true;
        editAt = System.nanoTime();
        side = "";
        showTab(openTab);
    }

    void showTab(int next) {
        tab = next;
        scroll = 0;
        picker = "";
        tabAt = System.nanoTime();
        if (tab < SOUNDS) select(ItemCatalog.in(ItemCatalog.Category.values()[tab]).get(0));
    }

    /** puts a drawing from the editor on an item; takes effect with "Применить" */
    void useDrawing(ItemCatalog.Entry e, String file) {
        put(e.textureKey(), file);
        put(e.lookKey(), "custom");
        put(e.key("mask"), 0);    // no sword or circle cut over an own drawing
        say("Рисунок выбран. Нажми «Применить»");
    }

    private void select(ItemCatalog.Entry e) {
        selected = e;
        int c = d(e.colorKey(), 0xFFFFFF);
        float[] hsv = java.awt.Color.RGBtoHSB((c >> 16) & 255, (c >> 8) & 255, c & 255, null);
        hue = hsv[0];
        sat = hsv[1];
        val = hsv[2];
    }

    private void reset() {
        List<String> prefixes = new java.util.ArrayList<>();
        if (tab < SOUNDS) { if (selected != null) prefixes.add(selected.base() + "."); }
        else if (tab == SOUNDS) prefixes.add("sound.");
        else if (tab == EFFECTS) { prefixes.add("effect."); prefixes.add("world."); prefixes.add("fx."); prefixes.add("hat."); prefixes.add("ring."); prefixes.add("friend."); prefixes.add("keys."); prefixes.add("armor."); prefixes.add("sword."); prefixes.add("vstavai."); prefixes.add("syringe."); prefixes.add("hit."); prefixes.add("hand."); prefixes.add("hitbox."); prefixes.add("comet."); prefixes.add("glow."); }
        else if (menuPage) prefixes.add("menu.");
        else { String id = GuiSkins.IDS[guiIndex]; for (String k : new String[]{"image", "color", "opacity", "scale", "x", "y"}) prefixes.add("gui." + k + "." + id); }
        for (String key : draft.stringPropertyNames())
            for (String p : prefixes) if (p.endsWith(".") ? key.startsWith(p) : key.equals(p)) draft.remove(key);
        confirmClose = false;
        say("Сброшено. Нажми «Применить»");
    }

    private void apply() {
        if (!changed()) { say("Изменений нет"); return; }
        ItemLook.CFG.clear();
        ItemLook.CFG.putAll(draft);
        ItemLook.save();
        ItemLook.applyNow = true;
        say("Применено");
    }

    private void openPicker(String kind, String key, Runnable after) {
        picker = kind;
        pickerKey = key;
        afterPick = after;
        pickerPage = 0;
        pickerAt = System.nanoTime();
        refreshFiles();
    }

    private void refreshFiles() {
        releaseThumbs();
        ImageLibrary.ensure();
        boolean sound = picker.equals("sound");
        files = sound ? ImageLibrary.soundFiles() : ImageLibrary.imageFiles();
        rejected = ImageLibrary.unsupported(sound);
    }

    private void openFolder() {
        ImageLibrary.ensure();
        Util.getPlatform().openPath(picker.equals("sound") || tab == SOUNDS ? ImageLibrary.sounds() : ImageLibrary.images());
    }

    /** the system file window; where there is none (phones) files can be dropped or copied into the folder */
    private void chooseFile() {
        boolean sound = picker.equals("sound") || tab == SOUNDS;
        Thread t = new Thread(() -> {
            try {
                String path = TinyFileDialogs.tinyfd_openFileDialog(sound ? "Звук OGG" : "Картинка PNG, JPG или GIF",
                        null, null, null, false);
                if (path != null) minecraft.execute(() -> addFiles(List.of(Path.of(path))));
            } catch (Throwable e) {
                minecraft.execute(() -> say("Окно выбора недоступно, нажми «Папка»"));
            }
        }, "plushki-file-dialog");
        t.setDaemon(true);
        t.start();
    }

    private void addFiles(List<Path> added) {
        int n = 0;
        for (Path f : added) if (ImageLibrary.add(f)) n++;
        if (!picker.isEmpty()) refreshFiles();
        say(n > 0 ? "Добавлено файлов: " + n : "Нужен PNG, JPG, GIF или OGG Vorbis");
    }

    @Override public void onFilesDrop(List<Path> dropped) { addFiles(dropped); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() { releaseThumbs(); }

    @Override
    public void tick() {
        if (pressedAt != 0 && since(pressedAt) > .45f)
            throw new RuntimeException("Plushki Visuals: нажата кнопка самоуничтожения");
    }

    @Override
    public void onClose() {
        if (!picker.isEmpty()) picker = "";
        else if (changed() && !confirmClose) {
            confirmClose = true;
            say("Изменения не применены. Закрой ещё раз, чтобы выйти без них");
        } else if (editor) { editor = false; confirmClose = false; homeAt = System.nanoTime(); }
        else if (!side.isEmpty()) side = "";
        else super.onClose();
    }

    // ---------- drawing ----------
    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        hits.clear();
        sliders.clear();
        Anim.frame();
        // the first frame builds textures and takes long: the intro starts only after it
        if (framesDrawn < 2 && ++framesDrawn == 2) homeAt = System.nanoTime();
        scale = Math.max(.01f, Math.min(width / (float) W, height / (float) H));
        ox = (width - W * scale) / 2f;
        oy = (height - H * scale) / 2f;
        mx = (mouseX - ox) / scale;
        my = (mouseY - oy) / scale;
        Ui.pixel = scale * (float) minecraft.getWindow().getGuiScale();
        g.fill(0, 0, width, height, 0x880A0618);
        g.pose().pushMatrix();
        g.pose().translate(ox, oy);
        g.pose().scale(scale, scale);
        float time = since(opened);
        Theme.lights(g, time);
        Theme.particles(g, time);
        if (editor) editorPage(g); else homePage(g);
        Theme.decor(g, time);
        dome(g);
        Theme.toys(g);
        if (!toast.isEmpty() && since(toastAt) < 3.5f) {
            int w = Ui.width(toast) + 24;
            float in = Anim.back(Anim.at(toastAt, 0, .35f));
            int y = (int) (-20 + 24 * in);
            Ui.glass(g, (W - w) / 2, y, w, 18, 9, accent(), 1);
            Ui.center(g, toast, W / 2, y + 9, 0xFFFFFFFF);
        }
        g.pose().popMatrix();
    }

    private void homePage(GuiGraphics g) {
        boolean settings = side.equals("settings"), wide = !side.isEmpty();
        int cx = wide ? 168 : W / 2;
        float bob = Anim.on() ? (float) Math.sin(since(opened) * 1.4f) * 2 : 0;
        // buttons are drawn first, so that they come out from under the title
        String[] labels = {"▶  Открыть меню", "⚙  Настройки", "ⓘ  О моде", "Закрыть"};
        for (int i = 0; i < 4; i++) {
            final int n = i;
            float t = framesDrawn < 2 && Anim.on() ? 0 : Anim.at(homeAt, .25f + i * .09f, .8f);
            if (t <= 0) continue;
            float k = Anim.spring(t);
            int y = 108 + i * 46;
            g.pose().pushMatrix();
            g.pose().translate(0, (78 - y) * (1 - k));
            Anim.push(g, cx, y + 18, .6f + .4f * k);
            button(g, labels[i], cx - 115, y, 230, 36, i == 0, () -> {
                if (n == 0) openEditor(0);
                else if (n == 3) super.onClose();
                else {
                    String next = n == 1 ? "settings" : "about";
                    side = side.equals(next) ? "" : next;
                    sideAt = System.nanoTime();
                }
            });
            Anim.pop(g);
            g.pose().popMatrix();
        }
        float title = framesDrawn < 2 && Anim.on() ? 0 : Anim.at(homeAt, 0, .6f);
        if (title > 0) {
            Anim.push(g, cx, 52, Anim.spring(title));
            g.pose().pushMatrix();
            g.pose().translate(0, bob);            // whole units would make the title jump
            Ui.title(g, "Plushki", cx, 52, 5.5f, Ui.argb(Art.mix(0xFF000000 | accent(), 0xFFFFFFFF, .3), 1));
            g.pose().popMatrix();
            Anim.pop(g);
        }
        float ver = framesDrawn < 2 && Anim.on() ? 0 : Anim.at(homeAt, .2f, .5f);
        if (ver > .05f) {
            g.pose().pushMatrix();
            g.pose().translate(0, bob + 8 * (1 - Anim.out(ver)));
            Ui.center(g, "visuals v" + version(), cx, 84, Ui.argb(0xE3D6FF, ver));
            g.pose().popMatrix();
        }
        if (!wide) return;
        float in = Anim.back(Anim.at(sideAt, 0, .45f));
        g.pose().pushMatrix();
        g.pose().translate((1 - in) * 320, 0);
        Ui.glass(g, 322, 22, 304, 320, 18, accent(), 0);
        Ui.text(g, settings ? "Настройки" : "О моде", 338, 40, 0xFFFFFFFF);
        button(g, "✕", 592, 30, 24, 22, false, () -> side = "");
        if (settings) settingsPanel(g);
        else {
            String[] about = {"Внешний вид мечей, инструментов,", "еды, тотема, зелий и брони.",
                    "Свои картинки и звуки из галереи.", "Эффекты здоровья и смерти.",
                    "Фоны окон инвентаря.", "Темы меню и игрушки.", "", "Открыть меню: правый Shift"};
            String[] versions = {"1.7.4  Фото в окнах под клетками", "1.7.3  Исправлено стекло и заставка",
                    "1.7.2  Анимации, темы, игрушки,", "            цвет брони, обводка зелья",
                    "1.7.1  Меню Liquid Glass, галереи,", "            кнопка «Применить»",
                    "1.6.0  Доработки меню", "1.1.1  Новый звук булавы",
                    "1.1.0  Звуки лука и булавы", "1.0.1  Исправлен звук меча"};
            String[] lines = history ? versions : about;
            for (int i = 0; i < lines.length; i++) Ui.text(g, Ui.fit(lines[i], 280), 338, 70 + i * 19, 0xFFE8E0FF);
            button(g, history ? "Назад" : "История версий", 338, 312, 272, 22, false, () -> history = !history);
        }
        g.pose().popMatrix();
    }

    private void toggle(GuiGraphics g, String label, String key, boolean on, int x, int y, int w) {
        button(g, (on ? "✔ " : "") + label, x, y, w, 22, on, () -> {
            ItemLook.set(key, on ? 0 : 1);
            ItemLook.save();
        });
    }

    private void settingsPanel(GuiGraphics g) {
        int t = Theme.current();
        Ui.text(g, "Тема", 338, 62, 0xFFD9CCFF);
        for (int i = 0; i < Theme.NAMES.length; i++) {
            final int n = i;
            button(g, Theme.NAMES[i], 336 + i * 56, 70, 53, 22, t == i, () -> {
                ItemLook.set("visuals.theme", n);
                ItemLook.save();
            });
        }
        toggle(g, Theme.PARTICLES[t], "visuals.fx." + t, Theme.particlesOn(t), 336, 98, 136);
        toggle(g, Theme.DECOR[t], "visuals.deco." + t, Theme.decorOn(t), 476, 98, 137);
        toggle(g, "Фонарики", "visuals.lights", Theme.lightsOn(), 336, 124, 136);
        toggle(g, "Анимации", "visuals.animations", Anim.on(), 476, 124, 137);
        Ui.text(g, "Игрушки (их можно кидать)", 338, 160, 0xFFD9CCFF);
        for (int i = 0; i < Theme.TOYS.length; i++)
            toggle(g, Theme.TOYS[i], "visuals.toy." + i, Theme.toyOn(i), 336 + (i % 2) * 140, 169 + (i / 2) * 26, i % 2 == 0 ? 136 : 137);
        Ui.text(g, "Цвет меню", 338, 262, 0xFFD9CCFF);
        for (int i = 0; i < ACCENTS.length; i++) {
            final int n = i;
            int x = 338 + i * 34;
            float hover = Anim.hover("accent" + i, over(x, 273, 22, 22));
            Anim.push(g, x + 11, 284, 1 + .2f * hover);
            if (ItemLook.get("visuals.color", 0) == i) Ui.round(g, x - 2, 271, 26, 26, 13, 0xFFFFFFFF);
            Ui.round(g, x, 273, 22, 22, 11, Ui.argb(ACCENTS[i], 1));
            Anim.pop(g);
            hit(x, 273, 22, 22, () -> { ItemLook.set("visuals.color", n); ItemLook.save(); });
        }
    }

    private void editorPage(GuiGraphics g) {
        float in = Anim.at(editAt, 0, .45f);
        Anim.push(g, 58, 18, Anim.back(in));
        Ui.title(g, "Plushki", 58, 18, 2.6f, Ui.argb(Art.mix(0xFF000000 | accent(), 0xFFFFFFFF, .3), 1));
        Ui.text(g, "visuals v" + version(), 24, 38, 0xFFE3D6FF);
        Anim.pop(g);
        button(g, "✕", 600, 10, 28, 26, false, this::onClose);
        g.pose().pushMatrix();
        g.pose().translate(0, (1 - Anim.back(in)) * 40);
        Ui.glass(g, 10, 46, 620, 268, 18, accent(), 0);
        g.pose().popMatrix();
        for (int i = 0; i < TABS.length; i++) {
            final int n = i;
            int y = 51 + i * 26;
            g.pose().pushMatrix();
            g.pose().translate((1 - Anim.back(Anim.at(editAt, .05f + i * .035f, .4f))) * -150, 0);
            float hover = card(g, 16, y, 108, 24, 12, tab == i, .04f);
            item(g, TAB_ICONS[i], 22 + (int) (hover * 2), y + 4, 1);
            Ui.text(g, TABS[i], 43 + (int) (hover * 3), y + 12, 0xFFFFFFFF);
            Anim.pop(g);
            g.pose().popMatrix();
            hit(16, y, 108, 24, () -> showTab(n));
        }
        // the content slides in after every change of page
        float page = Anim.at(picker.isEmpty() ? tabAt : pickerAt, 0, .4f);
        g.pose().pushMatrix();
        g.pose().translate((1 - Anim.back(page)) * 46, 0);
        if (!picker.isEmpty()) pickerPanel(g);
        else if (tab < SOUNDS) itemsPanel(g);
        else if (tab == SOUNDS) soundsPanel(g);
        else if (tab == EFFECTS) effectsPanel(g);
        else guiPanel(g);
        g.pose().popMatrix();

        g.pose().pushMatrix();
        g.pose().translate(0, (1 - Anim.back(Anim.at(editAt, .15f, .45f))) * 60);
        Ui.glass(g, 10, 320, 620, 34, 17, accent(), 0);
        String hint = changed() ? "Есть изменения: нажми «Применить»"
                : tab < SOUNDS ? "Выбери предмет и настрой его вид" : "Файлы можно перетаскивать прямо в окно игры";
        Ui.text(g, hint, 26, 337, changed() ? 0xFFFFD98A : 0xFFD9CCFF);
        Anim.push(g, 562, 337, changed() && Anim.on() ? 1 + .035f * (float) Math.sin(since(opened) * 6) : 1);
        button(g, "✔  Применить", 500, 324, 122, 26, changed(), this::apply);
        button(g, "Сбросить", 406, 324, 88, 26, false, this::reset);
        if (tab < SOUNDS) button(g, "Нарисовать", 302, 324, 96, 26, false, () -> minecraft.setScreen(new TextureEditor(this)));
        if (tab == GUI) button(g, menuPage ? "← Окна" : "Фоны меню", 302, 324, 96, 26, false, () -> menuPage = !menuPage);
        Anim.pop(g);
        g.pose().popMatrix();
    }

    private void itemsPanel(GuiGraphics g) {
        List<ItemCatalog.Entry> entries = ItemCatalog.in(ItemCatalog.Category.values()[tab]);
        scroll = Math.max(0, Math.min(scroll, entries.size() - ROWS));
        for (int i = scroll; i < Math.min(entries.size(), scroll + ROWS); i++) {
            ItemCatalog.Entry e = entries.get(i);
            int y = 52 + (i - scroll) * 52;
            g.pose().pushMatrix();
            g.pose().translate((1 - Anim.back(Anim.at(tabAt, (i - scroll) * .06f, .35f))) * 60, 0);
            float hover = Anim.hover("row" + i, over(130, y, 314, 48));
            Ui.glass(g, 130, y, 314, 48, 15, accent(), hover * .3f);
            if (e == selected) Ui.round(g, 133, y + 8, 3, 32, 1, Ui.argb(accent(), 1));
            hit(130, y, 314, 48, () -> select(e));
            item(g, e.item(), 141, y + 8, 2);
            String[] words = e.title().split(" ", 2);
            if (words.length == 1) Ui.text(g, words[0], 178, y + 24, 0xFFFFFFFF);
            else {
                Ui.text(g, Ui.fit(words[0], 86), 178, y + 17, 0xFFFFFFFF);
                Ui.text(g, Ui.fit(words[1], 86), 178, y + 31, 0xFFFFFFFF);
            }
            String look = ItemLook.look(draft, e);
            int count = e.choices().size();
            for (int j = 0; j < count; j++) {
                ItemCatalog.Choice c = e.choices().get(j);
                int x = 441 - (count - j) * 43;
                card(g, x, y + 4, 40, 40, 12, look.equals(c.id()), .12f);
                preview(g, e, c.id(), x + 8, y + 6);
                Ui.small(g, c.label(), x + 20, y + 36, 37, 0xFFFFFFFF);
                Anim.pop(g);
                hit(x, y + 4, 40, 40, () -> {
                    select(e);
                    if (!c.id().equals("custom")) { put(e.lookKey(), c.id()); return; }
                    // a click on an own drawing takes it off again
                    if (look.equals("custom") && d(e.textureKey(), "").startsWith("plushki_draw_")) {
                        put(e.lookKey(), "vanilla");
                        draft.remove(e.key("mask"));
                        return;
                    }
                    // first click selects an assigned picture, another click changes it
                    if (look.equals("custom") || ImageLibrary.image(d(e.textureKey(), "")) == null)
                        openPicker("image", e.textureKey(), () -> put(e.lookKey(), "custom"));
                    else put(e.lookKey(), "custom");
                });
            }
            g.pose().popMatrix();
        }
        if (entries.size() > ROWS) {
            int thumbH = Math.max(24, 256 * ROWS / entries.size());
            int thumbY = 52 + (256 - thumbH) * scroll / (entries.size() - ROWS);
            Ui.round(g, 447, 52, 4, 256, 2, 0x33FFFFFF);
            Ui.round(g, 447, thumbY, 4, thumbH, 2, Ui.argb(accent(), 1));
        }
        sidePanel(g);
    }

    private void preview(GuiGraphics g, ItemCatalog.Entry e, String look, int x, int y) {
        String res = switch (look) {
            case "art" -> "face.png";
            case "whip" -> "whip.png";
            case "candy", "cutout" -> "candy.png";
            case "round", "shape" -> "totem.png";
            default -> null;
        };
        if (res != null) {
            picture(g, thumb("res:" + res, () -> {
                BufferedImage img = Art.res(res);
                return res.equals("totem.png") ? img.getSubimage(0, 0, img.getWidth(), img.getWidth()) : img;
            }), x, y, 24);
        } else if (look.equals("vanilla")) {
            // the game's own sprite, not item(): that one already wears the applied look
            if (e.category() == ItemCatalog.Category.POTIONS) sprite(g, "potion_overlay", x + 4, y + 4);
            sprite(g, PackBuilder.sprite(e.item()), x + 4, y + 4);
        }
        else {
            Path f = ImageLibrary.image(d(e.textureKey(), ""));
            if (f != null) picture(g, fileThumb(f), x, y, 24);
            else Ui.center(g, "+", x + 12, y + 12, 0xFFFFFFFF);
        }
    }

    private void sprite(GuiGraphics g, String name, int x, int y) {
        // animated textures are a vertical strip of frames: show only the first one
        picture(g, thumb("vanilla:" + name, () -> {
            var res = minecraft.getResourceManager().getResource(Identifier.fromNamespaceAndPath("minecraft", "textures/item/" + name + ".png"));
            if (res.isEmpty()) return null;
            try (var in = res.get().open()) {
                BufferedImage img = ImageIO.read(in);
                return img == null || img.getHeight() <= img.getWidth() ? img : img.getSubimage(0, 0, img.getWidth(), img.getWidth());
            } catch (java.io.IOException e) { return null; }
        }), x, y, 16);
    }

    /** colour and position of the selected item */
    private void sidePanel(GuiGraphics g) {
        ItemCatalog.Entry e = selected;
        Ui.glass(g, 456, 52, 168, 256, 15, accent(), 0);
        boolean armor = e.category() == ItemCatalog.Category.ARMOR;
        if (armor) positionTab = false;
        button(g, "Цвет", 462, 57, armor ? 156 : 76, 18, !positionTab, () -> positionTab = false);
        if (!armor) button(g, "Положение", 542, 57, 76, 18, positionTab, () -> positionTab = true);
        Ui.center(g, Ui.fit(e.title(), 156), 540, 85, 0xFFE8E0FF);
        if (positionTab) {
            String[][] rows = {{"size", "Размер"}, {"x", "Вправо / влево"}, {"y", "Вверх / вниз"}, {"z", "Ближе / дальше"}};
            for (int i = 1; i < rows.length; i++) {    // size: chat or Visuals
                String key = e.key(rows[i][0]);
                boolean size = i == 0;
                slider(g, rows[i][1], 466, 102 + i * 32, 148, d(key, size ? 100 : 0), size ? 50 : -100, size ? 200 : 100,
                        v -> put(key, v));
            }
            var category = e.category();
            if (category == ItemCatalog.Category.SWORDS || category == ItemCatalog.Category.APPLES
                    || category == ItemCatalog.Category.TOTEMS) {
                int mask = d(e.key("mask"), 0);
                boolean totem = category == ItemCatalog.Category.TOTEMS;
                String name = mask == 0 ? "без обрезки" : totem ? (mask == 2 ? "тотем" : "круг") : "по форме";
                button(g, "Своя картинка: " + name, 466, 240, 148, 22, false, () -> put(e.key("mask"), (mask + 1) % (totem ? 3 : 2)));
            }
            button(g, "Сбросить", 466, 280, 148, 22, false, () -> {
                for (String k : new String[]{"size", "x", "y", "z", "mask"}) draft.remove(e.key(k));
            });
            return;
        }
        // saturation / brightness field, one gradient per column
        for (int i = 0; i < 128; i++) {
            int top = java.awt.Color.HSBtoRGB(hue, i / 127f, 1);
            g.fillGradient(466 + i, 95, 467 + i, 165, top, 0xFF000000);
        }
        sliders.add(new Slider(466, 95, 128, -1, -1, null));
        Ui.round(g, 463 + (int) (sat * 127), 92 + (int) ((1 - val) * 69), 7, 7, 3, 0xFFFFFFFF);
        for (int i = 0; i < 70; i++) g.fill(602, 95 + i, 614, 96 + i, java.awt.Color.HSBtoRGB(i / 70f, 1, 1));
        g.fill(600, 94 + (int) (hue * 69), 616, 96 + (int) (hue * 69), 0xFFFFFFFF);
        sliders.add(new Slider(602, 95, 12, -2, -2, null));

        int color = d(e.colorKey(), 0xFFFFFF) & 0xFFFFFF;
        String hex = String.format(Locale.ROOT, "#%06X", color);
        Ui.round(g, 466, 172, 18, 18, 5, Ui.argb(color, 1));
        Ui.text(g, color == 0xFFFFFF ? "без цвета" : hex, 490, 181, 0xFFFFFFFF);
        button(g, "Копия", 570, 172, 44, 18, false, () -> {
            minecraft.keyboardHandler.setClipboard(hex);
            say("Скопировано " + hex);
        });
        for (int i = 0; i < SWATCHES.length; i++) {
            int c = SWATCHES[i], x = 466 + (i % 6) * 25, y = 198 + (i / 6) * 20;
            if (c == color) Ui.round(g, x - 2, y - 2, 22, 18, 5, 0xFFFFFFFF);
            Ui.round(g, x, y, 18, 14, 4, Ui.argb(c, 1));
            hit(x, y, 18, 14, () -> { put(e.colorKey(), c); select(e); });
        }
        button(g, "Без цвета", 466, 248, 148, 20, color == 0xFFFFFF, () -> { put(e.colorKey(), 0xFFFFFF); select(e); });
        if (e.category() == ItemCatalog.Category.POTIONS) Ui.small(g, "красится только окантовка", 540, 274, 156, 0xFFC9B8F0);
        if (armor) Ui.small(g, "значок и броня на игроке", 540, 274, 156, 0xFFC9B8F0);
        button(g, "Этот цвет всему разделу", 466, 282, 148, 22, false, () -> {
            for (ItemCatalog.Entry other : ItemCatalog.in(e.category())) put(other.colorKey(), color);
            say("Цвет задан всему разделу");
        });
    }

    private void soundsPanel(GuiGraphics g) {
        for (int i = 0; i < Sounds.IDS.length; i++) {
            final int n = i;
            int y = 52 + i * 28;
            String id = Sounds.IDS[i], modeKey = "sound." + id + ".mode", fileKey = "sound." + id + ".file";
            boolean builtIn = Sounds.BUILT_IN[i].length > 0;
            int mode = d(modeKey, builtIn ? Sounds.MOD : Sounds.OFF);
            Ui.glass(g, 130, y, 494, 26, 13, accent(), 0);
            Ui.text(g, Sounds.TITLES[i], 140, y + 13, 0xFFFFFFFF);
            if (builtIn) button(g, "Из мода", 290, y + 3, 62, 20, mode == Sounds.MOD, () -> put(modeKey, Sounds.MOD));
            button(g, n == Sounds.SWORD || n >= Sounds.SHOT && n <= Sounds.MACE ? "Выкл" : "Обычный",
                    356, y + 3, 62, 20, mode == Sounds.OFF, () -> put(modeKey, Sounds.OFF));
            String file = d(fileKey, "");
            boolean own = mode == Sounds.FILE && ImageLibrary.sound(file) != null;
            button(g, own ? "♪ " + file : "Из галереи…", 422, y + 3, 196, 20, own,
                    () -> openPicker("sound", fileKey, () -> put(modeKey, Sounds.FILE)));
        }
    }

    private void effectRow(GuiGraphics g, int y, String title, String note, String key, int def, String... options) {
        Ui.glass(g, 130, y, 494, 56, 16, accent(), 0);
        Ui.text(g, title, 144, y + 10, 0xFFFFFFFF);
        Ui.text(g, note, 320, y + 10, 0xFFC9B8F0);
        for (int i = 0; i < options.length; i++) {
            final int n = i;
            button(g, options[i], 144 + i * 118, y + 28, 112, 22, d(key, def) == i, () -> put(key, n));
        }
    }

    private void worldRow(GuiGraphics g, int y, String title, String key, String... options) {
        Ui.glass(g, 130, y, 494, 50, 16, accent(), 0);
        Ui.text(g, title, 144, y + 10, 0xFFFFFFFF);
        int w = 472 / options.length;
        for (int i = 0; i < options.length; i++) {
            final int n = i;
            button(g, options[i], 140 + i * w, y + 24, w - 6, 20, d(key, 0) == i, () -> put(key, n));
        }
    }

    private void cycle(GuiGraphics g, String key, String[] names, int x, int y, int w) {
        int now = Math.floorMod(d(key, 0), names.length);
        button(g, names[now], x, y, w, 20, false, () -> put(key, (now + 1) % names.length));
    }

    private void toggle(GuiGraphics g, String title, String key, int def, int x, int y, int w) {
        button(g, title, x, y, w, 20, d(key, def) == 1, () -> put(key, 1 - d(key, def)));
    }

    private void playersPanel(GuiGraphics g) {
        String[] titles = {"Фигуры вокруг игроков", "Хвост за игроком (цвет как у фигур)", "Шляпа (на тебе, от 3-го лица)", "Круги при прыжке", "Друзья и хитбокс"};
        for (int i = 0; i < 5; i++) {
            Ui.glass(g, 130, 52 + i * 46, 494, 44, 14, accent(), 0);
            Ui.text(g, titles[i], 144, 61 + i * 46, 0xFFFFFFFF);
        }
        String[] shapes = {"Выкл", "Кружки", "Звёзды", "Лампочки"};
        for (int i = 0; i < 4; i++) {
            final int n = i;
            button(g, shapes[i], 140 + i * 80, 72, 76, 20, d("fx.shape", 0) == i, () -> put("fx.shape", n));
        }
        cycle(g, "fx.color", Players.COLOR_NAMES, 462, 72, 76);
        toggle(g, "Хвост", "fx.tail", 1, 140, 118, 110);
        toggle(g, "Надеть", "hat.on", 0, 140, 164, 90);
        cycle(g, "hat.color", Players.COLOR_NAMES, 236, 164, 90);
        slider(g, "Размер", 340, 152, 270, d("hat.size", 100), 50, 160, v -> put("hat.size", v));
        toggle(g, "У меня", "ring.self", 0, 140, 210, 90);
        toggle(g, "У игроков", "ring.others", 0, 234, 210, 90);
        cycle(g, "ring.shape", new String[]{"Круг", "Квадрат", "Треугольник"}, 328, 210, 100);
        cycle(g, "ring.color", Players.COLOR_NAMES, 432, 210, 90);
        int size = d("ring.size", 100);
        button(g, size < 100 ? "Малый" : size > 100 ? "Большой" : "Средний", 526, 210, 90, 20, false,
                () -> put("ring.size", size < 100 ? 100 : size > 100 ? 60 : 160));
        cycle(g, "friend.color", Players.COLOR_NAMES, 140, 256, 70);
        button(g, "Друзья", 214, 256, 90, 20, false, () -> friendsPage = true);
        toggle(g, "Хитбоксы", "hitbox.on", 0, 360, 256, 120);
        cycle(g, "hitbox.color", Players.COLOR_NAMES, 486, 256, 120);
    }

    private void hitPanel(GuiGraphics g) {
        String[] titles = {"Цвет игрока при ударе", "Частицы при ударе", "Свечение у рук при ударе", "Предметы в руках (ещё: открой чат, двойной клик)"};
        int[] top = {52, 106, 160, 214}, height = {50, 50, 50, 68};
        for (int i = 0; i < 4; i++) {
            Ui.glass(g, 130, top[i], 494, height[i], 16, accent(), 0);
            Ui.text(g, titles[i], 144, top[i] + 10, 0xFFFFFFFF);
        }
        slider(g, "Насколько сильно", 144, 66, 300, d("hit.red", 30), 0, 100, v -> put("hit.red", v));
        button(g, Players.COLOR_NAMES[Math.floorMod(d("hit.color", 6), 7)], 470, 72, 140, 20, false,
                () -> put("hit.color", (d("hit.color", 6) + 1) % 7));
        toggle(g, "Включить", "hit.bits", 1, 140, 130, 90);
        cycle(g, "hit.bitcolor", Players.COLOR_NAMES, 236, 130, 90);
        slider(g, "Сколько", 340, 114, 270, d("hit.count", 14), 4, 40, v -> put("hit.count", v));
        toggle(g, "Включить", "glow.on", 0, 140, 184, 90);
        cycle(g, "glow.color", Players.COLOR_NAMES, 236, 184, 90);
        slider(g, "Размер в правой", 144, 238, 230, d("hand.right.size", 100), 30, 200, v -> put("hand.right.size", v));
        slider(g, "Размер в левой", 388, 238, 224, d("hand.left.size", 100), 30, 200, v -> put("hand.left.size", v));
        button(g, "Вернуть на место", 144, 258, 150, 20, false, () -> {
            for (String k : new String[]{"right.x", "right.y", "right.size", "left.x", "left.y", "left.size"}) put("hand." + k, k.endsWith("size") ? 100 : 0);
        });
    }

    private void friendsPanel(GuiGraphics g) {
        Ui.glass(g, 130, 52, 494, 226, 16, accent(), 0);
        var mc = minecraft;
        var chosen = new java.util.LinkedHashSet<String>();
        for (String n : d("friend.list", "").split(",")) if (!n.isEmpty()) chosen.add(n);
        var names = new java.util.TreeSet<>(chosen);
        if (mc.getConnection() != null && mc.player != null)
            for (var info : mc.getConnection().getOnlinePlayers())
                if (!info.getProfile().name().equals(mc.player.getGameProfile().name())) names.add(info.getProfile().name());
        if (names.isEmpty()) Ui.center(g, "Других игроков на сервере нет", 377, 150, 0xFFC9B8F0);
        int i = 0;
        for (String name : names) {
            if (i == 24) break;
            button(g, Ui.fit(name, 148), 140 + (i % 3) * 160, 62 + (i / 3) * 26, 154, 22, chosen.contains(name), () -> {
                if (!chosen.remove(name)) chosen.add(name);
                put("friend.list", String.join(",", chosen));
            });
            i++;
        }
        button(g, "← Назад", 140, 288, 110, 22, false, () -> friendsPage = false);
    }

    private boolean syringePage;

    private void syringePanel(GuiGraphics g) {
        Ui.glass(g, 130, 52, 494, 226, 16, accent(), 0);
        Ui.text(g, "Шприц вместо питья: на какие зелья", 144, 62, 0xFFFFFFFF);
        toggle(g, "Включён", "syringe.on", 1, 520, 58, 94);
        var off = new java.util.LinkedHashSet<String>();
        for (String k : draft.getProperty("syringe.off", ItemLook.getString("syringe.off", "")).split(",")) if (!k.isEmpty()) off.add(k);
        for (int i = 0; i < Syringe.KINDS.length; i++) {
            String kind = Syringe.KINDS[i];
            button(g, Syringe.TITLES[i], 140 + (i % 3) * 160, 90 + (i / 3) * 30, 154, 24, !off.contains(kind), () -> {
                if (!off.remove(kind)) off.add(kind);
                draft.setProperty("syringe.off", String.join(",", off));
                confirmClose = false;
            });
        }
        button(g, "← Назад", 140, 288, 110, 22, false, () -> syringePage = false);
    }

    private void hudPanel(GuiGraphics g) {
        String[] titles = {"Клавиши на экране", "Окно брони: кто под прицелом", "Меч в руке", "Удар мечом"};
        for (int i = 0; i < 4; i++) {
            Ui.glass(g, 130, 52 + i * 54, 494, 50, 16, accent(), 0);
            Ui.text(g, titles[i], 144, 62 + i * 54, 0xFFFFFFFF);
        }
        toggle(g, "Показать", "keys.on", 0, 140, 76, 90);
        slider(g, "Слева → справа", 240, 60, 180, d("keys.x", 2), 0, 100, v -> put("keys.x", v));
        slider(g, "Сверху → вниз", 434, 60, 180, d("keys.y", 45), 0, 100, v -> put("keys.y", v));
        toggle(g, "Показать", "armor.on", 0, 140, 130, 90);
        slider(g, "Слева → справа", 340, 114, 130, d("armor.x", 98), 0, 100, v -> put("armor.x", v));
        slider(g, "Сверху → вниз", 484, 114, 130, d("armor.y", 40), 0, 100, v -> put("armor.y", v));
        slider(g, "Наклон (0 = обычный)", 240, 168, 374, d("sword.tilt", 0), -90, 90, v -> put("sword.tilt", v));
        cycle(g, "sword.swing", new String[]{"Обычный", "Укол вперёд", "Вниз", "Вбок", "Без движения",
                "Круговой", "Крест-накрест", "Апперкот", "Вертушка"}, 140, 238, 140);
        slider(g, "Сила удара, %", 292, 222, 322, d("sword.power", 100), 20, 200, v -> put("sword.power", v));
    }

    private void effectsPanel(GuiGraphics g) {
        if (friendsPage) { friendsPanel(g); return; }
        if (syringePage) { syringePanel(g); return; }
        String[] names = {"Общее", "Игроки", "Бой", "Удар", "Мир"};
        int on = playersPage ? 1 : hudPage ? 2 : hitPage ? 3 : worldPage ? 4 : 0;
        for (int i = 0; i < names.length; i++) {
            final int n = i;
            button(g, names[i], 130 + i * 99, 288, 96, 22, on == i, () -> {
                playersPage = n == 1; hudPage = n == 2; hitPage = n == 3; worldPage = n == 4;
            });
        }
        if (hudPage) { hudPanel(g); return; }
        if (hitPage) { hitPanel(g); return; }
        if (playersPage) { playersPanel(g); return; }
        if (worldPage) {
            Ui.glass(g, 130, 52, 494, 50, 16, accent(), 0);
            slider(g, "Яркость (0 = как в игре)", 144, 58, 466, d("world.brightness", 0), 0, 100, v -> put("world.brightness", v));
            button(g, "Абсурд", 144, 82, 110, 18, d("world.absurd", 0) == 1, () -> put("world.absurd", 1 - d("world.absurd", 0)));
            toggle(g, "Кометы", "comet.on", 0, 262, 81, 100);
            cycle(g, "comet.color", Players.COLOR_NAMES, 368, 81, 100);
            worldRow(g, 106, "Время суток (только у тебя)", "world.time", "Как есть", "День", "Закат", "Ночь");
            worldRow(g, 160, "Погода (только у тебя)", "world.weather", "Как есть", "Ясно", "Дождь", "Гроза", "Снег");
            worldRow(g, 214, "Цвет неба", "world.sky", "Как есть", "Розовое", "Фиолет", "Чёрное", "Мятное");
            return;
        }
        effectRow(g, 52, "Низкое здоровье", "Звон и картинка от 3,5 сердец", "effect.health", 1, "Выключено", "Включено");
        effectRow(g, 110, "Фраза на экране смерти", "Три секунды на чёрном экране", "effect.death", 0, "Выключено", "Обидная", "Добрая");
        effectRow(g, 168, "Автовозрождение", "Без нажатия кнопки", "effect.autorespawn", 0, "Выключено", "Включено");
        Ui.glass(g, 130, 226, 494, 54, 16, accent(), 0);
        Ui.text(g, "Анимации", 144, 236, 0xFFFFFFFF);
        toggle(g, "Эффект «Вставай»", "vstavai.on", 1, 144, 252, 160);
        button(g, "Шприц →", 314, 252, 168, 20, false, () -> syringePage = true);
    }

    private void menuPanel(GuiGraphics g) {
        for (int i = 0; i < MenuBackground.KEYS.length; i++) {
            int y = 54 + i * 50;
            String key = "menu.image." + MenuBackground.KEYS[i];
            Path file = ImageLibrary.image(d(key, ""));
            Ui.glass(g, 130, y, 494, 44, 16, accent(), 0);
            if (file != null) picture(g, fileThumb(file), 138, y + 4, 36);
            Ui.text(g, MenuBackground.LABELS[i], 184, y + 18, 0xFFFFFFFF);
            button(g, "Из галереи…", 386, y + 11, 130, 22, false, () -> openPicker("image", key, () -> { }));
            button(g, "Убрать", 524, y + 11, 90, 22, false, () -> put(key, ""));
        }
    }

    private void guiPanel(GuiGraphics g) {
        if (menuPage) { menuPanel(g); return; }
        for (int i = 0; i < GuiSkins.IDS.length; i++) {
            final int n = i;
            int x = 130 + (i % 3) * 108, y = 52 + (i / 3) * 37;
            boolean has = ImageLibrary.image(d("gui.image." + GuiSkins.IDS[i], "")) != null;
            button(g, (has ? "● " : "") + GuiSkins.LABELS[i], x, y, 104, 33, guiIndex == i, () -> guiIndex = n);
        }
        String id = GuiSkins.IDS[guiIndex], imageKey = "gui.image." + id;
        Ui.glass(g, 456, 52, 168, 256, 15, accent(), 0);
        Ui.center(g, Ui.fit(GuiSkins.LABELS[guiIndex], 156), 540, 64, 0xFFFFFFFF);
        Path f = ImageLibrary.image(d(imageKey, ""));
        if (f != null) picture(g, fileThumb(f), 512, 72, 56);
        else Ui.center(g, "нет картинки", 540, 100, 0xFFC9B8F0);
        button(g, "Из галереи…", 466, 132, 148, 20, false, () -> openPicker("image", imageKey, () -> { }));
        String[] keys = {"opacity", "scale", "x", "y"}, names = {"Прозрачность", "Размер", "Смещение X", "Смещение Y"};
        int[] def = {100, 100, 0, 0}, min = {0, 50, -100, -100}, max = {100, 150, 100, 100};
        for (int i = 0; i < 4; i++) {
            String key = "gui." + keys[i] + "." + id;
            slider(g, names[i], 466, 160 + i * 24, 148, d(key, def[i]), min[i], max[i], v -> put(key, v));
        }
        button(g, "Убрать", 466, 260, 70, 20, false, () -> put(imageKey, ""));
        String colorKey = "gui.color." + id;
        int found = 0;
        for (int i = 0; i < GuiSkins.COLORS.length; i++) if (GuiSkins.COLORS[i] == d(colorKey, 0xC6C6C6)) found = i;
        int next = (found + 1) % GuiSkins.COLORS.length;
        button(g, GuiSkins.COLOR_NAMES[found], 544, 260, 70, 20, found != 0, () -> put(colorKey, GuiSkins.COLORS[next]));
        button(g, "Поставить на все окна", 466, 284, 148, 20, false, () -> {
            for (String other : GuiSkins.IDS) {
                put("gui.image." + other, d(imageKey, ""));
                put("gui.color." + other, d(colorKey, 0xC6C6C6));
                for (int i = 0; i < 4; i++) put("gui." + keys[i] + "." + other, d("gui." + keys[i] + "." + id, def[i]));
            }
            say("Фон поставлен на все окна");
        });
    }

    /** the media gallery or the sound gallery, over the content area */
    private void pickerPanel(GuiGraphics g) {
        boolean sound = picker.equals("sound");
        Path dir = sound ? ImageLibrary.sounds() : ImageLibrary.images();
        Ui.glass(g, 130, 52, 494, 256, 18, accent(), 0);
        Ui.text(g, sound ? "Галерея звуков (OGG)" : "Галерея медиа (PNG, JPG, GIF)", 144, 66, 0xFFFFFFFF);
        int per = sound ? 6 : 10;
        int pages = Math.max(1, (files.size() + per - 1) / per);
        pickerPage = Math.max(0, Math.min(pickerPage, pages - 1));
        for (int i = pickerPage * per; i < Math.min(files.size(), (pickerPage + 1) * per); i++) {
            Path f = files.get(i);
            String name = ImageLibrary.name(dir, f);
            int slot = i - pickerPage * per;
            boolean current = name.equals(d(pickerKey, ""));
            Runnable pick = () -> {
                put(pickerKey, name);
                afterPick.run();
                picker = "";
                tabAt = System.nanoTime();
            };
            float pop = Anim.back(Anim.at(pickerAt, slot * .04f, .35f));
            if (pop <= .01f) continue;
            if (sound) {
                Anim.push(g, 377, 88 + slot * 28, pop);
                button(g, name, 142, 76 + slot * 28, 470, 24, current, pick);
                Anim.pop(g);
            } else {
                int x = 142 + (slot % 5) * 95, y = 76 + (slot / 5) * 94;
                Anim.push(g, x + 45, y + 45, pop);
                card(g, x, y, 90, 90, 14, current, .07f);
                picture(g, fileThumb(f), x + 10, y + 5, 70);
                Ui.small(g, Ui.fit(name, 96), x + 45, y + 82, 80, 0xFFFFFFFF);
                Anim.pop(g);
                Anim.pop(g);
                hit(x, y, 90, 90, pick);
            }
        }
        if (files.isEmpty()) Ui.center(g, "Пока пусто. Нажми «Папка» и положи файлы туда", 377, 165, 0xFFD9CCFF);
        // say which files are there but cannot be used, and where the folder is
        if (!rejected.isEmpty()) Ui.small(g, "Не подходят по формату: " + String.join(", ", rejected), 377, 263, 470, 0xFFFFB4A8);
        Ui.small(g, "config/itemlook/" + (sound ? "sounds" : "images"), 525, 66, 180, 0xFFC9B8F0);
        button(g, "＋ Файл", 142, 278, 80, 22, false, this::chooseFile);
        button(g, "Папка", 226, 278, 70, 22, false, this::openFolder);
        button(g, "Обновить", 300, 278, 76, 22, false, () -> {
            refreshFiles();
            pickerAt = System.nanoTime();
            say("Найдено файлов: " + files.size());
        });
        button(g, "◀", 388, 278, 28, 22, false, () -> pickerPage--);
        Ui.center(g, (pickerPage + 1) + " / " + pages, 438, 289, 0xFFFFFFFF);
        button(g, "▶", 460, 278, 28, 22, false, () -> pickerPage++);
        button(g, "Назад", 542, 278, 70, 22, false, () -> { picker = ""; tabAt = System.nanoTime(); });
    }

    /** self-destruct: the first click opens the dome, the second presses the button and the game crashes */
    private void dome(GuiGraphics g) {
        int cx = editor ? 574 : 30, cy = 28;
        if (domeAt != 0 && since(domeAt) > 5 && pressedAt == 0) domeAt = 0;
        float t = domeAt == 0 ? 0 : Math.min(1, since(domeAt) / .4f);
        float open = t * t * (3 - 2 * t);
        if (open > 0) Ui.round(g, cx - 19, cy - 14, 38, 28, 14, Ui.argb(0xFF2828, open * .4f));
        Ui.round(g, cx - 15, cy, 30, 11, 5, 0xFF2D303E);
        int down = pressedAt != 0 ? 3 : 0;
        Ui.round(g, cx - 10, cy - 6 + down, 20, 11, 5, 0xFF96141E);
        Ui.round(g, cx - 10, cy - 8 + down, 20, 9, 4, 0xFFEB323C);
        g.pose().pushMatrix();                     // glass dome hinged on the left
        g.pose().translate(cx - 14, cy + 2);
        g.pose().rotate(-open * 1.9f);
        for (int i = 0; i < 14; i++) {
            int half = (int) Math.sqrt(14 * 14 - (14 - i) * (14 - i));
            g.fill(14 - half, -14 + i, 14 + half, -13 + i, Ui.argb(0xDCF0FF, .32f));
        }
        g.fill(5, -10, 10, -8, 0xE6FFFFFF);
        g.pose().popMatrix();
        hit(cx - 17, cy - 16, 34, 30, () -> {
            if (domeAt == 0) domeAt = System.nanoTime();
            else if (since(domeAt) > .4f && pressedAt == 0) pressedAt = System.nanoTime();
        });
    }

    // ---------- input ----------
    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        if (e.button() != 0) return super.mouseClicked(e, doubleClick);
        double x = (e.x() - ox) / scale, y = (e.y() - oy) / scale;
        if (Theme.grab(x, y)) return true;
        for (Slider s : sliders) {
            boolean field = s.min() == -1, hueBar = s.min() == -2;
            int h = field || hueBar ? 70 : 12;
            if (x >= s.x() - 2 && x <= s.x() + s.w() + 2 && y >= s.y() && y < s.y() + h) {
                dragging = s;
                drag(x, y);
                return true;
            }
        }
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (x >= h.x() && x < h.x() + h.w() && y >= h.y() && y < h.y() + h.h()) {
                Anim.press(h.key());
                h.action().run();
                break;
            }
        }
        return true;
    }

    private void drag(double x, double y) {
        Slider s = dragging;
        double k = Math.max(0, Math.min(1, (x - s.x()) / s.w()));
        double down = Math.max(0, Math.min(1, (y - s.y()) / 70));
        if (s.min() == -1) { sat = (float) k; val = (float) (1 - down); }
        else if (s.min() == -2) hue = (float) Math.min(.999, down);
        else { s.set().accept((int) Math.round(s.min() + k * (s.max() - s.min()))); return; }
        put(selected.colorKey(), java.awt.Color.HSBtoRGB(hue, sat, val) & 0xFFFFFF);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        Theme.move((e.x() - ox) / scale, (e.y() - oy) / scale);
        if (dragging != null) drag((e.x() - ox) / scale, (e.y() - oy) / scale);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        dragging = null;
        Theme.release();
        return super.mouseReleased(e);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (!editor || vertical == 0) return false;
        if (!picker.isEmpty()) pickerPage += vertical < 0 ? 1 : -1;
        else if (tab < SOUNDS) scroll += vertical < 0 ? 1 : -1;
        return true;
    }
}
