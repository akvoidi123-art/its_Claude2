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
        int w = 220;
        int x = this.width / 2 - w / 2;
        int y = this.height / 2 - 100;
        int step = 24;

        addRenderableWidget(cycle(x, y, w, "Субтитры", c.enabled, new Boolean[]{true, false},
                v -> v ? "включены" : "выключены", v -> c.enabled = v)); y += step;
        addRenderableWidget(cycle(x, y, w, "Шрифт", c.font, Config.FontChoice.values(), v -> switch (v) {
            case NUNITO -> "Nunito (скруглённый)";
            case COMFORTAA -> "Comfortaa (круглый)";
            case MINECRAFT -> "Minecraft";
        }, v -> c.font = v)); y += step;
        addRenderableWidget(cycle(x, y, w, "Исчезновение", c.effect, Config.EffectChoice.values(), v -> switch (v) {
            case SCATTER -> "рассеивание";
            case FALL -> "падение букв";
            case FADE -> "затухание";
            case DISSOLVE -> "растворение";
            case RANDOM -> "случайное";
        }, v -> c.effect = v)); y += step;
        addRenderableWidget(cycle(x, y, w, "Цвет", c.color, Config.ColorChoice.values(), v -> switch (v) {
            case WHITE -> "белый";
            case YELLOW -> "жёлтый";
            case CYAN -> "голубой";
            case LIME -> "салатовый";
            case PINK -> "розовый";
        }, v -> c.color = v)); y += step;
        addRenderableWidget(new Slider(x, y, w, "Размер букв", "x", 0.5f, 2.5f, c.size, v -> c.size = v)); y += step;
        addRenderableWidget(new Slider(x, y, w, "Время на экране", " с", 1f, 12f, c.lifetime, v -> c.lifetime = v)); y += step;
        addRenderableWidget(new Slider(x, y, w, "Длительность эффекта", " с", 0.5f, 4f, c.fade, v -> c.fade = v)); y += step;
        addRenderableWidget(cycle(x, y, w, "Тень у букв", c.shadow, new Boolean[]{true, false},
                v -> v ? "да" : "нет", v -> c.shadow = v)); y += step;
        addRenderableWidget(cycle(x, y, w, "Видно сквозь стены", c.seeThrough, new Boolean[]{false, true},
                v -> v ? "да" : "нет", v -> c.seeThrough = v)); y += step;

        addRenderableWidget(Button.builder(Component.literal("Тест"), b -> SubtitleManager.say("Привет! Это тест субтитров"))
                .bounds(x, y + 4, w / 2 - 2, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Готово"), b -> onClose())
                .bounds(x + w / 2 + 2, y + 4, w / 2 - 2, 20).build());
    }

    @Override
    public void removed() { Config.save(); }

    @Override
    public boolean isPauseScreen() { return false; }
}
