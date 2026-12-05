package ru.voicetext;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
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

    private static int page = 0;

    /** a labelled text field; returns the next free y */
    private int field(int x, int y, int fullWidth, String label, String value, int maxLen, Consumer<String> set) {
        int lw = 52;
        Button lab = Button.builder(Component.literal(label), b -> { }).bounds(x, y, lw, 20).build();
        lab.active = false;
        addRenderableWidget(lab);
        EditBox box = new EditBox(Minecraft.getInstance().font, x + lw + 2, y, fullWidth - lw - 2, 20, Component.literal(label));
        box.setMaxLength(maxLen);
        box.setValue(value == null ? "" : value);
        box.setResponder(set);
        addRenderableWidget(box);
        return y + 24;
    }

    @Override
    protected void init() {
        Config c = Config.get();
        int w = 150, gap = 6;
        int x1 = this.width / 2 - w - gap / 2;
        int x2 = this.width / 2 + gap / 2;
        int step = 24;
        int y0 = Math.max(8, this.height / 2 - 78);

        int tw = (2 * w + gap - 8) / 3;
        String[] tabs = {"Вид", "Речь", "ИИ"};
        for (int i = 0; i < 3; i++) {
            final int pi = i;
            addRenderableWidget(Button.builder(Component.literal(page == i ? "[ " + tabs[i] + " ]" : tabs[i]),
                    b -> { page = pi; rebuildWidgets(); }).bounds(x1 + i * (tw + 4), y0 - 28, tw, 20).build());
        }

        int ya = y0, yb = y0;
        if (page == 0) {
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

            addRenderableWidget(new Slider(x2, yb, w, "Размер", "x", 0.5f, 2.5f, c.size, v -> c.size = v)); yb += step;
            addRenderableWidget(new Slider(x2, yb, w, "На экране", " с", 1f, 12f, c.lifetime, v -> c.lifetime = v)); yb += step;
            addRenderableWidget(new Slider(x2, yb, w, "Эффект", " с", 0.5f, 4f, c.fade, v -> c.fade = v)); yb += step;
            addRenderableWidget(cycle(x2, yb, w, "Тень", c.shadow, new Boolean[]{true, false},
                    v -> v ? "да" : "нет", v -> c.shadow = v)); yb += step;
            addRenderableWidget(cycle(x1, ya, w, "Сквозь стены", c.seeThrough, new Boolean[]{false, true},
                    v -> v ? "да" : "нет", v -> c.seeThrough = v)); ya += step;
        } else if (page == 2) {
            int full = 2 * w + gap;
            addRenderableWidget(cycle(x1, ya, w, "ИИ-режим", c.aiEnabled, new Boolean[]{true, false},
                    v -> v ? "вкл" : "выкл", v -> c.aiEnabled = v));
            addRenderableWidget(cycle(x2, ya, w, "Цвет ответа", c.aiColor, Config.ColorChoice.values(), v -> switch (v) {
                case WHITE -> "белый";
                case YELLOW -> "жёлтый";
                case CYAN -> "голубой";
                case LIME -> "салатовый";
                case PINK -> "розовый";
            }, v -> c.aiColor = v)); ya += step;
            ya = field(x1, ya, full, "Ключ*", c.aiKey, 300, v -> c.aiKey = v.trim());
            ya = field(x1, ya, full, "Модель", c.aiModel, 120, v -> c.aiModel = v.trim());
            ya = field(x1, ya, full, "Адрес", c.aiEndpoint, 300, v -> c.aiEndpoint = v.trim());
            yb = ya;
            addRenderableWidget(Button.builder(Component.literal("Спросить ИИ голосом"), b -> { Config.save(); onClose(); AiAssistant.begin(); })
                    .bounds(x1, ya + 2, full, 20).build());
            ya += step + 2; yb = ya;
        } else {
            addRenderableWidget(cycle(x1, ya, w, "Распознавание", c.recognize, new Boolean[]{true, false},
                    v -> v ? "вкл" : "выкл", v -> { c.recognize = v; if (v) Recognition.ensureModel(); })); ya += step;
            addRenderableWidget(cycle(x1, ya, w, "Движок", c.engine, Config.EngineChoice.values(), v -> switch (v) {
                case WHISPER -> "Whisper (ИИ)";
                case VOSK -> "Vosk (быстрый)";
            }, v -> { c.engine = v; if (c.recognize) Recognition.ensureModel(); })); ya += step;
            addRenderableWidget(cycle(x1, ya, w, "Модель Whisper", c.whisperModel, Config.WhisperModelChoice.values(), v -> switch (v) {
                case BASE -> "base (быстрая)";
                case SMALL -> "small (точная)";
            }, v -> { c.whisperModel = v; if (c.recognize) Recognition.ensureModel(); })); ya += step;
            addRenderableWidget(cycle(x1, ya, w, "Ники", c.showNames, new Boolean[]{true, false},
                    v -> v ? "показывать" : "нет", v -> c.showNames = v)); ya += step;

            addRenderableWidget(cycle(x2, yb, w, "Мои слова", c.showSelf, new Boolean[]{false, true},
                    v -> v ? "показывать" : "нет", v -> c.showSelf = v)); yb += step;
            addRenderableWidget(new Slider(x2, yb, w, "Радиус", " бл", 5f, 100f, c.hearRadius, v -> c.hearRadius = v)); yb += step;
            addRenderableWidget(new Slider(x2, yb, w, "Усиление голоса", "x", 1f, 5f, c.voiceBoost, v -> c.voiceBoost = v)); yb += step;
        }

        int yy = Math.max(ya, yb) + 6;
        addRenderableWidget(Button.builder(Component.literal("Тест"), b -> SubtitleManager.say("Привет! Это тест субтитров"))
                .bounds(x1, yy, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Готово"), b -> onClose())
                .bounds(x2, yy, w, 20).build());
    }

    @Override
    public void removed() { Config.save(); }

    @Override
    public boolean isPauseScreen() { return false; }
}
