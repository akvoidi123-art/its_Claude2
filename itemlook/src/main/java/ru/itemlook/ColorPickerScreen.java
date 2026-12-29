package ru.itemlook;

import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Per-item HSV color editor with precise RGB channel controls and HEX readout. */
public final class ColorPickerScreen extends Screen {
    private static final int W = 640, H = 420;
    private record Hit(int x, int y, int w, int h, Runnable action) { }
    private final ItemCatalog.Entry entry;
    private final Screen parent;
    private final List<Hit> hits = new ArrayList<>();
    private int rgb;
    private float hue, saturation, value;
    private float scale = 1f, ox, oy;
    private boolean draggingSV, draggingHue;
    private DynamicTexture gradientTexture;
    private DynamicTexture hueTexture;
    private static final Identifier GRADIENT_ID = Identifier.fromNamespaceAndPath("itemlook", "gen/color_picker_sv");
    private static final Identifier HUE_ID = Identifier.fromNamespaceAndPath("itemlook", "gen/color_picker_hue");
    private float gradientHue = -1f;

    public ColorPickerScreen(ItemCatalog.Entry entry, Screen parent) {
        super(Component.literal("Plushki Visuals — выбор цвета"));
        this.entry = entry;
        this.parent = parent;
        rgb = ItemLook.get(entry.colorKey(), 0xFFFFFF) & 0xFFFFFF;
        float[] hsv = rgbToHsv(rgb);
        hue = hsv[0]; saturation = hsv[1]; value = hsv[2];
    }

    private static float[] rgbToHsv(int color) {
        float r = ((color >> 16) & 255) / 255f, g = ((color >> 8) & 255) / 255f, b = (color & 255) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), delta = max - min;
        float h = 0;
        if (delta > 0) {
            if (max == r) h = ((g - b) / delta) % 6f;
            else if (max == g) h = (b - r) / delta + 2f;
            else h = (r - g) / delta + 4f;
            h /= 6f;
            if (h < 0) h += 1f;
        }
        return new float[]{h, max == 0 ? 0 : delta / max, max};
    }

    private static int hsvToRgb(float h, float s, float v) {
        float c = v * s, x = c * (1 - Math.abs((h * 6) % 2 - 1)), m = v - c;
        float r = 0, g = 0, b = 0;
        int sector = (int) (h * 6) % 6;
        switch (sector) {
            case 0 -> { r = c; g = x; }
            case 1 -> { r = x; g = c; }
            case 2 -> { g = c; b = x; }
            case 3 -> { g = x; b = c; }
            case 4 -> { r = x; b = c; }
            default -> { r = c; b = x; }
        }
        return (Math.round((r + m) * 255) << 16) | (Math.round((g + m) * 255) << 8) | Math.round((b + m) * 255);
    }

    private int color(int alpha, int value) { return (alpha << 24) | (value & 0xFFFFFF); }
    private void hit(int x, int y, int w, int h, Runnable action) { hits.add(new Hit(x, y, w, h, action)); }
    private static final int[] ACCENT_COLORS = {
            0xA85CFF, 0xFF4FCB, 0x477BFF, 0x22B8D6, 0x45C878, 0xFFB347, 0xF04D70
    };

    private void panel(GuiGraphics g, int x, int y, int w, int h, int fill) {
        int style = Math.max(0, Math.min(2, ItemLook.get("visuals.style", 2)));
        int accent = ACCENT_COLORS[Math.max(0, Math.min(ACCENT_COLORS.length - 1,
                ItemLook.get("visuals.color", 0)))];
        g.fill(x, y, x + w, y + h, fill);
        if (style == 0) {
            g.fill(x, y, x + w, y + 1, 0xBFFFFFFF);
            g.fill(x, y + h - 1, x + w, y + h, 0x70202030);
        } else if (style == 1) {
            // Glitch: retain the cyan RGB split while using the selected accent.
            g.fill(x, y, x + w / 3, y + 2, (0xF5 << 24) | accent);
            g.fill(x + w / 3, y, x + w, y + 2, 0xFF36E5FF);
            g.fill(x, y + h - 2, x + w, y + h - 1, (0xCC << 24) | accent);
            g.fill(x + 2, y + 2, x + 3, y + h - 2, 0xAA36E5FF);
            g.fill(x + w - 3, y + 2, x + w - 2, y + h - 2, (0xAA << 24) | accent);
            g.fill(x + 3, y + h - 2, x + w - 3, y + h - 1, (0xB0 << 24) | accent);
        } else {
            // Liquid Glass: translucent highlight, soft accent rim and lower reflection.
            g.fill(x, y, x + w, y + h, 0x18FFFFFF);
            g.fill(x + 1, y + 1, x + w - 1, y + 2, 0xBFFFFFFF);
            g.fill(x, y, x + w, y + 1, (0x88 << 24) | accent);
            g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x66FFFFFF);
            g.fill(x, y + h - 1, x + w, y + h, (0x66 << 24) | accent);
        }
    }
    private void centered(GuiGraphics g, String text, int cx, int cy, int tint) {
        g.drawString(font, text, cx - font.width(text) / 2, cy - font.lineHeight / 2, tint);
    }
    private void update() {
        rgb = hsvToRgb(hue, saturation, value);
    }

    /** Rebuild the SV texture only when hue changes, never once per rendered frame. */
    private void refreshGradient() {
        if (gradientTexture != null && Math.abs(gradientHue - hue) < 0.0001f) return;
        NativeImage pixels = new NativeImage(250, 180, false);
        for (int y = 0; y < 180; y++) for (int x = 0; x < 250; x++) {
            int c = hsvToRgb(hue, x / 249f, 1f - y / 179f);
            pixels.setPixel(x, y, 0xFF000000 | c);
        }
        if (gradientTexture == null) {
            gradientTexture = new DynamicTexture(() -> "Plushki color picker gradient", pixels);
            minecraft.getTextureManager().register(GRADIENT_ID, gradientTexture);
        } else {
            gradientTexture.setPixels(pixels);
            gradientTexture.upload();
        }
        gradientHue = hue;
    }

    /** Build the hue strip once; its pixels never change while this screen is open. */
    private void createHueTexture() {
        if (hueTexture != null) return;
        NativeImage pixels = new NativeImage(250, 14, false);
        for (int x = 0; x < 250; x++) {
            int rgb = hsvToRgb(x / 250f, 1f, 1f);
            for (int y = 0; y < 14; y++) pixels.setPixel(x, y, 0xFF000000 | rgb);
        }
        hueTexture = new DynamicTexture(() -> "Plushki color picker hue", pixels);
        minecraft.getTextureManager().register(HUE_ID, hueTexture);
    }

    @Override
    public void removed() {
        if (gradientTexture != null) {
            minecraft.getTextureManager().release(GRADIENT_ID);
            gradientTexture = null;
        }
        if (hueTexture != null) {
            minecraft.getTextureManager().release(HUE_ID);
            hueTexture = null;
        }
    }
    private void adjust(int channel, int amount) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        if (channel == 0) r = Math.max(0, Math.min(255, r + amount));
        if (channel == 1) g = Math.max(0, Math.min(255, g + amount));
        if (channel == 2) b = Math.max(0, Math.min(255, b + amount));
        rgb = (r << 16) | (g << 8) | b;
        float[] hsv = rgbToHsv(rgb);
        hue = hsv[0]; saturation = hsv[1]; value = hsv[2];
    }
    private void setSV(int x, int y) {
        saturation = Math.max(0, Math.min(1, (x - 42) / 250f));
        value = 1f - Math.max(0, Math.min(1, (y - 100) / 180f));
        update();
    }
    private void setHue(int x) {
        hue = Math.max(0, Math.min(1, (x - 42) / 250f));
        update();
    }
    private void saveAndClose() {
        ItemLook.setPersistentAndApply(entry.colorKey(), rgb);
        minecraft.setScreen(parent);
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
        ox = (width - W * scale) / 2f; oy = (height - H * scale) / 2f;
        g.fill(0, 0, width, height, 0xAA060411);
        g.pose().pushMatrix(); g.pose().translate(ox, oy); g.pose().scale(scale, scale);

        panel(g, 10, 10, 620, 400, 0xD9283046);
        centered(g, "ТОЧНАЯ НАСТРОЙКА ЦВЕТА", 320, 31, 0xFFFFFFFF);
        centered(g, entry.title(), 320, 53, 0xFFD8D5E8);

        // A single cached GPU texture replaces thousands of per-frame fill calls.
        refreshGradient();
        g.blit(RenderPipelines.GUI_TEXTURED, GRADIENT_ID, 42, 100, 0f, 0f, 250, 180, 250, 180);
        int cursorX = 42 + Math.round(saturation * 250);
        int cursorY = 100 + Math.round((1 - value) * 180);
        g.fill(cursorX - 3, cursorY - 1, cursorX + 4, cursorY + 2, 0xFFFFFFFF);
        g.fill(cursorX - 1, cursorY - 3, cursorX + 2, cursorY + 4, 0xFFFFFFFF);
        hit(42, 100, 250, 180, () -> { });

        centered(g, "Насыщенность / яркость", 167, 91, 0xFFD9D9E8);

        // Cached hue strip: one texture blit instead of 125 fill calls per frame.
        createHueTexture();
        g.blit(RenderPipelines.GUI_TEXTURED, HUE_ID, 42, 296, 0f, 0f, 250, 14, 250, 14);
        int hueX = 42 + Math.round(hue * 250);
        g.fill(hueX - 2, 293, hueX + 3, 313, 0xFFFFFFFF);
        centered(g, "Оттенок", 167, 286, 0xFFD9D9E8);
        hit(42, 293, 250, 20, () -> { });

        panel(g, 342, 100, 250, 86, 0xFF202638);
        g.fill(355, 113, 579, 173, color(255, rgb));
        centered(g, "Предпросмотр", 467, 198, 0xFFD9D9E8);
        String hex = String.format(java.util.Locale.ROOT, "#%06X", rgb);
        panel(g, 342, 220, 250, 36, 0xFF202638);
        centered(g, "HEX  " + hex, 467, 238, 0xFFFFFFFF);

        String[] channels = {"R", "G", "B"};
        int[] values = {(rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255};
        for (int i = 0; i < 3; i++) {
            int y = 273 + i * 36;
            centered(g, channels[i] + "  " + values[i], 389, y + 12, 0xFFFFFFFF);
            panel(g, 445, y, 42, 24, 0xFF30384D);
            centered(g, "−", 466, y + 12, 0xFFFFFFFF);
            final int channel = i;
            hit(445, y, 42, 24, () -> adjust(channel, -1));
            panel(g, 493, y, 42, 24, 0xFF30384D);
            centered(g, "+", 514, y + 12, 0xFFFFFFFF);
            hit(493, y, 42, 24, () -> adjust(channel, 1));
            panel(g, 541, y, 42, 24, 0xFF30384D);
            centered(g, "+10", 562, y + 12, 0xFFFFFFFF);
            hit(541, y, 42, 24, () -> adjust(channel, 10));
        }

        panel(g, 42, 348, 132, 30, 0xFF30384D);
        centered(g, "Сбросить", 108, 363, 0xFFFFFFFF);
        hit(42, 348, 132, 30, () -> {
            rgb = 0xFFFFFF; hue = 0; saturation = 0; value = 1;
        });
        panel(g, 190, 348, 132, 30, 0xFF30384D);
        centered(g, "Отмена", 256, 363, 0xFFFFFFFF);
        hit(190, 348, 132, 30, () -> minecraft.setScreen(parent));
        panel(g, 460, 348, 132, 30, 0xFF485B86);
        centered(g, "Применить", 526, 363, 0xFFFFFFFF);
        hit(460, 348, 132, 30, this::saveAndClose);
        g.pose().popMatrix();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);
        int x = (int) ((event.x() - ox) / scale), y = (int) ((event.y() - oy) / scale);
        if (x >= 42 && x <= 292 && y >= 100 && y <= 280) {
            draggingSV = true; setSV(x, y); return true;
        }
        if (x >= 42 && x <= 292 && y >= 293 && y <= 313) {
            draggingHue = true; setHue(x); return true;
        }
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (x >= h.x() && x < h.x() + h.w() && y >= h.y() && y < h.y() + h.h()) {
                h.action().run(); return true;
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double deltaX, double deltaY) {
        int x = (int) ((event.x() - ox) / scale), y = (int) ((event.y() - oy) / scale);
        if (draggingSV) { setSV(x, y); return true; }
        if (draggingHue) { setHue(x); return true; }
        return super.mouseDragged(event, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        draggingSV = false; draggingHue = false;
        return super.mouseReleased(event);
    }
}
