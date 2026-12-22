package ru.liquidmusic;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

public class SmokeTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext ctx) {
        try {
            Files.createDirectories(Library.dir());
            for (int i = 1; i <= 5; i++) {
                try (InputStream in = SmokeTest.class.getResourceAsStream("/test" + i + ".mp3")) {
                    Files.copy(in, Library.dir().resolve("Track number " + i + ".mp3"), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender();
            ctx.runOnClient(mc -> { Config.get().lang = "ru"; Library.refresh(); });
            ctx.waitTicks(40);
            ctx.runOnClient(mc -> AudioEngine.I.play(Library.tracks().get(1), Library.tracks()));
            ctx.setScreen(PlayerScreen::new);
            ctx.waitTicks(120);
            ctx.takeScreenshot("list");
            long pos = AudioEngine.I.positionMs();
            System.out.println("SMOKE tracks=" + Library.tracks().size() + " playing=" + AudioEngine.I.isPlaying() + " pos=" + pos);
            ctx.runOnClient(mc -> Config.get().grid = true);
            ctx.waitTicks(40);
            ctx.takeScreenshot("grid");
            ctx.runOnClient(mc -> ((PlayerScreen) mc.screen).goTo(PlayerScreen.Page.SETTINGS));
            ctx.waitTicks(150);
            ctx.takeScreenshot("settings");
            ctx.runOnClient(mc -> ((PlayerScreen) mc.screen).goTo(PlayerScreen.Page.PLAYLISTS));
            ctx.waitTicks(150);
            ctx.takeScreenshot("playlists");
            ctx.setScreen(QuickScreen::new);
            ctx.waitTicks(100);
            ctx.takeScreenshot("quick");
            ctx.setScreen(() -> null);
        }
    }
}
