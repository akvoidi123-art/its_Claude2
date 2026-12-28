package ru.akvrec;

import java.nio.file.*;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

public class SmokeTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext ctx) {
        ctx.getInput().resizeWindow(854, 480);
        ctx.runOnClient(mc -> { mc.options.renderDistance().set(2); mc.options.guiScale().set(1); mc.resizeDisplay(); });
        ctx.waitTicks(100);
        try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender();
            ctx.getInput().pressKey(72);
            ctx.waitTicks(10);
            System.out.println("CHECK menu by key: " + ctx.computeOnClient(mc -> mc.screen instanceof MenuScreen));
            ctx.runOnClient(mc -> mc.setScreen(new MenuScreen()));
            pause(ctx, 2000);
            ctx.takeScreenshot("menu");
            ctx.runOnClient(mc -> mc.setScreen(null));
            ctx.runOnClient(mc -> AkvRec.action(1));
            pause(ctx, 2000);
            ctx.runOnClient(mc -> AkvRec.action(2));          // prepares ffmpeg
            pause(ctx, 8000);
            ctx.runOnClient(mc -> AkvRec.action(2));          // starts
            pause(ctx, 5000);
            ctx.takeScreenshot("recording");
            ctx.runOnClient(mc -> mc.setScreen(new MenuScreen()));
            pause(ctx, 2000);
            ctx.takeScreenshot("recording_menu");
            ctx.runOnClient(mc -> mc.setScreen(null));
            ctx.runOnClient(mc -> AkvRec.action(2));          // stops
            pause(ctx, 15000);
            ctx.runOnClient(mc -> {
                try (var s = Files.list(Config.videos())) {
                    s.forEach(p -> System.out.println("CHECK file " + p.getFileName() + " " + p.toFile().length()));
                } catch (Exception e) { throw new RuntimeException(e); }
            });
            ctx.runOnClient(mc -> mc.setScreen(new MenuScreen()));
            pause(ctx, 2000);
            ctx.takeScreenshot("list");
        }
    }

    /** real time and game ticks together */
    private static void pause(ClientGameTestContext ctx, long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) ctx.waitTick();
    }
}
