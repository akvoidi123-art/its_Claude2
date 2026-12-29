package ru.itemlook;

import com.mojang.blaze3d.platform.NativeImage;
import java.awt.EventQueue;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.JFileChooser;
import javax.swing.filechooser.FileNameExtensionFilter;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** In-menu gallery for choosing a unique image for one catalog item. */
public final class GalleryScreen extends Screen {
    private static final int W = 640, H = 420, PAGE_SIZE = 6;
    private static final int[] ACCENT_COLORS = {
            0xA85CFF, 0xFF4FCB, 0x477BFF, 0x22B8D6, 0x45C878, 0xFFB347, 0xF04D70
    };
    private record Hit(int x, int y, int w, int h, Runnable action) { }
    private record Thumb(Identifier id, int width, int height) { }

    private final ItemCatalog.Entry entry;
    private final Screen parent;
    private final List<Hit> hits = new ArrayList<>();
    private final Map<String, Thumb> thumbnails = new HashMap<>();
    private List<Path> images = List.of();
    private int page;
    private float scale = 1f, ox, oy;
    private String message = "";

    public GalleryScreen(ItemCatalog.Entry entry, Screen parent) {
        super(Component.literal("Plushki Visuals — библиотека изображений"));
        this.entry = entry;
        this.parent = parent;
        refresh();
    }

    private void releaseThumbnails() {
        for (Thumb thumb : thumbnails.values()) {
            try { minecraft.getTextureManager().release(thumb.id()); }
            catch (RuntimeException ignored) { }
        }
        thumbnails.clear();
    }

    private void refresh() {
        releaseThumbnails();
        ImageLibrary.ensure();
        images = ImageLibrary.images();
        int maxPage = Math.max(0, (images.size() - 1) / PAGE_SIZE);
        page = Math.max(0, Math.min(page, maxPage));
    }

    private void hit(int x, int y, int w, int h, Runnable action) { hits.add(new Hit(x, y, w, h, action)); }
    private void panel(GuiGraphics g, int x, int y, int w, int h, boolean active) {
        int style = Math.max(0, Math.min(2, ItemLook.get("visuals.style", 2)));
        int accent = ACCENT_COLORS[Math.max(0, Math.min(6, ItemLook.get("visuals.color", 0)))];
        if (style == 0) {
            g.fill(x, y, x + w, y + h, 0xE02B2B34);
            g.fill(x, y, x + w, y + 2, 0xFFB7B7C2);
            g.fill(x, y + h - 2, x + w, y + h, 0xFF17171D);
        } else if (style == 1) {
            g.fill(x, y, x + w, y + h, 0xE5101424);
            g.fill(x, y, x + w, y + 1, (0xF5 << 24) | accent);
            g.fill(x + w - 1, y, x + w, y + h, 0xFF42E9FF);
            g.fill(x + 3, y + h - 2, x + w - 3, y + h - 1, (0xB0 << 24) | accent);
        } else {
            g.fill(x, y, x + w, y + h, 0xB52B3550);
            g.fill(x, y, x + w, y + 1, 0xCCFFFFFF);
            g.fill(x, y + h - 1, x + w, y + h, (180 << 24) | accent);
            g.fill(x + 3, y + 3, x + w - 3, y + 5, 0x22FFFFFF);
            g.fill(x + 3, y + 5, x + w - 3, y + Math.min(h - 3, 9), 0x0FFFFFFF);
            g.fill(x + 1, y + 2, x + 2, y + h - 2, 0x44FFFFFF);
        }
        if (active) {
            int marker = style == 0 ? 0xFFFFFFFF : accent;
            g.fill(x, y + h - 3, x + w, y + h, marker);
            if (style == 1) g.fill(x, y + h - 5, x + Math.min(w, 22), y + h - 3, 0xFF42E9FF);
        }
    }

    private void centered(GuiGraphics g, String value, int x, int y, int color) {
        g.drawString(font, value, x - font.width(value) / 2, y - font.lineHeight / 2, color);
    }

    private Thumb thumbnail(Path path) {
        String key = path.getFileName().toString();
        Thumb cached = thumbnails.get(key);
        if (cached != null) return cached;
        try {
            BufferedImage image = ImageIO.read(path.toFile());
            if (image == null) return null;
            int max = 88;
            double factor = Math.min(1.0, Math.min(max / (double) image.getWidth(), max / (double) image.getHeight()));
            int w = Math.max(1, (int) Math.round(image.getWidth() * factor));
            int h = Math.max(1, (int) Math.round(image.getHeight() * factor));
            BufferedImage scaled = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            var graphics = scaled.createGraphics();
            graphics.drawImage(image, 0, 0, w, h, null);
            graphics.dispose();
            NativeImage nativeImage = new NativeImage(w, h, false);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
                nativeImage.setPixel(x, y, scaled.getRGB(x, y));
            Identifier id = Identifier.fromNamespaceAndPath("itemlook", "gallery/" + Integer.toHexString(key.hashCode()));
            minecraft.getTextureManager().register(id, new DynamicTexture(() -> "Plushki gallery " + key, nativeImage));
            Thumb result = new Thumb(id, w, h);
            thumbnails.put(key, result);
            return result;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private void addFile() {
        EventQueue.invokeLater(() -> {
            JFileChooser chooser = new JFileChooser(ImageLibrary.root().toFile());
            chooser.setDialogTitle("Добавить изображение в библиотеку Plushki");
            chooser.setFileFilter(new FileNameExtensionFilter("PNG, JPG и GIF", "png", "jpg", "jpeg", "gif"));
            chooser.setAcceptAllFileFilterUsed(false);
            if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return;
            Path selected = chooser.getSelectedFile().toPath();
            minecraft.execute(() -> {
                try {
                    Path imported = ImageLibrary.importImage(selected);
                    refresh();
                    page = Math.max(0, images.indexOf(imported) / PAGE_SIZE);
                    message = "Добавлено: " + imported.getFileName();
                } catch (IOException e) {
                    message = "Не удалось добавить изображение";
                }
            });
        });
    }

    @Override
    public void removed() {
        releaseThumbnails();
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
        g.fill(0, 0, width, height, 0xAA060411);
        g.pose().pushMatrix();
        g.pose().translate(ox, oy);
        g.pose().scale(scale, scale);

        panel(g, 10, 10, 620, 400, false);
        centered(g, "БИБЛИОТЕКА ИЗОБРАЖЕНИЙ", 320, 29, 0xFFFFFFFF);
        centered(g, entry.title(), 320, 49, 0xFFD8D5E8);

        int start = page * PAGE_SIZE;
        for (int slot = 0; slot < PAGE_SIZE; slot++) {
            int index = start + slot;
            int col = slot % 3, row = slot / 3;
            int x = 24 + col * 198, y = 70 + row * 145;
            boolean selected = index < images.size()
                    && images.get(index).getFileName().toString().equals(ItemLook.getString(entry.textureKey(), ""));
            panel(g, x, y, 184, 132, selected);
            if (index < images.size()) {
                Path file = images.get(index);
                Thumb thumb = thumbnail(file);
                if (thumb != null) {
                    int tx = x + (184 - thumb.width()) / 2;
                    int ty = y + 7 + (88 - thumb.height()) / 2;
                    g.blit(RenderPipelines.GUI_TEXTURED, thumb.id(), tx, ty, 0f, 0f,
                            thumb.width(), thumb.height(), thumb.width(), thumb.height());
                } else {
                    centered(g, "Не удалось открыть", x + 92, y + 47, 0xFFFF9AA8);
                }
                String name = file.getFileName().toString();
                if (font.width(name) > 168) name = font.plainSubstrByWidth(name, 164) + "…";
                centered(g, name, x + 92, y + 105, 0xFFEDEAF7);
                panel(g, x + 38, y + 112, 108, 16, selected);
                centered(g, selected ? "Выбрано" : "Использовать", x + 92, y + 120, 0xFFFFFFFF);
                hit(x, y, 184, 132, () -> {
                    try {
                        String previous = ItemLook.getString(entry.textureKey(), "");
                        ImageLibrary.assign(entry, file);
                        if (!file.getFileName().toString().equals(previous)) ItemLook.applyNow = true;
                        minecraft.setScreen(parent);
                    } catch (IOException e) {
                        message = "Не удалось назначить изображение";
                    }
                });
            } else {
                centered(g, "Пусто", x + 92, y + 62, 0xFF77778A);
            }
        }

        int pages = Math.max(1, (images.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        centered(g, (images.isEmpty() ? "Пока нет изображений" : "Страница " + (page + 1) + " / " + pages),
                320, 365, 0xFFD0CDDF);
        if (!message.isBlank()) centered(g, message, 320, 349, 0xFFFFD18B);

        panel(g, 18, 378, 128, 24, false);
        centered(g, "＋ Добавить файл", 82, 390, 0xFFFFFFFF);
        hit(18, 378, 128, 24, this::addFile);
        panel(g, 154, 378, 92, 24, false);
        centered(g, "Обновить", 200, 390, 0xFFFFFFFF);
        hit(154, 378, 92, 24, () -> { refresh(); message = "Библиотека обновлена"; });
        panel(g, 270, 378, 54, 24, false);
        centered(g, "←", 297, 390, 0xFFFFFFFF);
        hit(270, 378, 54, 24, () -> page = Math.max(0, page - 1));
        panel(g, 330, 378, 54, 24, false);
        centered(g, "→", 357, 390, 0xFFFFFFFF);
        hit(330, 378, 54, 24, () -> page = Math.min(pages - 1, page + 1));
        panel(g, 494, 378, 128, 24, false);
        centered(g, "Назад", 558, 390, 0xFFFFFFFF);
        hit(494, 378, 128, 24, () -> minecraft.setScreen(parent));
        g.pose().popMatrix();
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        int added = 0;
        for (Path file : files) {
            try {
                ImageLibrary.importImage(file);
                added++;
            } catch (IOException ignored) { }
        }
        refresh();
        message = added == 0 ? "Не найдено подходящих изображений" : "Добавлено файлов: " + added;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);
        int x = (int) ((event.x() - ox) / scale), y = (int) ((event.y() - oy) / scale);
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (x >= h.x() && x < h.x() + h.w() && y >= h.y() && y < h.y() + h.h()) {
                h.action().run();
                return true;
            }
        }
        return true;
    }
}
