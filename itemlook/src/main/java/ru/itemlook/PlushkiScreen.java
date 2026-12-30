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
    private static final String[] TABS = {"Мечи", "Инструменты", "Яблоки", "Еда", "Тотемы", "Зелья", "Звуки", "Эффекты", "Интерфейс"};
    private static final String[] TAB_ICONS = {"diamond_sword", "diamond_pickaxe", "apple", "bread", "totem_of_undying",
            "potion", "note_block", "nether_star", "chest"};
    private static final int SOUNDS = 6, EFFECTS = 7, GUI = 8;

    private record Hit(int x, int y, int w, int h, Runnable action) { }
    private record Slider(int x, int y, int w, int min, int max, IntConsumer set) { }
    private record Thumb(Identifier id, int w, int h) { }

    private final List<Hit> hits = new ArrayList<>();
    private final List<Slider> sliders = new ArrayList<>();
    private final Map<String, Thumb> thumbs = new HashMap<>();
    private Properties draft = new Properties();
    private boolean editor, positionTab, confirmClose;
    private String side = "";                      // home side panel: "", "settings", "about"
    private int tab, scroll, pickerPage, guiIndex;
    private ItemCatalog.Entry selected = ItemCatalog.all().get(0);
    private float hue, sat, val = 1;
    private String picker = "", pickerKey = "";    // picker: "", "image", "sound"
    private Runnable afterPick = () -> { };
    private List<Path> files = List.of();
    private Slider dragging;
    private String toast = "";
    private long toastAt, domeAt, pressedAt;
    private final long opened = System.nanoTime();
    private float scale = 1, ox, oy;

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
    private void hit(int x, int y, int w, int h, Runnable r) { hits.add(new Hit(x, y, w, h, r)); }

    private void button(GuiGraphics g, String label, int x, int y, int w, int h, boolean active, Runnable r) {
        Ui.glass(g, x, y, w, h, 7, accent(), active);
        Ui.center(g, Ui.fit(label, w - 6), x + w / 2, y + h / 2, 0xFFFFFFFF);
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
        return thumb("file:" + f.getFileName(), () -> {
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

    // ---------- actions ----------
    void openEditor(int openTab) {
        draft = new Properties();
        draft.putAll(ItemLook.CFG);
        editor = true;
        side = "";
        showTab(openTab);
    }

    void showTab(int next) {
        tab = next;
        scroll = 0;
        picker = "";
        if (tab < SOUNDS) select(ItemCatalog.in(ItemCatalog.Category.values()[tab]).get(0));
    }

    private void select(ItemCatalog.Entry e) {
        selected = e;
        int c = d(e.colorKey(), 0xFFFFFF);
        float[] hsv = java.awt.Color.RGBtoHSB((c >> 16) & 255, (c >> 8) & 255, c & 255, null);
        hue = hsv[0];
        sat = hsv[1];
        val = hsv[2];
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
        refreshFiles();
    }

    private void refreshFiles() {
        releaseThumbs();
        ImageLibrary.ensure();
        files = picker.equals("sound") ? ImageLibrary.soundFiles() : ImageLibrary.imageFiles();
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
        } else if (editor) { editor = false; confirmClose = false; }
        else if (!side.isEmpty()) side = "";
        else super.onClose();
    }

    // ---------- drawing ----------
    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        hits.clear();
        sliders.clear();
        scale = Math.max(.01f, Math.min(width / (float) W, height / (float) H));
        float intro = animations() ? Math.min(1, since(opened) / .25f) : 1;
        ox = (width - W * scale) / 2f;
        oy = (height - H * scale) / 2f + (1 - intro) * (1 - intro) * 14;
        g.fill(0, 0, width, height, 0x660A0618);
        g.pose().pushMatrix();
        g.pose().translate(ox, oy);
        g.pose().scale(scale, scale);
        if (editor) editorPage(g); else homePage(g);
        dome(g);
        if (!toast.isEmpty() && since(toastAt) < 3.5f) {
            int w = Ui.width(toast) + 20;
            Ui.glass(g, (W - w) / 2, 2, w, 18, 8, accent(), true);
            Ui.center(g, toast, W / 2, 11, 0xFFFFFFFF);
        }
        g.pose().popMatrix();
    }

    private void homePage(GuiGraphics g) {
        int cx = side.isEmpty() ? W / 2 : 230;
        float bob = animations() ? (float) Math.sin(since(opened) * 1.4f) * 2 : 0;
        Ui.title(g, "Plushki", cx, (int) (52 + bob), 5.5f, Ui.argb(Art.mix(0xFF000000 | accent(), 0xFFFFFFFF, .25), 1));
        Ui.center(g, "visuals v" + version(), cx, (int) (84 + bob), 0xFFE3D6FF);
        String[] labels = {"▶  Открыть меню", "⚙  Настройки", "ⓘ  О моде", "Закрыть"};
        for (int i = 0; i < 4; i++) {
            final int n = i;
            button(g, labels[i], cx - 115, 108 + i * 46, 230, 36, i == 0, () -> {
                if (n == 0) openEditor(0);
                else if (n == 1) side = side.equals("settings") ? "" : "settings";
                else if (n == 2) side = side.equals("about") ? "" : "about";
                else super.onClose();
            });
        }
        if (side.isEmpty()) return;
        Ui.glass(g, 410, 70, 214, 250, 10, accent(), false);
        Ui.text(g, side.equals("settings") ? "Настройки" : "О моде", 424, 88, 0xFFFFFFFF);
        button(g, "✕", 594, 78, 22, 20, false, () -> side = "");
        if (side.equals("settings")) {
            Ui.text(g, "Цвет меню", 424, 120, 0xFFD9CCFF);
            for (int i = 0; i < ACCENTS.length; i++) {
                final int n = i;
                int x = 424 + i * 26;
                if (ItemLook.get("visuals.color", 0) == i) Ui.round(g, x - 2, 130, 22, 22, 11, 0xFFFFFFFF);
                Ui.round(g, x, 132, 18, 18, 9, Ui.argb(ACCENTS[i], 1));
                hit(x, 132, 18, 18, () -> { ItemLook.set("visuals.color", n); ItemLook.save(); });
            }
            button(g, animations() ? "Анимации: вкл" : "Анимации: выкл", 424, 170, 186, 28, animations(), () -> {
                ItemLook.set("visuals.animations", animations() ? 0 : 1);
                ItemLook.save();
            });
        } else {
            String[] about = {"Внешний вид мечей, инструментов,", "еды, тотема и зелий.",
                    "Свои картинки и звуки из галереи.", "Эффекты здоровья и смерти.",
                    "Фоны окон инвентаря.", "", "Открыть меню: правый Shift"};
            for (int i = 0; i < about.length; i++) Ui.text(g, about[i], 424, 120 + i * 18, 0xFFE8E0FF);
        }
    }

    private void editorPage(GuiGraphics g) {
        Ui.title(g, "Plushki", 58, 18, 2.6f, Ui.argb(Art.mix(0xFF000000 | accent(), 0xFFFFFFFF, .25), 1));
        Ui.text(g, "visuals v" + version(), 24, 38, 0xFFE3D6FF);
        button(g, "✕", 600, 10, 28, 26, false, this::onClose);
        Ui.glass(g, 10, 46, 620, 268, 12, accent(), false);
        for (int i = 0; i < TABS.length; i++) {
            final int n = i;
            int y = 52 + i * 29;
            Ui.glass(g, 16, y, 108, 26, 7, accent(), tab == i);
            item(g, TAB_ICONS[i], 21, y + 5, 1);
            Ui.text(g, TABS[i], 42, y + 13, 0xFFFFFFFF);
            hit(16, y, 108, 26, () -> showTab(n));
        }
        if (!picker.isEmpty()) pickerPanel(g);
        else if (tab < SOUNDS) itemsPanel(g);
        else if (tab == SOUNDS) soundsPanel(g);
        else if (tab == EFFECTS) effectsPanel(g);
        else guiPanel(g);

        Ui.glass(g, 10, 320, 620, 34, 10, accent(), false);
        String hint = changed() ? "Есть изменения: нажми «Применить»"
                : tab < SOUNDS ? "Выбери предмет и настрой его вид" : "Файлы можно перетаскивать прямо в окно игры";
        Ui.text(g, hint, 24, 337, changed() ? 0xFFFFD98A : 0xFFD9CCFF);
        button(g, "✔  Применить", 500, 324, 124, 26, changed(), this::apply);
    }

    private void itemsPanel(GuiGraphics g) {
        List<ItemCatalog.Entry> entries = ItemCatalog.in(ItemCatalog.Category.values()[tab]);
        scroll = Math.max(0, Math.min(scroll, entries.size() - ROWS));
        for (int i = scroll; i < Math.min(entries.size(), scroll + ROWS); i++) {
            ItemCatalog.Entry e = entries.get(i);
            int y = 52 + (i - scroll) * 52;
            Ui.glass(g, 130, y, 314, 48, 9, accent(), false);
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
                Ui.glass(g, x, y + 4, 40, 40, 7, accent(), look.equals(c.id()));
                preview(g, e, c.id(), x + 8, y + 6);
                Ui.small(g, c.label(), x + 20, y + 36, 37, 0xFFFFFFFF);
                hit(x, y + 4, 40, 40, () -> {
                    select(e);
                    if (!c.id().equals("custom")) { put(e.lookKey(), c.id()); return; }
                    // first click selects an assigned picture, another click changes it
                    if (look.equals("custom") || ImageLibrary.image(d(e.textureKey(), "")) == null)
                        openPicker("image", e.textureKey(), () -> put(e.lookKey(), "custom"));
                    else put(e.lookKey(), "custom");
                });
            }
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
        g.blit(RenderPipelines.GUI_TEXTURED, Identifier.fromNamespaceAndPath("minecraft", "textures/item/" + name + ".png"),
                x, y, 0f, 0f, 16, 16, 16, 16, 16, 16);
    }

    /** colour and position of the selected item */
    private void sidePanel(GuiGraphics g) {
        ItemCatalog.Entry e = selected;
        Ui.glass(g, 456, 52, 168, 256, 9, accent(), false);
        button(g, "Цвет", 462, 57, 76, 18, !positionTab, () -> positionTab = false);
        button(g, "Положение", 542, 57, 76, 18, positionTab, () -> positionTab = true);
        Ui.center(g, Ui.fit(e.title(), 156), 540, 85, 0xFFE8E0FF);
        if (positionTab) {
            String[][] rows = {{"size", "Размер"}, {"x", "Вправо / влево"}, {"y", "Вверх / вниз"}, {"z", "Ближе / дальше"}};
            for (int i = 0; i < rows.length; i++) {
                String key = e.key(rows[i][0]);
                boolean size = i == 0;
                slider(g, rows[i][1], 466, 102 + i * 32, 148, d(key, size ? 100 : 0), size ? 50 : -100, size ? 200 : 100,
                        v -> put(key, v));
            }
            var category = e.category();
            if (category == ItemCatalog.Category.SWORDS || category == ItemCatalog.Category.APPLES
                    || category == ItemCatalog.Category.TOTEMS) {
                int mask = d(e.key("mask"), 1);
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
        button(g, "Этот цвет всему разделу", 466, 280, 148, 22, false, () -> {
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
            Ui.glass(g, 130, y, 494, 26, 7, accent(), false);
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
        Ui.glass(g, 130, y, 494, 70, 9, accent(), false);
        Ui.text(g, title, 144, y + 15, 0xFFFFFFFF);
        Ui.text(g, note, 144, y + 31, 0xFFC9B8F0);
        for (int i = 0; i < options.length; i++) {
            final int n = i;
            button(g, options[i], 144 + i * 118, y + 42, 112, 22, d(key, def) == i, () -> put(key, n));
        }
    }

    private void effectsPanel(GuiGraphics g) {
        effectRow(g, 56, "Низкое здоровье", "Звон и картинка, когда остаётся 3,5 сердца и меньше", "effect.health", 1, "Выключено", "Включено");
        effectRow(g, 134, "Фраза на экране смерти", "Три секунды на чёрном экране", "effect.death", 0, "Выключено", "Обидная", "Добрая");
        effectRow(g, 212, "Автовозрождение", "Возродиться без нажатия кнопки", "effect.autorespawn", 0, "Выключено", "Включено");
    }

    private void guiPanel(GuiGraphics g) {
        for (int i = 0; i < GuiSkins.IDS.length; i++) {
            final int n = i;
            int x = 130 + (i % 3) * 108, y = 52 + (i / 3) * 37;
            boolean has = ImageLibrary.image(d("gui.image." + GuiSkins.IDS[i], "")) != null;
            button(g, (has ? "● " : "") + GuiSkins.LABELS[i], x, y, 104, 33, guiIndex == i, () -> guiIndex = n);
        }
        String id = GuiSkins.IDS[guiIndex], imageKey = "gui.image." + id;
        Ui.glass(g, 456, 52, 168, 256, 9, accent(), false);
        Ui.center(g, Ui.fit(GuiSkins.LABELS[guiIndex], 156), 540, 64, 0xFFFFFFFF);
        Path f = ImageLibrary.image(d(imageKey, ""));
        if (f != null) picture(g, fileThumb(f), 512, 72, 56);
        else Ui.center(g, "нет картинки", 540, 100, 0xFFC9B8F0);
        button(g, "Из галереи…", 466, 132, 148, 20, false, () -> openPicker("image", imageKey, () -> { }));
        String[] keys = {"opacity", "scale", "x", "y"}, names = {"Прозрачность", "Размер", "Смещение X", "Смещение Y"};
        int[] def = {58, 100, 0, 0}, min = {0, 50, -100, -100}, max = {100, 150, 100, 100};
        for (int i = 0; i < 4; i++) {
            String key = "gui." + keys[i] + "." + id;
            slider(g, names[i], 466, 160 + i * 24, 148, d(key, def[i]), min[i], max[i], v -> put(key, v));
        }
        button(g, "Убрать", 466, 260, 148, 20, false, () -> put(imageKey, ""));
        button(g, "Поставить на все окна", 466, 284, 148, 20, false, () -> {
            for (String other : GuiSkins.IDS) {
                put("gui.image." + other, d(imageKey, ""));
                for (int i = 0; i < 4; i++) put("gui." + keys[i] + "." + other, d("gui." + keys[i] + "." + id, def[i]));
            }
            say("Фон поставлен на все окна");
        });
    }

    /** the media gallery or the sound gallery, over the content area */
    private void pickerPanel(GuiGraphics g) {
        boolean sound = picker.equals("sound");
        Ui.glass(g, 130, 52, 494, 256, 9, accent(), false);
        Ui.text(g, sound ? "Галерея звуков (OGG)" : "Галерея медиа (PNG, JPG, GIF)", 142, 66, 0xFFFFFFFF);
        int per = sound ? 7 : 10;
        int pages = Math.max(1, (files.size() + per - 1) / per);
        pickerPage = Math.max(0, Math.min(pickerPage, pages - 1));
        for (int i = pickerPage * per; i < Math.min(files.size(), (pickerPage + 1) * per); i++) {
            Path f = files.get(i);
            String name = f.getFileName().toString();
            int slot = i - pickerPage * per;
            boolean current = name.equals(d(pickerKey, ""));
            Runnable pick = () -> {
                put(pickerKey, name);
                afterPick.run();
                picker = "";
            };
            if (sound) button(g, name, 142, 76 + slot * 28, 470, 24, current, pick);
            else {
                int x = 142 + (slot % 5) * 95, y = 76 + (slot / 5) * 100;
                Ui.glass(g, x, y, 90, 96, 8, accent(), current);
                picture(g, fileThumb(f), x + 9, y + 4, 72);
                Ui.center(g, Ui.fit(name, 82), x + 45, y + 86, 0xFFFFFFFF);
                hit(x, y, 90, 96, pick);
            }
        }
        if (files.isEmpty()) Ui.center(g, "Пока пусто. Добавь файл или положи его в папку", 377, 170, 0xFFD9CCFF);
        button(g, "＋ Файл", 142, 282, 80, 20, false, this::chooseFile);
        button(g, "Папка", 226, 282, 70, 20, false, this::openFolder);
        button(g, "Обновить", 300, 282, 70, 20, false, this::refreshFiles);
        button(g, "◀", 384, 282, 28, 20, false, () -> pickerPage--);
        Ui.center(g, (pickerPage + 1) + " / " + pages, 434, 292, 0xFFFFFFFF);
        button(g, "▶", 456, 282, 28, 20, false, () -> pickerPage++);
        button(g, "Назад", 542, 282, 70, 20, false, () -> picker = "");
    }

    /** self-destruct: the first click opens the dome, the second presses the button and the game crashes */
    private void dome(GuiGraphics g) {
        int cx = editor ? 574 : 612, cy = 24;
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
        if (dragging != null) drag((e.x() - ox) / scale, (e.y() - oy) / scale);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        dragging = null;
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
