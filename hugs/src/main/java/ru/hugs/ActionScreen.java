package ru.hugs;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Menu: pick an action, then one of the players nearby. The server plugin does the rest through its commands. */
public final class ActionScreen extends Screen {
    private static final String[][] ACTIONS = {
            {"pat", "Погладить по голове"}, {"hug", "Обнять"}, {"highfive", "Дать пять"}};
    public ActionScreen() { super(Component.literal("Действия")); }

    @Override
    protected void init() {
        int w = 200, x = width / 2 - w / 2, y = Math.max(20, height / 2 - 70);
        addRenderableWidget(Button.builder(Component.literal("Выбери действие"), b -> { })
                .bounds(x, y, w, 20).build()).active = false;
        y += 28;
        for (int i = 0; i < ACTIONS.length; i++) {
            final int act = i;
            addRenderableWidget(Button.builder(Component.literal(ACTIONS[i][1]), b -> {
                var mc = Minecraft.getInstance();
                if (mc.player != null) Anim.playSelf(act);
                onClose();
            }).bounds(x, y, w, 22).build());
            y += 26;
        }
        addRenderableWidget(Button.builder(Component.literal("Закрыть"), b -> onClose()).bounds(x, y + 4, w, 20).build());
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
