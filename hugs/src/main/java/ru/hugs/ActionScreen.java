package ru.hugs;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Menu: pick an action, then one of the players nearby. The server plugin does the rest through its commands. */
public final class ActionScreen extends Screen {
    private static final String[][] ACTIONS = {
            {"pat", "Погладить по голове"}, {"hug", "Обнять"}, {"highfive", "Дать пять"}};
    private String chosen;

    public ActionScreen() { super(Component.literal("Действия")); }

    @Override
    protected void init() {
        int w = 200, x = width / 2 - w / 2, y = Math.max(20, height / 2 - 90);
        addRenderableWidget(Button.builder(Component.literal(chosen == null ? "Выбери действие" : "Выбери игрока"), b -> { })
                .bounds(x, y, w, 20).build()).active = false;
        y += 28;
        if (chosen == null) {
            for (String[] a : ACTIONS) {
                addRenderableWidget(Button.builder(Component.literal(a[1]), b -> { chosen = a[0]; rebuildWidgets(); })
                        .bounds(x, y, w, 22).build());
                y += 26;
            }
        } else {
            var mc = Minecraft.getInstance();
            List<AbstractClientPlayer> near = new ArrayList<>();
            if (mc.level != null && mc.player != null)
                for (var p : mc.level.players())
                    if (p != mc.player && p.distanceTo(mc.player) <= 8) near.add(p);
            near.sort(Comparator.comparingDouble(p -> p.distanceTo(mc.player)));
            if (near.isEmpty()) {
                addRenderableWidget(Button.builder(Component.literal("Рядом никого нет"), b -> { }).bounds(x, y, w, 22).build()).active = false;
                y += 26;
            }
            for (int i = 0; i < Math.min(near.size(), 6); i++) {
                String nick = near.get(i).getName().getString();
                addRenderableWidget(Button.builder(Component.literal(nick), b -> {
                    if (mc.player != null) mc.player.connection.sendCommand(chosen + " " + nick);
                    onClose();
                }).bounds(x, y, w, 22).build());
                y += 26;
            }
            addRenderableWidget(Button.builder(Component.literal("Назад"), b -> { chosen = null; rebuildWidgets(); })
                    .bounds(x, y, w, 20).build());
            y += 24;
        }
        addRenderableWidget(Button.builder(Component.literal("Закрыть"), b -> onClose()).bounds(x, y + 4, w, 20).build());
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
