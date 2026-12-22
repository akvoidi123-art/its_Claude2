package ru.liquidmusic;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LiquidMusic implements ClientModInitializer {
    public static final String ID = "liquid_music";
    public static final Logger LOG = LoggerFactory.getLogger("Liquid_music");

    public static KeyMapping menuKey, quickKey;

    @Override
    public void onInitializeClient() {
        Config.load();
        Library.refresh();
        AudioEngine.I.start();

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ID, "main"));
        menuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.liquid_music.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
        quickKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.liquid_music.quick", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));

        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientTickEvents.START_CLIENT_TICK.register(Hotkeys::beforeTick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(ID, "now_playing"), (g, delta) -> Hud.draw(g));
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            Config.save();
            AudioEngine.I.stop();
        });
    }

    private void tick(Minecraft mc) {
        while (menuKey.consumeClick()) {
            if (mc.screen == null) mc.setScreen(new PlayerScreen());
        }
        while (quickKey.consumeClick()) {
            if (mc.screen == null) mc.setScreen(new QuickScreen());
        }
    }
}
