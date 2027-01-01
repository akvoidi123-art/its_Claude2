package ru.itemlook;

import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.List;
import javax.imageio.ImageIO;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Pixel editor, 32×32 or 64×64. The drawing goes into the image library and is put on a chosen item. */
final class TextureEditor extends Screen {
    private static final String[] TOOLS = {"Карандаш", "Ластик", "Заливка", "Пипетка"};
    private static final int[] PALETTE = {
            0xFF000000, 0xFF555555, 0xFFAAAAAA, 0xFFFFFFFF, 0xFF7A4A21, 0xFFC68642, 0xFFFF3B3B, 0xFF8E1020,
            0xFFFF8A00, 0xFFFFD21F, 0xFF9BE22D, 0xFF1E8C3A, 0xFF35E0C8, 0xFF2BA6FF, 0xFF1D3FB8, 0xFF7B4DFF,
            0xFFC07CFF, 0xFFFF6FB5, 0xFFB0256E, 0xFFFFC9A3};
    private final PlushkiScreen menu;
    private int size = 32, tool, color = 0xFF7B4DFF;
    private int[] pixels = new int[32 * 32];
    private final ArrayDeque<int[]> undo = new ArrayDeque<>();
    boolean choosing;    // package: the game test opens the item list
    private int lastX = -1, lastY = -1;
    private String message = "";

    TextureEditor(PlushkiScreen menu) {
        super(Component.literal("Редактор текстуры"));
        this.menu = menu;
    }

    private int cell() { return Math.max(1, Math.min((height - 24) / size, (width - 210) / size)); }
    private int left() { return (width - cell() * size - 190) / 2; }
    private int top() { return (height - cell() * size) / 2; }
    private int side() { return left() + cell() * size + 10; }

    private static List<ItemCatalog.Entry> targets() {
        return ItemCatalog.all().stream().filter(e -> e.choices().stream().anyMatch(c -> c.id().equals("custom"))).toList();
    }

    private void button(GuiGraphics g, String label, int x, int y, int w, boolean active) {
        g.fill(x, y, x + w, y + 18, active ? 0xFF7B4DFF : 0xFF2A2045);
        g.fill(x, y + 17, x + w, y + 18, 0xFF9F6BFF);
        g.drawString(font, font.plainSubstrByWidth(label, w - 6), x + 4, y + 5, 0xFFFFFFFF);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        g.fill(0, 0, width, height, 0xF0140F24);
        if (choosing) {
            g.drawString(font, "На какой предмет поставить?", 10, 8, 0xFFFFFFFF);
            List<ItemCatalog.Entry> list = targets();
            int columns = Math.max(1, (width - 20) / 126);
            for (int i = 0; i < list.size(); i++)
                button(g, list.get(i).title(), 10 + i % columns * 126, 24 + i / columns * 20, 122, false);
            button(g, "← К рисунку", width - 106, 4, 96, false);
            return;
        }
        int c = cell(), x0 = left(), y0 = top(), x = side();
        for (int y = 0; y < size; y++) for (int i = 0; i < size; i++) {
            int p = pixels[y * size + i];
            int back = ((i / 2 + y / 2) & 1) == 0 ? 0xFF3A3350 : 0xFF2E2842;    // shows what is transparent
            g.fill(x0 + i * c, y0 + y * c, x0 + (i + 1) * c, y0 + (y + 1) * c, p == 0 ? back : p);
        }
        for (int i = 0; i < TOOLS.length; i++) button(g, TOOLS[i], x + i % 2 * 92, 8 + i / 2 * 20, 88, tool == i);
        button(g, "Отменить", x, 48, 88, false);
        button(g, "Очистить", x + 92, 48, 88, false);
        button(g, "32×32", x, 68, 88, size == 32);
        button(g, "64×64", x + 92, 68, 88, size == 64);
        for (int i = 0; i < PALETTE.length; i++) {
            int px = x + i % 5 * 36, py = 92 + i / 5 * 20;
            if (PALETTE[i] == color) g.fill(px - 1, py - 1, px + 35, py + 19, 0xFFFFFFFF);
            g.fill(px, py, px + 34, py + 18, PALETTE[i]);
        }
        button(g, "Добавить", x, 176, 180, true);
        button(g, "Назад в меню", x, 196, 180, false);
        g.drawString(font, message, x, 220, 0xFFFFB0B0);
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        if (e.button() != 0) return false;
        double mx = e.x(), my = e.y();
        if (choosing) {
            if (in(mx, my, width - 106, 4, 96, 18)) choosing = false;
            List<ItemCatalog.Entry> list = targets();
            int columns = Math.max(1, (width - 20) / 126);
            for (int i = 0; i < list.size(); i++)
                if (in(mx, my, 10 + i % columns * 126, 24 + i / columns * 20, 122, 18)) { save(list.get(i)); break; }
            return true;
        }
        int x = side();
        for (int i = 0; i < TOOLS.length; i++) if (in(mx, my, x + i % 2 * 92, 8 + i / 2 * 20, 88, 18)) tool = i;
        if (in(mx, my, x, 48, 88, 18) && !undo.isEmpty()) { int[] old = undo.pop(); size = (int) Math.round(Math.sqrt(old.length)); pixels = old; }
        if (in(mx, my, x + 92, 48, 88, 18)) { remember(); pixels = new int[size * size]; }
        if (in(mx, my, x, 68, 88, 18)) resize(32);
        if (in(mx, my, x + 92, 68, 88, 18)) resize(64);
        for (int i = 0; i < PALETTE.length; i++)
            if (in(mx, my, x + i % 5 * 36, 92 + i / 5 * 20, 34, 18)) { color = PALETTE[i]; if (tool != 2) tool = 0; }
        if (in(mx, my, x, 176, 180, 18)) {
            boolean empty = true;
            for (int p : pixels) if (p != 0) { empty = false; break; }
            if (empty) message = "Сначала нарисуй что-нибудь"; else choosing = true;
        }
        if (in(mx, my, x, 196, 180, 18)) minecraft.setScreen(menu);
        int px = (int) Math.floor((mx - left()) / cell()), py = (int) Math.floor((my - top()) / cell());
        if (px >= 0 && py >= 0 && px < size && py < size) {
            message = "";
            if (tool == 3) { if (pixels[py * size + px] != 0) { color = pixels[py * size + px]; tool = 0; } }
            else {
                remember();
                if (tool == 2) fill(px, py, color);
                else { paint(px, py); lastX = px; lastY = py; }
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (choosing || lastX < 0) return true;
        int px = (int) Math.floor((e.x() - left()) / cell()), py = (int) Math.floor((e.y() - top()) / cell());
        int steps = Math.max(1, Math.max(Math.abs(px - lastX), Math.abs(py - lastY)));
        for (int i = 1; i <= steps; i++) {    // no gaps on a fast stroke
            int x = lastX + (px - lastX) * i / steps, y = lastY + (py - lastY) * i / steps;
            if (x >= 0 && y >= 0 && x < size && y < size) paint(x, y);
        }
        lastX = px;
        lastY = py;
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        lastX = -1;
        return true;
    }

    @Override
    public void onClose() {
        if (choosing) choosing = false; else minecraft.setScreen(menu);
    }

    void paint(int x, int y) { pixels[y * size + x] = tool == 1 ? 0 : color; }

    private void remember() {
        undo.push(pixels.clone());
        if (undo.size() > 40) undo.removeLast();
    }

    private void fill(int x, int y, int with) {
        int from = pixels[y * size + x];
        if (from == with) return;
        var todo = new ArrayDeque<Integer>();
        todo.push(y * size + x);
        while (!todo.isEmpty()) {
            int i = todo.pop();
            if (pixels[i] != from) continue;
            pixels[i] = with;
            if (i % size > 0) todo.push(i - 1);
            if (i % size < size - 1) todo.push(i + 1);
            if (i >= size) todo.push(i - size);
            if (i < size * (size - 1)) todo.push(i + size);
        }
    }

    private void resize(int to) {
        if (to == size) return;
        remember();
        int[] out = new int[to * to];
        for (int y = 0; y < to; y++) for (int x = 0; x < to; x++) out[y * to + x] = pixels[y * size / to * size + x * size / to];
        pixels = out;
        size = to;
    }

    /** 128×128 with hard pixel edges, so that the pack does not blur the drawing */
    void save(ItemCatalog.Entry entry) {
        var image = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 128; y++) for (int x = 0; x < 128; x++)
            image.setRGB(x, y, pixels[y * size / 128 * size + x * size / 128]);
        String name = "plushki_draw_" + System.currentTimeMillis() + ".png";
        try {
            ImageLibrary.ensure();
            ImageIO.write(image, "png", ImageLibrary.images().resolve(name).toFile());
        } catch (java.io.IOException ex) {
            System.err.println("[Plushki Visuals] drawing: " + ex);
            message = "Не получилось сохранить";
            choosing = false;
            return;
        }
        menu.useDrawing(entry, name);
        minecraft.setScreen(menu);
    }
}
