package ru.itemlook;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Per-item editor shell. Selection and color values are stored under keys
 * derived from each registry ID, so editing one item never changes its siblings.
 */
public final class ItemEditorScreen extends Screen {
    private static final int BASE_W = 640, BASE_H = 420;
    private static final int[] ACCENT_COLORS = {0xA85CFF, 0xFF4FCB, 0x477BFF, 0x22B8D6, 0x45C878, 0xFFB347, 0xF04D70};
    private static final int[] SWATCHES = {
            0xFFFFFF, 0xFF4F79, 0xFF9A42, 0xFFE04A, 0xA7D84A, 0x35C98A,
            0x32C7D9, 0x438BFF, 0x765BFF, 0xB65BDF, 0xF18CCB, 0x777777
    };
    private record Hit(int x, int y, int w, int h, Runnable action) { }

    private final List<Hit> hits = new ArrayList<>();
    private ItemCatalog.Category category = ItemCatalog.Category.SWORDS;
    private int scroll;
    private float scale = 1f, offsetX, offsetY;
    private int accent;

    public ItemEditorScreen() {
        super(Component.literal("Plushki Visuals — редактор предметов"));
accent = ACCENT_COLORS[Math.max(0, Math.min(ACCENT_COLORS.length - 1, ItemLook.get("visuals.color", 0)))];
    }

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("itemlook", "textures/gui/liquid_glass/" + name + ".png");
    }

    private void drawTexture(GuiGraphics g, String name, int x, int y, int w, int h) {
        g.blit(RenderPipelines.GUI_TEXTURED, texture(name), x, y, 0, 0, w, h, w, h);
    }

    private int color(int rgb, int a) { return (a << 24) | (rgb & 0xFFFFFF); }
    private void hit(int x, int y, int w, int h, Runnable action) { hits.add(new Hit(x, y, w, h, action)); }
    private void panel(GuiGraphics g, int x, int y, int w, int h, boolean selected) {
        int style = 2; // The test branch always renders the Liquid Glass editor.
        if (style == 0) {
            g.fill(x, y, x + w, y + h, 0xE02B2B34);
            g.fill(x, y, x + w, y + 2, 0xFFB7B7C2);
            g.fill(x, y + h - 2, x + w, y + h, 0xFF17171D);
        } else if (style == 1) {
            g.fill(x, y, x + w, y + h, 0xE5101424);
            g.fill(x, y, x + w, y + 1, color(accent, 245));
            g.fill(x + w - 1, y, x + w, y + h, 0xFF42E9FF);
            g.fill(x + 3, y + h - 4, x + Math.min(w - 3, 20), y + h - 3, color(accent, 230));
            g.fill(x + 3, y + h - 2, x + w - 3, y + h - 1, color(accent, 185));
        } else {
            String panelTexture = (h >= 45 && w >= 300) ? "panel_item_preview" : "panel_main";
            drawTexture(g, panelTexture, x, y, w, h);
            g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color(accent, selected ? 235 : 95));
            if (selected) g.fill(x + 2, y + h - 4, x + w - 2, y + h - 2, 0x44FFFFFF);
        }
        if (selected) g.fill(x, y + h - 3, x + w, y + h, color(accent, 255));
    }

    private void centered(GuiGraphics g, String text, int cx, int cy, int rgb) {
        g.drawString(font, text, cx - font.width(text) / 2, cy - font.lineHeight / 2, rgb);
    }

    @Override public void onClose() {
        minecraft.setScreen(new VisualsMenu());
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() {
        ItemLook.save();
    }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        hits.clear();
        scale = Math.max(.01f, Math.min(width / (float) BASE_W, height / (float) BASE_H));
        offsetX = (width - BASE_W * scale) / 2f;
        offsetY = (height - BASE_H * scale) / 2f;
        int mx = (int) ((mouseX - offsetX) / scale);
        int my = (int) ((mouseY - offsetY) / scale);

        g.fill(0, 0, width, height, 0x99060413);
        g.pose().pushMatrix();
        g.pose().translate(offsetX, offsetY);
        g.pose().scale(scale, scale);

        panel(g, 10, 10, 620, 400, false);
        centered(g, "РЕДАКТОР ПРЕДМЕТОВ", 320, 29, 0xFFFFFFFF);

        int tabX = 18;
        for (ItemCatalog.Category c : ItemCatalog.Category.values()) {
            int w = c == ItemCatalog.Category.POTIONS ? 79 : c == ItemCatalog.Category.OTHER ? 67 : 84;
            boolean active = category == c;
            panel(g, tabX, 49, w - 4, 27, active);
            String iconName = switch (c.name()) {
                case "SWORDS" -> "category_swords";
                case "TOOLS" -> "category_tools";
                case "FOOD" -> "category_food";
                case "POTIONS" -> "category_potions";
                case "TOTEMS", "APPLES" -> "category_special";
                default -> "category_armor";
            };
            drawTexture(g, iconName, tabX + 5, 54, 16, 16);
            centered(g, c.title(), tabX + (w - 4) / 2 + 8, 62, active ? 0xFFFFFFFF : 0xFFD4D4E5);
            hit(tabX, 49, w - 4, 27, () -> { category = c; scroll = 0; });
            tabX += w;
        }

        List<ItemCatalog.Entry> entries = ItemCatalog.in(category);
        int rowTop = 87, rowHeight = 62, visible = 4;
        int maxScroll = Math.max(0, entries.size() - visible);
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        g.enableScissor(18, 85, 622, 366);
        for (int i = scroll; i < Math.min(entries.size(), scroll + visible); i++) {
            ItemCatalog.Entry entry = entries.get(i);
            int y = rowTop + (i - scroll) * rowHeight;
            panel(g, 18, y, 604, 56, false);
            g.drawString(font, entry.title(), 29, y + 6, 0xFFFFFFFF);
            String id = entry.registryId();
            int selected = ItemLook.get(entry.configKey(), entry.defaultChoice());
            int customChoice = entry.choices().indexOf("Своя");
            if (customChoice >= 0 && selected == customChoice) {
                panel(g, 493, y + 3, 118, 19, ItemLook.getString(entry.textureKey(), "").length() > 0);
                centered(g, "Выбрать картинку", 552, y + 12, 0xFFFFFFFF);
                hit(493, y + 3, 118, 19, () -> minecraft.setScreen(new GalleryScreen(entry, this)));
                String assigned = ItemLook.getString(entry.textureKey(), "");
                if (!assigned.isBlank()) {
                    String shown = assigned.length() > 23 ? assigned.substring(0, 20) + "…" : assigned;
                    g.drawString(font, shown, 350, y + 7, 0xFFBFC7D9);
                }
            }
            if (!entry.choices().isEmpty()) {
                int count = entry.choices().size();
                int buttonW = Math.min(126, 570 / count);
                int startX = 622 - count * (buttonW + 5);
                for (int j = 0; j < count; j++) {
                    final int choice = j;
                    int x = startX + j * (buttonW + 5);
                    boolean active = selected == j;
                    panel(g, x, y + 25, buttonW, 25, active);
                    centered(g, entry.choices().get(j), x + buttonW / 2, y + 37, active ? 0xFFFFFFFF : 0xFFD5D5E4);
                    hit(x, y + 25, buttonW, 25, () -> ItemLook.setPersistentAndApply(entry.configKey(), choice));
                }
            }
            if (entry.editorKind() == ItemCatalog.EditorKind.COLOR
                    || entry.editorKind() == ItemCatalog.EditorKind.COLOR_AND_CHOICE) {
                int chosen = ItemLook.get(entry.colorKey(), SWATCHES[0]);
                g.fill(31, y + 32, 49, y + 50, color(chosen, 255));
                panel(g, 58, y + 31, 126, 20, false);
                centered(g, String.format(java.util.Locale.ROOT, "#%06X", chosen & 0xFFFFFF), 121, y + 41, 0xFFFFFFFF);
                hit(58, y + 31, 126, 20, () -> minecraft.setScreen(new ColorPickerScreen(entry, this)));
                panel(g, 190, y + 31, 132, 20, false);
                centered(g, "Настроить цвет", 256, y + 41, 0xFFFFFFFF);
                hit(190, y + 31, 132, 20, () -> minecraft.setScreen(new ColorPickerScreen(entry, this)));
                // Quick swatches fit color-only rows. On potion rows they would
                // overlap the separate appearance-choice buttons; the full color
                // picker above remains available for COLOR_AND_CHOICE items.
                if (entry.editorKind() == ItemCatalog.EditorKind.COLOR) {
                    int swatchX = 338;
                    for (int rgb : SWATCHES) {
                        int x = swatchX;
                        g.fill(x, y + 35, x + 12, y + 47, color(rgb, 255));
                        if (chosen == rgb) {
                            g.fill(x - 1, y + 33, x + 13, y + 35, 0xFFFFFFFF);
                            g.fill(x - 1, y + 47, x + 13, y + 49, 0xFFFFFFFF);
                        }
                        hit(x - 2, y + 32, 16, 18, () -> ItemLook.setPersistentAndApply(entry.colorKey(), rgb));
                        swatchX += 17;
                    }
                }
            }
            if (entry.editorKind() == ItemCatalog.EditorKind.PLACEHOLDER) {
                centered(g, "Не придумано", 500, y + 24, 0xFFB8B8C8);
            }
        }
        g.disableScissor();

        if (entries.size() > visible) {
            int trackY = 90, trackH = 258;
            g.fill(627, trackY, 631, trackY + trackH, 0x665F6680);
            int thumbH = Math.max(28, trackH * visible / entries.size());
            int thumbY = trackY + (trackH - thumbH) * scroll / Math.max(1, maxScroll);
            g.fill(626, thumbY, 632, thumbY + thumbH, color(accent, 230));
            centered(g, "Колёсико мыши — прокрутка", 320, 375, 0xFFB9B9C9);
        }
        panel(g, 110, 375, 110, 27, false);
        centered(g, "Звуки", 165, 388, 0xFFFFFFFF);
        hit(110, 375, 110, 27, () -> minecraft.setScreen(new SoundEditorScreen(this)));

        panel(g, 235, 375, 170, 27, false);
        centered(g, "← Назад", 320, 388, 0xFFFFFFFF);
        hit(235, 375, 170, 27, () -> minecraft.setScreen(new VisualsMenu()));

        // Small scroll controls remain usable on touchpads and at compact resolutions.
        panel(g, 18, 375, 85, 27, false);
        centered(g, "▲", 60, 388, 0xFFFFFFFF);
        hit(18, 375, 85, 27, () -> scroll = Math.max(0, scroll - 1));
        panel(g, 537, 375, 85, 27, false);
        centered(g, "▼", 580, 388, 0xFFFFFFFF);
        hit(537, 375, 85, 27, () -> scroll = Math.min(maxScroll, scroll + 1));

        g.pose().popMatrix();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);
        int x = (int) ((event.x() - offsetX) / scale);
        int y = (int) ((event.y() - offsetY) / scale);
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (x >= h.x && x < h.x + h.w && y >= h.y && y < h.y + h.h) {
                h.action.run();
                return true;
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int logicalX = (int) ((mouseX - offsetX) / scale);
        int logicalY = (int) ((mouseY - offsetY) / scale);
        if (logicalX < 18 || logicalX >= 622 || logicalY < 85 || logicalY >= 366) return false;
        int maxScroll = Math.max(0, ItemCatalog.in(category).size() - 4);
        if (verticalAmount < 0) scroll = Math.min(maxScroll, scroll + 1);
        else if (verticalAmount > 0) scroll = Math.max(0, scroll - 1);
        return true;
    }
}
