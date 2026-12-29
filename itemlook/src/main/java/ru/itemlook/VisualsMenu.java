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
 * Plushki Visuals launcher. All pages use a fixed logical canvas which is fitted
 * to the current window. This keeps drawing and hit-testing in the same coordinate
 * space and prevents controls from falling outside short or narrow windows.
 */
public final class VisualsMenu extends Screen {
    private static final int CANVAS_W = 560;
    private static final int CANVAS_H = 440;
    private static final int[] COLORS = {0xA85CFF, 0xFF4FCB, 0x477BFF, 0x22B8D6, 0x45C878, 0xFFB347, 0xF04D70};
    private static final String[] STYLES = {"Версия 1.5.0", "Glitch", "Liquid Glass"};
    private static final String[] HOME_BUTTONS = {"Открыть меню", "Настройки", "О моде", "Закрыть"};
    private static final String[] SPEEDS = {"Медленно", "Обычно", "Быстро"};
    private static final String[] INTENSITIES = {"Слабая", "Обычная", "Насыщенная"};
    private static final String[] HISTORY = {
        "1.3.0 — добавлены стили оформления GUI",
        "1.3.1 — исправления интерфейса и поведения",
        "1.3.2 — добавлен выбор изображений GUI",
        "1.4.0 — создана библиотека пользовательских изображений",
        "1.5.0 — расширены настройки предметов, звуков и эффектов",
        "1.6.0 — начат переход к Plushki Visuals"
    };
    private record Hit(int x, int y, int w, int h, Runnable action) { }

    private final List<Hit> hits = new ArrayList<>();
    private String page = "home";
    private long opened = System.nanoTime();
    private long transition = opened;
    private long selfDestructAt;
    private long destructOpenedAt;
    private boolean animations = true;
    private int style, color, speed = 1, intensity = 1;
    private float uiScale = 1f, offsetX, offsetY;

    public VisualsMenu() {
        super(Component.literal("Plushki Visuals"));
        style = 2; // Dedicated Liquid Glass test branch.
        color = clamp(ItemLook.get("visuals.color", 0), 0, COLORS.length - 1);
        speed = clamp(ItemLook.get("visuals.speed", 1), 0, 2);
        intensity = clamp(ItemLook.get("visuals.intensity", 1), 0, 2);
        animations = ItemLook.get("visuals.animations", 1) != 0;
    }

    private static int clamp(int n, int min, int max) { return Math.max(min, Math.min(max, n)); }
    private float elapsed(long from) { return (System.nanoTime() - from) / 1_000_000_000f; }
    private float speedFactor() { return speed == 0 ? .65f : speed == 2 ? 1.5f : 1f; }
    private int accent() { return COLORS[color]; }
    private int alpha(int rgb, float a) { return (clamp(Math.round(a * 255), 0, 255) << 24) | (rgb & 0xFFFFFF); }
    private void hit(int x, int y, int w, int h, Runnable action) { hits.add(new Hit(x, y, w, h, action)); }
    private void changePage(String next) { page = next; transition = System.nanoTime(); }
    private void save(String key, int value) { ItemLook.setPersistent("visuals." + key, value); }

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("itemlook", "textures/gui/liquid_glass/" + name + ".png");
    }

    private void drawTexture(GuiGraphics g, String name, int x, int y, int w, int h) {
        g.blit(RenderPipelines.GUI_TEXTURED, texture(name), x, y, 0, 0, w, h, w, h);
    }

    private void panel(GuiGraphics g, int x, int y, int w, int h, int fill, int edge) {
        if (style == 0) {
            g.fill(x, y, x + w, y + h, 0xD02D2D35);
            g.fill(x, y, x + w, y + 2, 0xFFB7B7C2);
            g.fill(x, y + h - 2, x + w, y + h, 0xFF17171D);
            g.fill(x, y, x + 2, y + h, 0xFFB7B7C2);
            g.fill(x + w - 2, y, x + w, y + h, 0xFF17171D);
        } else if (style == 1) {
            g.fill(x, y, x + w, y + h, alpha(0x100C20, .92f));
            g.fill(x, y, x + w, y + 1, alpha(edge, .95f));
            g.fill(x, y + h - 1, x + w, y + h, alpha(edge, .75f));
            g.fill(x, y, x + 1, y + h, alpha(accent(), .75f));
            g.fill(x + w - 1, y, x + w, y + h, alpha(0x42E9FF, .75f));
            if (((x + y) / 7) % 2 == 0) g.fill(x + 5, y + 2, x + Math.min(w - 5, w / 3), y + 3, alpha(accent(), .8f));
            g.fill(x + 4, y + h - 4, x + Math.min(w - 4, 18), y + h - 3, alpha(0x42E9FF, .9f));
        } else {
            g.fill(x, y, x + w, y + h, alpha(fill, .58f));
            g.fill(x, y, x + w, y + 1, alpha(0xFFFFFF, .7f));
            g.fill(x, y + h - 1, x + w, y + h, alpha(edge, .8f));
            g.fill(x, y, x + 1, y + h, alpha(0xFFFFFF, .42f));
            g.fill(x + w - 1, y, x + w, y + h, alpha(edge, .7f));
            g.fill(x + 3, y + 3, x + w - 3, y + 4, alpha(0xFFFFFF, .13f));
            g.fill(x + 4, y + 5, x + w - 4, y + Math.min(h - 4, 8), alpha(0xFFFFFF, .055f));
            g.fill(x + 2, y + h / 2, x + 3, y + h - 3, alpha(0xFFFFFF, .12f));
        }
    }

    private void label(GuiGraphics g, String value, int cx, int cy, int color, float a) {
        int x = cx - font.width(value) / 2;
        int y = cy - font.lineHeight / 2;
        if (style == 1) {
            g.drawString(font, value, x - 1, y, alpha(accent(), a * .55f));
            g.drawString(font, value, x + 1, y, alpha(0x42E9FF, a * .55f));
        }
        g.drawString(font, value, x, y, alpha(color, a));
    }

    private void button(GuiGraphics g, String value, int x, int y, int w, int h, int tint, boolean danger, Runnable action) {
        int base = danger ? 0x741A28 : 0x17142B;
        panel(g, x, y, w, h, base, danger ? 0xFFFF526D : tint);
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, alpha(danger ? 0x5D1726 : tint, .10f));
        label(g, value, x + w / 2, y + h / 2, 0xFFFFFF, 1);
        hit(x, y, w, h, action);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        hits.clear();

        // Fit the complete logical layout to the live window dimensions.
        // Recomputed every frame so resizing never requires reopening the screen.
        uiScale = Math.min(width / (float) CANVAS_W, height / (float) CANVAS_H);
        uiScale = Math.max(.01f, uiScale);
        offsetX = (width - CANVAS_W * uiScale) * .5f;
        offsetY = (height - CANVAS_H * uiScale) * .5f;

        g.fill(0, 0, width, height, 0x99060413);
        g.pose().pushMatrix();
        g.pose().translate(offsetX, offsetY);
        g.pose().scale(uiScale, uiScale);

        float t = elapsed(opened) * speedFactor();
        float bob = animations ? (float) Math.sin(t * 1.25f) * 2.2f : 0;
        int a = accent();
        g.fill(0, 0, CANVAS_W, CANVAS_H, 0x18060413);

        // A fixed, small particle budget avoids allocations and resolution-dependent load.
        if (animations) {
            int count = intensity == 0 ? 4 : intensity == 1 ? 8 : 13;
            for (int i = 0; i < count; i++) {
                float phase = t * .35f + i * 2.399f;
                int x = (int) (CANVAS_W * (.12f + .76f * ((i * 37 % 97) / 97f)) + Math.sin(phase + i) * 9);
                int y = (int) (CANVAS_H * (.18f + .68f * ((i * 53 % 89) / 89f)) + Math.cos(phase * .8f + i) * 7);
                g.fill(x, y, x + 2, y + 2, alpha(a, .28f));
            }
        }

        if (selfDestructAt != 0) {
            float burst = elapsed(selfDestructAt);
            for (int i = 0; i < 28; i++) {
                double angle = i * 2.399;
                float distance = burst * (55 + (i % 5) * 13);
                int x = (int) (CANVAS_W / 2.0 + Math.cos(angle) * distance);
                int y = (int) (CANVAS_H / 2.0 + Math.sin(angle) * distance);
                int size = Math.max(1, 4 - (int) (burst * 4));
                g.fill(x, y, x + size, y + size, alpha(i % 3 == 0 ? 0xFF475B : a, Math.max(0, 1 - burst)));
            }
            g.fill(0, 0, CANVAS_W, CANVAS_H, alpha(0xFF182A, Math.min(.5f, burst * .55f)));
            if (burst > 1.05f) minecraft.setScreen(null);
            g.pose().popMatrix();
            return;
        }

        float intro = animations ? Math.min(1, elapsed(opened) * speedFactor() / 1.15f) : 1;
        float eased = intro * intro * (3 - 2 * intro);
        int center = CANVAS_W / 2;

        if (page.equals("home")) {
            int titleY = (int) (76 - eased * 28 + bob * .45f);
            g.pose().pushMatrix();
            g.pose().translate(center, titleY);
            g.pose().scale(1.55f, 1.55f);
            label(g, "Plushki", 0, 0, a, 1);
            g.pose().popMatrix();
            label(g, "VISUALS", center, titleY + 25, 0xFFFFFF, 1);
            label(g, "v1.6.0", center, titleY + 45, 0xD9C6FF, .9f);
            int y0 = 126;
            for (int i = 0; i < HOME_BUTTONS.length; i++) {
                final int n = i;
                float appear = animations ? Math.max(0, Math.min(1, (elapsed(opened) * speedFactor() - 1.05f - i * .16f) / .42f)) : 1;
                if (appear <= 0) continue;
                float settle = appear * appear * (3f - 2f * appear);
                float drift = animations ? (float) Math.sin(t * 1.05f + i * .8f) * .55f : 0f;
                int y = y0 + i * 69 + (int) ((1f - settle) * 9f + drift);
                int w = 286, h = 52, x = center - w / 2;
                boolean danger = i == 3;
                panel(g, x, y, w, h, danger ? 0xFF351522 : 0xFF14243B,
                        danger ? 0xFFFF526D : 0xFF69CFFF);
                g.fill(x + 3, y + 3, x + w - 3, y + 4, alpha(0xFFFFFF, .22f));
                if (danger) g.fill(x + 2, y + 2, x + w - 2, y + h - 2, alpha(0xFF2638, .10f));
                label(g, HOME_BUTTONS[i], center, y + h / 2, 0xFFFFFF, 1.05f);
                hit(x, y, w, h, () -> {
                    if (n == 0) minecraft.setScreen(new ItemEditorScreen());
                    else if (n == 1) changePage("settings");
                    else if (n == 2) changePage("about");
                    else minecraft.setScreen(null);
                });
            }
        } else {
            label(g, page.equals("settings") ? "Настройки" : "Развитие Plushki", center, (int) (66 + bob), a, 1);
            if (page.equals("settings")) {
                int left = center - 174;
                label(g, "Стиль интерфейса", center, 103, 0xFFFFFF, 1);
                drawTexture(g, "panel_main", center - 174, 88, 348, 58);
                label(g, "Liquid Glass", center, 117, 0xFFFFFF, 1);
                label(g, "Цвет меню", center, 169, 0xFFFFFF, 1);
                for (int i = 0; i < COLORS.length; i++) {
                    int x = center - (COLORS.length * 30) / 2 + i * 30;
                    g.fill(x, 186, x + 20, 206, alpha(COLORS[i], 1));
                    if (i == color) {
                        g.fill(x - 3, 183, x + 23, 186, 0xFFFFFFFF);
                        g.fill(x - 3, 206, x + 23, 209, 0xFFFFFFFF);
                    }
                    final int n = i;
                    hit(x - 4, 180, 28, 32, () -> { color = n; save("color", n); });
                }
                label(g, "Скорость анимаций", center, 235, 0xFFFFFF, 1);
                for (int i = 0; i < 3; i++) {
                    final int n = i;
                    button(g, SPEEDS[i], left + i * 116, 251, 108, 32, i == speed ? a : 0x77718A, false, () -> { speed = n; save("speed", n); });
                }
                label(g, "Интенсивность эффектов", center, 305, 0xFFFFFF, 1);
                for (int i = 0; i < 3; i++) {
                    final int n = i;
                    button(g, INTENSITIES[i], left + i * 116, 321, 108, 32, i == intensity ? a : 0x77718A, false, () -> { intensity = n; save("intensity", n); });
                }
                button(g, animations ? "Анимации: включены" : "Анимации: выключены", center - 125, 365, 250, 28, a, false, () -> { animations = !animations; save("animations", animations ? 1 : 0); });
            } else {
                for (int i = 0; i < HISTORY.length; i++) label(g, HISTORY[i], center, 145 + i * 31, 0xFFFFFF, .95f);
            }
            button(g, "← Назад", center - 90, 405, 180, 30, a, false, () -> changePage("home"));
        }

        // Two-stage emergency control. It performs a harmless visual shutdown only.
        int dcx = CANVAS_W - 25, dcy = 22;
        panel(g, dcx - 16, dcy - 10, 32, 22, 0xFF5A101C, 0xFFFF465B);
        g.fill(dcx - 10, dcy - 5, dcx + 10, dcy + 8, 0xFFFF263F);
        g.fill(dcx - 7, dcy - 3, dcx + 7, dcy + 5, 0xFFB80F2C);
        float lid = destructOpenedAt == 0 ? 0 : Math.min(1, elapsed(destructOpenedAt) / .42f);
        g.pose().pushMatrix();
        g.pose().translate(dcx + 13, dcy - 5);
        g.pose().rotate(-lid * 1.35f);
        g.fill(-24, -5, 0, 1, 0xCCF5FAFF);
        g.fill(-24, -8, -21, 4, 0xFFFFFFFF);
        g.pose().popMatrix();
        label(g, "!", dcx, dcy + 1, 0xFFFFFFFF, 1);
        hit(dcx - 19, dcy - 15, 38, 34, () -> {
            if (destructOpenedAt == 0 || elapsed(destructOpenedAt) > 4f) destructOpenedAt = System.nanoTime();
            else if (elapsed(destructOpenedAt) >= .35f) selfDestructAt = System.nanoTime();
        });

        if (animations && intensity == 2 && page.equals("home")) label(g, "Новый стиль. Те же Plushki", center, 424, a, .72f);

        // A short fade veil makes page changes feel deliberate without delaying input.
        float transitionProgress = elapsed(transition);
        if (animations && transitionProgress < .24f) {
            float veil = (1f - transitionProgress / .24f) * .22f;
            g.fill(0, 0, CANVAS_W, CANVAS_H, alpha(0x080713, veil));
        }
        g.pose().popMatrix();
    }

    @Override
    public void onClose() {
        if (!page.equals("home")) changePage("home");
        else super.onClose();
    }

    @Override
    public void removed() {
        // Persist visual preferences when the menu closes, including via Escape.
        ItemLook.save();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        if (e.button() != 0) return super.mouseClicked(e, doubleClick);
        int x = (int) ((e.x() - offsetX) / uiScale);
        int y = (int) ((e.y() - offsetY) / uiScale);
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (x >= h.x && x < h.x + h.w && y >= h.y && y < h.y + h.h) {
                h.action.run();
                return true;
            }
        }
        return true;
    }
}
