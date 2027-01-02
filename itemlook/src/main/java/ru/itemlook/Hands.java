package ru.itemlook;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.item.ItemDisplayContext;

/** size and place of the held items; with chat open: double click, drag, wheel */
public final class Hands {
    private Hands() { }

    private static String picked;
    private static long lastClick;
    private static int lastSide = -1;
    private static double fromX, fromY;
    private static boolean dragging;

    public static void transform(ItemDisplayContext ctx, PoseStack pose) {
        String side = ctx == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND ? "right"
                : ctx == ItemDisplayContext.FIRST_PERSON_LEFT_HAND ? "left" : null;
        if (side == null) return;
        pose.translate(ItemLook.get("hand." + side + ".x", 0) / 100f, ItemLook.get("hand." + side + ".y", 0) / 100f, 0);
        float k = ItemLook.get("hand." + side + ".size", 100) / 100f;
        pose.scale(k, k, k);
    }

    private static void move(String key, int by, int min, int max) {
        ItemLook.set(key, Math.max(min, Math.min(max, ItemLook.get(key, key.endsWith("size") ? 100 : 0) + by)));
    }

    static void register() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof ChatScreen)) return;
            picked = null;
            dragging = false;
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> {
                // the lower part of the screen, above the input line: where the hands are
                if (click.button() != 0 || click.y() < s.height * .4 || click.y() > s.height - 16) return true;
                int side = click.x() > s.width / 2.0 ? 1 : 0;
                long now = System.currentTimeMillis();
                if (side == lastSide && now - lastClick < 400) {
                    String name = side == 1 ? "right" : "left";
                    picked = name.equals(picked) ? null : name;
                    lastClick = 0;
                } else { lastClick = now; lastSide = side; }
                if (picked != null) { dragging = true; fromX = click.x(); fromY = click.y(); }
                return true;
            });
            ScreenMouseEvents.allowMouseScroll(screen).register((s, x, y, dx, dy) -> {
                if (picked == null) return true;
                move("hand." + picked + ".size", (int) Math.signum(dy) * 5, 30, 200);
                ItemLook.save();
                return false;
            });
            ScreenEvents.afterRender(screen).register((s, g, mx, my, delta) -> {
                if (picked == null) return;
                if (dragging && mc.mouseHandler.isLeftPressed()) {
                    int px = (int) ((mx - fromX) * 200 / s.width), py = (int) ((fromY - my) * 120 / s.height);
                    if (px != 0) { move("hand." + picked + ".x", px, -100, 100); fromX = mx; }
                    if (py != 0) { move("hand." + picked + ".y", py, -100, 100); fromY = my; }
                } else if (dragging) { dragging = false; ItemLook.save(); }
                String text = (picked.equals("right") ? "Правая рука" : "Левая рука")
                        + ": тяни мышью, колёсико — размер, двойной клик — готово";
                g.drawString(mc.font, text, (s.width - mc.font.width(text)) / 2, 8, 0xFFFFFFFF);
            });
        });
    }
}
