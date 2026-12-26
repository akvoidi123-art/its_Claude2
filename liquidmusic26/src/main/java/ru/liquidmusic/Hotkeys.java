package ru.liquidmusic;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** Alt + 0..9 starts the track assigned to that digit in the settings. */
final class Hotkeys {
    private Hotkeys() { }

    private static final int[] DIGITS = {
            InputConstants.KEY_0, InputConstants.KEY_1, InputConstants.KEY_2, InputConstants.KEY_3, InputConstants.KEY_4,
            InputConstants.KEY_5, InputConstants.KEY_6, InputConstants.KEY_7, InputConstants.KEY_8, InputConstants.KEY_9};
    private static final boolean[] held = new boolean[10];

    /** before the game handles its keys: with Alt held the hotbar must not switch */
    static void beforeTick(Minecraft mc) {
        if (!poll(mc)) return;
        for (KeyMapping slot : mc.options.keyHotbarSlots) {
            while (slot.consumeClick()) { /* swallow */ }
        }
    }

    /** starts tracks for freshly pressed digits; returns true while Alt is held in the game */
    static boolean poll(Minecraft mc) {
        boolean alt = Compat.screen(mc) == null && (down(mc, InputConstants.KEY_LALT) || down(mc, InputConstants.KEY_RALT));
        if (!alt) {
            java.util.Arrays.fill(held, false);
            return false;
        }
        for (int i = 0; i < 10; i++) {
            boolean d = down(mc, DIGITS[i]);
            if (d && !held[i]) play(i);
            held[i] = d;
        }
        return alt;
    }

    private static java.lang.reflect.Method isKeyDown;

    private static boolean down(Minecraft mc, int key) {
        try {
            if (isKeyDown == null) {
                for (java.lang.reflect.Method m : InputConstants.class.getMethods()) {
                    if (m.getName().equals("isKeyDown")) { isKeyDown = m; break; }
                }
            }
            // 26.1 and 26.2 ask for the window too, 26.3 only for the key
            return (boolean) (isKeyDown.getParameterCount() == 2
                    ? isKeyDown.invoke(null, mc.getWindow(), key)
                    : isKeyDown.invoke(null, key));
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    static void play(int digit) {
        String id = Config.get().hotkeys.get(String.valueOf(digit));
        Track t = id == null ? null : Library.byId(id);
        if (t != null) AudioEngine.I.play(t, Library.tracks());
    }
}
