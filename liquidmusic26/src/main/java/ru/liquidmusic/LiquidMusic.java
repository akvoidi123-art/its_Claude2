package ru.liquidmusic;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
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
        menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.liquid_music.menu", InputConstants.UNKNOWN.getValue(), category));
        quickKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.liquid_music.quick", InputConstants.UNKNOWN.getValue(), category));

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
            if (Compat.screen(mc) == null) Compat.setScreen(mc, new PlayerScreen());
        }
        while (quickKey.consumeClick()) {
            if (Compat.screen(mc) == null) Compat.setScreen(mc, new QuickScreen());
        }
    }
}
