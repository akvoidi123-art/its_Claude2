package ru.voicetext;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;
import java.util.function.Function;

/** Mod menu: font, effect, colour, size, time. Changes are saved when the menu is closed. */
public final class SettingsScreen extends Screen {

    public SettingsScreen() { super(Component.literal("Субтитры голосового чата")); }

    private static final class Slider extends AbstractSliderButton {
        private final String label, unit;
        private final float min, max;
        private final Consumer<Float> apply;

        Slider(int x, int y, int w, String label, String unit, float min, float max, float cur, Consumer<Float> apply) {
            super(x, y, w, 20, Component.empty(), (cur - min) / (max - min));
            this.label = label; this.unit = unit; this.min = min; this.max = max; this.apply = apply;
            updateMessage();
        }

        private float real() { return min + (float) value * (max - min); }

        @Override protected void updateMessage() {
            setMessage(Component.literal(label + ": " + String.format("%.1f", real()) + unit));
        }

        @Override protected void applyValue() { apply.accept(real()); }
    }

    private static <T> CycleButton<T> cycle(int x, int y, int w, String label, T cur, T[] values,
                                            Function<T, String> name, Consumer<T> set) {
        return CycleButton.<T>builder(v -> Component.literal(name.apply(v)), cur)
                .withValues(values)
                .create(x, y, w, 20, Component.literal(label), (b, v) -> set.accept(v));
    }

    @Override
    protected void init() {
        Config c = Config.get();
        int w = 150, gap = 6;
        int x1 = this.width / 2 - w - gap / 2;
        int x2 = this.width / 2 + gap / 2;
        int y = this.height / 2 - 92;
        int step = 24;
        int ya = y, yb = y;

        addRenderableWidget(cycle(x1, ya, w, "Субтитры", c.enabled, new Boolean[]{true, false},
                v -> v ? "вкл" : "выкл", v -> c.enabled = v)); ya += step;
        addRenderableWidget(cycle(x1, ya, w, "Шрифт", c.font, Config.FontChoice.values(), v -> switch (v) {
            case NUNITO -> "Nunito";
            case COMFORTAA -> "Comfortaa";
            case MINECRAFT -> "Minecraft";
        }, v -> c.font = v)); ya += step;
        addRenderableWidget(cycle(x1, ya, w, "Исчезновение", c.effect, Config.EffectChoice.values(), v -> switch (v) {
            case SCATTER -> "рассеивание";
            case FALL -> "падение";
            case FADE -> "затухание";
            case DISSOLVE -> "растворение";
            case RANDOM -> "случайно";
        }, v -> c.effect = v)); ya += step;
        addRenderableWidget(cycle(x1, ya, w, "Цвет", c.color, Config.ColorChoice.values(), v -> switch (v) {
            case WHITE -> "белый";
            case YELLOW -> "жёлтый";
            case CYAN -> "голубой";
            case LIME -> "салатовый";
            case PINK -> "розовый";
        }, v -> c.color = v)); ya += step;
        addRenderableWidget(new Slider(x1, ya, w, "Размер", "x", 0.5f, 2.5f, c.size, v -> c.size = v)); ya += step;
        addRenderableWidget(new Slider(x1, ya, w, "На экране", " с", 1f, 12f, c.lifetime, v -> c.lifetime = v)); ya += step;

        addRenderableWidget(cycle(x2, yb, w, "Распознавание", c.recognize, new Boolean[]{true, false},
                v -> v ? "вкл" : "выкл", v -> { c.recognize = v; if (v) Recognition.ensureModel(); })); yb += step;
        addRenderableWidget(cycle(x2, yb, w, "Ники", c.showNames, new Boolean[]{true, false},
                v -> v ? "показывать" : "нет", v -> c.showNames = v)); yb += step;
        addRenderableWidget(cycle(x2, yb, w, "Мои слова", c.showSelf, new Boolean[]{false, true},
                v -> v ? "показывать" : "нет", v -> c.showSelf = v)); yb += step;
        addRenderableWidget(new Slider(x2, yb, w, "Радиус", " бл", 5f, 100f, c.hearRadius, v -> c.hearRadius = v)); yb += step;
        addRenderableWidget(new Slider(x2, yb, w, "Усиление голоса", "x", 1f, 5f, c.voiceBoost, v -> c.voiceBoost = v)); yb += step;
        addRenderableWidget(new Slider(x2, yb, w, "Эффект", " с", 0.5f, 4f, c.fade, v -> c.fade = v)); yb += step;
        addRenderableWidget(cycle(x2, yb, w, "Тень", c.shadow, new Boolean[]{true, false},
                v -> v ? "да" : "нет", v -> c.shadow = v)); yb += step;

        int yy = Math.max(ya, yb) + 4;
        addRenderableWidget(cycle(x1, yy, w, "Сквозь стены", c.seeThrough, new Boolean[]{false, true},
                v -> v ? "да" : "нет", v -> c.seeThrough = v));
        addRenderableWidget(Button.builder(Component.literal("Тест"), b -> SubtitleManager.say("Привет! Это тест субтитров"))
                .bounds(x2, yy, w / 2 - 2, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Готово"), b -> onClose())
                .bounds(x2 + w / 2 + 2, yy, w / 2 - 2, 20).build());
    }

    @Override
    public void removed() { Config.save(); }

    @Override
    public boolean isPauseScreen() { return false; }
}
