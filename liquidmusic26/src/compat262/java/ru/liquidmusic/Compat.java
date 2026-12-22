package ru.liquidmusic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** The calls that differ between 26.x versions (opening screens). */
final class Compat {
    private Compat() { }

    static Screen screen(Minecraft mc) { return mc.gui.screen(); }

    static void setScreen(Minecraft mc, Screen s) { mc.gui.setScreen(s); }
}
