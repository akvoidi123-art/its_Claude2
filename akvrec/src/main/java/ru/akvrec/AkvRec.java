package ru.akvrec;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AkvRec implements ClientModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("akvrec");
    private static final boolean[] held = new boolean[4];
    static volatile String toast = "";
    static volatile long toastUntil;

    static void toast(String s) { toast = s; toastUntil = System.currentTimeMillis() + 4000; }

    @Override
    public void onInitializeClient() {
        Config.load();
        ClientTickEvents.END_CLIENT_TICK.register(AkvRec::tick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("akvrec", "mini"), (g, delta) -> Ui.hud(g));
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> { Rec.stopAndWait(); Config.save(); });
    }

    private static void tick(Minecraft mc) {
        for (int i = 0; i < 4; i++) {
            boolean down = Config.keys[i] > 0 && InputConstants.isKeyDown(mc.getWindow(), Config.keys[i]);
            if (down && !held[i] && mc.screen == null) {
                if (i == 3) mc.setScreen(new MenuScreen()); else action(i);
            }
            held[i] = down;
        }
    }

    static void action(int i) {
        if (i == 0) {
            Config.mic = !Config.mic;
            Config.save();
            toast(Config.mic ? "Микрофон включён" : "Микрофон выключен");
        } else if (i == 1) Rec.screenshot();
        else if (i == 2) Rec.toggle();
    }
}
