package ru.hugs;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public final class HugsClient implements ClientModInitializer {
    private static KeyMapping menuKey;
    private static volatile boolean openMenu;

    @Override
    public void onInitializeClient() {
        PayloadTypeRegistry.clientboundPlay().register(PlayPayload.TYPE, PlayPayload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(PlayPayload.TYPE, (payload, context) ->
                context.client().execute(() -> Anim.start(payload)));

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("hugs", "main"));
        menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.hugs.menu", InputConstants.Type.KEYSYM, InputConstants.KEY_G, category));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (menuKey.consumeClick()) openMenu = true;
            if (openMenu && mc.screen == null) {
                openMenu = false;
                if (mc.level != null) mc.setScreen(new ActionScreen());
            }
            if (mc.level == null) Anim.clear();
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) ->
                {
                    dispatcher.register(ClientCommands.literal("hugsmenu").executes(ctx -> { openMenu = true; return 1; }));
                    // test without a server plugin: plays the animation on you (and on the nearest player, if there is one)
                    var test = ClientCommands.literal("hugstest");
                    String[] names = {"pat", "hug", "highfive"};
                    for (int i = 0; i < names.length; i++) {
                        final int act = i;
                        test.then(ClientCommands.literal(names[i]).executes(ctx -> {
                            var mc = net.minecraft.client.Minecraft.getInstance();
                            if (mc.player == null || mc.level == null) return 0;
                            Anim.playSelf(act);
                            return 1;
                        }));
                    }
                    dispatcher.register(test);
                });
    }
}
