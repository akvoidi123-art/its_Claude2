package ru.itemlook;

import java.awt.EventQueue;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JFileChooser;
import javax.swing.filechooser.FileNameExtensionFilter;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Shared sound-library selector for the per-action sound editor. */
public final class SoundEditorScreen extends Screen {
    private static final int W = 600, H = 390;
    private static final String[] KEYS = {"weapon", "food", "potion"};
    private static final String[] TITLES = {"Оружие", "Еда", "Зелья"};
    private static final int[] ACCENT_COLORS = {0xA85CFF, 0xFF4FCB, 0x477BFF, 0x22B8D6, 0x45C878, 0xFFB347, 0xF04D70};
    private record Hit(int x, int y, int w, int h, Runnable action) { }

    private final Screen parent;
    private final List<Hit> hits = new ArrayList<>();
    private int selected;
    private int scroll;
    private List<Path> sounds = List.of();
    private float scale = 1, ox, oy;
    private String notice = "";

    public SoundEditorScreen(Screen parent) {
        super(Component.literal("Plushki Visuals — звуки"));
        this.parent = parent;
        ImageLibrary.ensure();
        refresh();
    }

    private void refresh() { sounds = ImageLibrary.sounds(); scroll = Math.min(scroll, Math.max(0, sounds.size() - 5)); }
    private void hit(int x, int y, int w, int h, Runnable action) { hits.add(new Hit(x, y, w, h, action)); }
    private int accent() {
        int index = Math.max(0, Math.min(ACCENT_COLORS.length - 1, ItemLook.get("visuals.color", 0)));
        return ACCENT_COLORS[index];
    }
    private void panel(GuiGraphics g, int x, int y, int w, int h, boolean active) {
        int style = Math.max(0, Math.min(2, ItemLook.get("visuals.style", 2)));
        if (style == 0) {
            g.fill(x, y, x + w, y + h, 0xE02B2B34);
            g.fill(x, y, x + w, y + 2, 0xFFB7B7C2);
        } else if (style == 1) {
            g.fill(x, y, x + w, y + h, 0xE5101424);
            g.fill(x, y, x + w, y + 1, (0xF5 << 24) | accent());
            g.fill(x + w - 1, y, x + w, y + h, 0xFF42E9FF);
            g.fill(x + 3, y + h - 4, x + Math.min(w - 3, 20), y + h - 3, (0xE6 << 24) | accent());
            g.fill(x + 3, y + h - 2, x + w - 3, y + h - 1, (0xB0 << 24) | accent());
        } else {
            g.fill(x, y, x + w, y + h, 0xB52B3550);
            g.fill(x, y, x + w, y + 1, 0xCCFFFFFF);
            g.fill(x, y + h - 1, x + w, y + h, (0xCC << 24) | accent());
            g.fill(x + 3, y + 3, x + w - 3, y + 5, 0x22FFFFFF);
            g.fill(x + 3, y + 5, x + w - 3, y + Math.min(h - 3, 9), 0x0FFFFFFF);
            g.fill(x + 1, y + 2, x + 2, y + h - 2, 0x44FFFFFF);
        }
        if (active) g.fill(x, y + h - 3, x + w, y + h, 0xFF000000 | accent());
    }
    private void text(GuiGraphics g, String value, int x, int y, int color) {
        g.drawString(font, value, x, y, color);
    }

    @Override public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        hits.clear();
        scale = Math.max(.01f, Math.min(width / (float) W, height / (float) H));
        ox = (width - W * scale) / 2f;
        oy = (height - H * scale) / 2f;
        g.fill(0, 0, width, height, 0x99060413);
        g.pose().pushMatrix();
        g.pose().translate(ox, oy);
        g.pose().scale(scale, scale);

        panel(g, 10, 10, 580, 370, false);
        text(g, "БИБЛИОТЕКА ЗВУКОВ", 24, 24, 0xFFFFFFFF);
        text(g, "Формат: OGG Vorbis · config/itemlook/sounds/", 24, 43, 0xFFBFC7D9);

        for (int i = 0; i < KEYS.length; i++) {
            int x = 24 + i * 184;
            panel(g, x, 68, 174, 42, selected == i);
            text(g, TITLES[i], x + 12, 84, 0xFFFFFFFF);
            String filename = ItemLook.getString("sound.editor." + KEYS[i], "");
            String state = filename.isBlank() ? "Не выбран" : filename;
            if (state.length() > 19) state = state.substring(0, 16) + "…";
            text(g, state, x + 12, 96, 0xFFBFC7D9);
            int tabIndex = i;
            hit(x, 68, 174, 42, () -> selected = tabIndex);
        }

        panel(g, 24, 122, 552, 30, false);
        text(g, "Файлы библиотеки", 36, 132, 0xFFFFFFFF);
        panel(g, 446, 125, 118, 24, false);
        text(g, "＋ Добавить OGG", 455, 133, 0xFFFFFFFF);
        hit(446, 125, 118, 24, this::chooseFile);

        int visible = 5, maxScroll = Math.max(0, sounds.size() - visible);
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        g.enableScissor(24, 158, 576, 326);
        for (int i = scroll; i < Math.min(sounds.size(), scroll + visible); i++) {
            Path file = sounds.get(i);
            String filename = file.getFileName().toString();
            int y = 162 + (i - scroll) * 32;
            boolean assigned = filename.equals(ItemLook.getString("sound.editor." + KEYS[selected], ""));
            panel(g, 28, y, 544, 28, assigned);
            text(g, filename, 40, y + 9, 0xFFFFFFFF);
            panel(g, 475, y + 3, 86, 22, false);
            text(g, assigned ? "Выбрано" : "Выбрать", 489, y + 10, 0xFFFFFFFF);
            hit(475, y + 3, 86, 22, () -> {
                boolean changed = ItemLook.setPersistentAndApply("sound.editor." + KEYS[selected], filename);
                notice = changed
                        ? "Файл назначен для: " + TITLES[selected] + " · ресурс-пак обновится"
                        : "Этот файл уже выбран";
            });
        }
        g.disableScissor();

        if (sounds.isEmpty()) {
            text(g, "Пока нет звуков. Добавь OGG Vorbis или положи файл в папку sounds.", 36, 184, 0xFFBFC7D9);
        } else if (sounds.size() > visible) {
            text(g, "Колёсико мыши — прокрутка списка", 36, 338, 0xFFBFC7D9);
        }
        if (!notice.isBlank()) text(g, notice, 36, 354, 0xFF9FE6C1);
        panel(g, 24, 342, 110, 26, false);
        text(g, "Обновить", 49, 351, 0xFFFFFFFF);
        hit(24, 342, 110, 26, () -> { refresh(); notice = "Список обновлён"; });
        panel(g, 420, 342, 156, 26, false);
        text(g, "← Назад", 472, 351, 0xFFFFFFFF);
        hit(420, 342, 156, 26, () -> minecraft.setScreen(parent));
        g.pose().popMatrix();
    }

    private void chooseFile() {
        EventQueue.invokeLater(() -> {
            JFileChooser chooser = new JFileChooser(ImageLibrary.soundsRoot().toFile());
            chooser.setDialogTitle("Добавить звук OGG Vorbis");
            chooser.setFileFilter(new FileNameExtensionFilter("OGG Vorbis", "ogg"));
            chooser.setAcceptAllFileFilterUsed(false);
            if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return;
            Path selectedFile = chooser.getSelectedFile().toPath();
            minecraft.execute(() -> {
                try {
                    Path imported = ImageLibrary.importSound(selectedFile);
                    refresh();
                    notice = "Добавлен: " + imported.getFileName();
                } catch (Exception ex) {
                    notice = "Не удалось добавить: нужен корректный OGG Vorbis";
                }
            });
        });
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);
        int x = (int) ((event.x() - ox) / scale), y = (int) ((event.y() - oy) / scale);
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
        int x = (int) ((mouseX - ox) / scale);
        int y = (int) ((mouseY - oy) / scale);
        // Only consume the wheel while the pointer is over the visible sound list.
        if (x < 24 || x >= 576 || y < 158 || y >= 326) return false;
        int maxScroll = Math.max(0, sounds.size() - 5);
        if (verticalAmount < 0) scroll = Math.min(maxScroll, scroll + 1);
        else if (verticalAmount > 0) scroll = Math.max(0, scroll - 1);
        return true;
    }
}
