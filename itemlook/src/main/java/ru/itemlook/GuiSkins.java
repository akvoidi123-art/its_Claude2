package ru.itemlook;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/**
 * Bakes a library picture into the grey panel of a vanilla window texture. The game then draws slots,
 * arrows, items and the player model over it, as usual. No Minecraft classes here.
 */
public final class GuiSkins {
    public static final String[] IDS = {"inventory","crafting","chest","furnace","blast_furnace","smoker","anvil","smithing","enchanting","brewing","hopper","dispenser","beacon","villager","horse","shulker","cartography","grindstone","loom","stonecutter","crafter"};
    public static final String[] LABELS = {"Инвентарь","Верстак","Сундук","Печь","Плавильная печь","Коптильня","Наковальня","Кузнечный стол","Чары","Зельеварка","Воронка","Раздатчик","Маяк","Торговля","Лошадь","Шалкер","Картографический стол","Точило","Ткацкий станок","Камнерез","Автокрафтер"};
    /** file names in textures/gui/container, in the order of IDS */
    static final String[] FILES = {"inventory","crafting_table","generic_54","furnace","blast_furnace","smoker","anvil","smithing","enchanting_table","brewing_stand","hopper","dispenser","beacon","villager","horse","shulker_box","cartography_table","grindstone","loom","stonecutter","crafter"};
    /** the grey of the vanilla panel */
    private static final int PANEL = 0xFFC6C6C6;

    static final int[] COLORS = {0xC6C6C6, 0xF2B8D0, 0xC9B3F5, 0xAECBFA, 0xB5E8CF, 0xF5E3A3, 0xF4B6A6, 0x8A8A99};
    static final String[] COLOR_NAMES = {"Обычный", "Розовый", "Сирень", "Голубой", "Мятный", "Жёлтый", "Коралл", "Тёмный"};

    private GuiSkins() {}

    static int width(String id) { return id.equals("beacon") ? 230 : id.equals("villager") ? 276 : 176; }
    static int height(String id) { return id.equals("chest") ? 222 : id.equals("beacon") ? 219 : id.equals("hopper") ? 133 : 166; }

    /** k texture pixels per interface pixel, so the picture keeps its detail */
    static BufferedImage bake(BufferedImage window, BufferedImage picture, int width, int height, int k,
                              int opacity, int size, int dx, int dy, int panel) {
        int w = Math.max(1, width * size / 100), h = Math.max(1, height * size / 100);
        int left = ((width - w) / 2 + dx) * k, top = ((height - h) / 2 + dy) * k;
        BufferedImage fitted = picture == null ? null : cover(picture, w * k, h * k);
        int percent = Math.max(0, Math.min(100, opacity));
        BufferedImage out = new BufferedImage(window.getWidth() * k, window.getHeight() * k, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < out.getHeight(); y++) for (int x = 0; x < out.getWidth(); x++) {
            int color = window.getRGB(x / k, y / k);
            int u = x - left, v = y - top;
            if (color == PANEL && x < width * k && y < height * k) {
                color = 0xFF000000 | panel;
                if (fitted != null && u >= 0 && v >= 0 && u < fitted.getWidth() && v < fitted.getHeight())
                    color = mix(color, fitted.getRGB(u, v), percent);
            }
            out.setRGB(x, y, color);
        }
        return out;
    }

    /** the middle of the picture in the window's proportions (cropped, never stretched) */
    private static BufferedImage cover(BufferedImage src, int w, int h) {
        double s = Math.max((double) w / src.getWidth(), (double) h / src.getHeight());
        int cw = Math.max(1, Math.min(src.getWidth(), (int) Math.round(w / s)));
        int ch = Math.max(1, Math.min(src.getHeight(), (int) Math.round(h / s)));
        BufferedImage img = src.getSubimage((src.getWidth() - cw) / 2, (src.getHeight() - ch) / 2, cw, ch);
        // scaling down in halves keeps big photos smooth
        while (img.getWidth() >= w * 2 && img.getHeight() >= h * 2) img = resize(img, img.getWidth() / 2, img.getHeight() / 2);
        return resize(img, w, h);
    }

    private static BufferedImage resize(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    private static int mix(int under, int over, int percent) {
        int a = (over >>> 24) * percent / 100, out = 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8)
            out |= ((((over >> shift) & 255) * a + ((under >> shift) & 255) * (255 - a)) / 255) << shift;
        return out;
    }
}
