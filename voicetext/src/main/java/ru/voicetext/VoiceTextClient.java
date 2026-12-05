package ru.voicetext;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public final class VoiceTextClient implements ClientModInitializer {

    private static KeyMapping settingsKey, askKey;
    private static volatile boolean openSettings;

    @Override
    public void onInitializeClient() {
        Config.load();

        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("voicetext", "main"));
        settingsKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.voicetext.settings", InputConstants.Type.KEYSYM, InputConstants.KEY_RBRACKET, category));

        askKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.voicetext.ask", InputConstants.Type.KEYSYM, InputConstants.KEY_BACKSLASH, category));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (askKey.consumeClick()) AiAssistant.toggle();
            AiAssistant.tick();
            while (settingsKey.consumeClick()) openSettings = true;
            if (openSettings && mc.screen == null) {
                openSettings = false;
                mc.setScreen(new SettingsScreen());
            }
            if (mc.level == null) SubtitleManager.clear();
            else Recognition.tick();
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) ->
                dispatcher.register(ClientCommands.literal("voicetext")
                        .executes(ctx -> { openSettings = true; return 1; })
                        .then(ClientCommands.literal("ask")
                                .then(ClientCommands.argument("question", StringArgumentType.greedyString())
                                        .executes(ctx -> {
                                            AiAssistant.ask(StringArgumentType.getString(ctx, "question"));
                                            return 1;
                                        })))
                        .then(ClientCommands.literal("aikey")
                                .then(ClientCommands.argument("key", StringArgumentType.greedyString())
                                        .executes(ctx -> {
                                            Config.get().aiKey = StringArgumentType.getString(ctx, "key").trim();
                                            Config.save();
                                            var mc = Minecraft.getInstance();
                                            if (mc.player != null) mc.player.sendSystemMessage(
                                                    net.minecraft.network.chat.Component.literal("[Voice Text] Ключ ИИ сохранён."));
                                            return 1;
                                        })))
                        .then(ClientCommands.literal("status").executes(ctx -> {
                            var mc = Minecraft.getInstance();
                            if (mc.player != null) mc.player.sendSystemMessage(
                                    net.minecraft.network.chat.Component.literal("[Voice Text] " + Recognition.status()));
                            Recognition.ensureModel();
                            return 1;
                        }))
                        .then(ClientCommands.literal("test")
                                .then(ClientCommands.argument("text", StringArgumentType.greedyString())
                                        .executes(ctx -> {
                                            SubtitleManager.say(StringArgumentType.getString(ctx, "text"));
                                            return 1;
                                        })))));

        LevelRenderEvents.AFTER_TRANSLUCENT_FEATURES.register(context -> {
            var buffers = context.bufferSource();
            SubtitleManager.render(buffers);
            buffers.endBatch();
        });
    }
}
