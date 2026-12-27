package ru.itemlook;

import java.util.Arrays;
import net.minecraft.sounds.SoundSource;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

public class SmokeTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext ctx) {
        // the build machine draws without a video card: keep the world small so that it loads in time
        ctx.getInput().resizeWindow(640, 360);
        ctx.runOnClient(mc -> { mc.options.renderDistance().set(2); mc.options.simulationDistance().set(5); mc.options.guiScale().set(1); mc.resizeDisplay(); });
        // only the mod's (interface) sounds go into the recording
        ctx.runOnClient(mc -> {
            for (SoundSource s : SoundSource.values())
                mc.options.getSoundSourceOptionInstance(s).set(s == SoundSource.MASTER || s == SoundSource.UI ? 1.0 : 0.0);
        });
        ctx.waitTicks(100);
        try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender();
            var server = world.getServer();
            server.runCommand("gamemode survival @a");
            server.runCommand("difficulty normal");
            server.runCommand("tp @a 0 100 0 0 0");
            server.runCommand("fill -6 99 -6 6 99 16 minecraft:stone");
            server.runCommand("fill -6 100 -6 6 104 16 minecraft:air");
            server.runCommand("kill @e[type=!player]");
            server.runCommand("item replace entity @a weapon.mainhand with minecraft:bow");
            server.runCommand("give @a minecraft:arrow 32");
            server.runCommand("summon minecraft:iron_golem 0 100 7 {NoAI:1b}");
            ctx.waitTicks(60);
            shoot(ctx);
            check("shot and hit", ItemLook.PLAYED[ItemLook.SHOT] == 1 && ItemLook.PLAYED[ItemLook.HIT] == 1 && ItemLook.PLAYED[ItemLook.KILL] == 0);
            server.runCommand("data merge entity @e[type=minecraft:iron_golem,limit=1] {Health:1f}");
            ctx.waitTicks(30);
            shoot(ctx);
            check("kill instead of hit", ItemLook.PLAYED[ItemLook.KILL] == 1 && ItemLook.PLAYED[ItemLook.HIT] == 1);
            server.runCommand("kill @e[type=!player]");
            server.runCommand("item replace entity @a weapon.mainhand with minecraft:crossbow[minecraft:charged_projectiles=[{id:\"minecraft:arrow\",count:1}]]");
            ctx.waitTicks(30);
            ctx.getInput().holdMouse(1);
            ctx.waitTicks(3);
            ctx.getInput().releaseMouse(1);
            ctx.waitTicks(30);
            check("crossbow shot", ItemLook.PLAYED[ItemLook.SHOT] == 3);
            server.runCommand("item replace entity @a weapon.mainhand with minecraft:mace");
            server.runCommand("summon minecraft:iron_golem 0 100 2 {NoAI:1b}");
            server.runCommand("tp @a 0 100 0 0 0");
            ctx.waitTicks(40);
            ctx.getInput().holdMouse(0);
            ctx.waitTicks(2);
            ctx.getInput().releaseMouse(0);
            ctx.waitTicks(20);
            check("mace hit", ItemLook.PLAYED[ItemLook.MACE] == 1);

            // each sound alone, with silence around it, to compare the game's output with the files
            ctx.runOnClient(mc -> mc.getSoundManager().stop());
            pause(ctx, 2000);
            for (int cat : new int[]{ItemLook.MACE, 0, 2, ItemLook.HIT, ItemLook.SHOT}) {
                ctx.runOnClient(mc -> ItemLook.play(cat));
                pause(ctx, 3500);
            }

            ctx.getInput().resizeWindow(1600, 900);
            ctx.runOnClient(mc -> { mc.options.guiScale().set(3); mc.resizeDisplay(); });
            ctx.setScreen(Menu::new);
            ctx.waitTicks(40);
            ctx.takeScreenshot("menu_swords");
            int[][] pages = {{3, 0, 0}, {3, 3, 0}, {3, 3, 1}, {3, 3, 2}, {3, 4, 0}};
            String[] names = {"sound_sword", "bow_shot", "bow_hit", "bow_kill", "mace"};
            for (int i = 0; i < pages.length; i++) {
                int[] p = pages[i];
                ctx.runOnClient(mc -> ((Menu) mc.screen).show(p[0], p[1], p[2]));
                ctx.waitTicks(20);
                ctx.takeScreenshot(names[i]);
            }
        }
    }

    /** real time, not game ticks: the sound is recorded by the clock */
    private static void pause(ClientGameTestContext ctx, int millis) {
        for (int i = 0; i < millis / 100; i++) {
            try { Thread.sleep(100); } catch (InterruptedException e) { throw new RuntimeException(e); }
            ctx.waitTick();
        }
    }

    private static void shoot(ClientGameTestContext ctx) {
        ctx.getInput().holdMouse(1);
        ctx.waitTicks(30);
        ctx.getInput().releaseMouse(1);
        ctx.waitTicks(40);
    }

    private static void check(String what, boolean ok) {
        System.out.println("SMOKE " + what + " ok=" + ok + " played=" + Arrays.toString(ItemLook.PLAYED));
        if (!ok) throw new AssertionError(what + " " + Arrays.toString(ItemLook.PLAYED));
    }
}
