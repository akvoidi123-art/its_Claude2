package ru.liquidmusic;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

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
        ctx.getInput().resizeWindow(1920, 1080);
        ctx.runOnClient(mc -> { mc.options.guiScale().set(3); mc.resizeGui(); });
        ctx.runOnClient(mc -> { Config.get().lang = "ru"; Config.get().guideSeen = true; Library.refresh(); });
        ctx.waitTicks(100);
        ctx.runOnClient(mc -> AudioEngine.I.play(Library.tracks().get(1), Library.tracks()));
        ctx.setScreen(PlayerScreen::new);
        ctx.waitTicks(150);
        ctx.takeScreenshot("list");
        System.out.println("SMOKE renderMs=" + PlayerScreen.averageRenderMs());
        // press the pause/play button the way the player does, twice, and watch the clock
        for (int round = 1; round <= 2; round++) {
            ctx.runOnClient(mc -> AudioEngine.I.toggle());
            ctx.waitTicks(60);
            ctx.runOnClient(mc -> AudioEngine.I.toggle());
            long pos0 = AudioEngine.I.positionMs(), t0 = System.nanoTime();
            String track0 = AudioEngine.I.current().id;
            ctx.waitTicks(100);
            System.out.println("SMOKE resume" + round + " musicMs=" + (AudioEngine.I.positionMs() - pos0)
                    + " realMs=" + (System.nanoTime() - t0) / 1_000_000 + " sameTrack=" + track0.equals(AudioEngine.I.current().id));
        }
        System.out.println("SMOKE tracks=" + Library.tracks().size() + " playing=" + AudioEngine.I.isPlaying()
                + " pos=" + AudioEngine.I.positionMs() + " speakerBuffers=" + AudioEngine.I.localBuffers() + " " + AudioEngine.I.diagnostics());
        ctx.runOnClient(mc -> AudioEngine.I.toggle());
        sleep(1500);
        ctx.runOnClient(mc -> AudioEngine.I.toggle());
        sleep(500);
        for (int round = 1; round <= 2; round++) {
            Track before = AudioEngine.I.current();
            long p0 = AudioEngine.I.positionMs(), t0 = System.nanoTime();
            int b0 = AudioEngine.I.localBuffers();
            sleep(4000);
            long played = AudioEngine.I.positionMs() - p0, real = (System.nanoTime() - t0) / 1_000_000;
            System.out.println("SMOKE after pause " + round + ": played=" + played + " real=" + real + " buffers=" + (AudioEngine.I.localBuffers() - b0));
            if (AudioEngine.I.current() != before || played < real * 0.8 || played > real * 1.2)
                throw new AssertionError("wrong speed after pause: " + played + " of " + real);
        }
        // the game restarts its sound system when the output device changes: the music has to survive that
        int rebuilds = AudioEngine.I.localRebuilds();
        ctx.runOnClient(mc -> mc.getSoundManager().reload());
        sleep(1500);
        int afterReload = AudioEngine.I.localBuffers();
        sleep(3000);
        int more = AudioEngine.I.localBuffers() - afterReload;
        System.out.println("SMOKE reload rebuilds=" + (AudioEngine.I.localRebuilds() - rebuilds) + " buffers=" + more);
        if (more < 100) throw new AssertionError("speakers stayed silent after a sound restart: " + more);
        ctx.runOnClient(mc -> Config.get().grid = true);
        ctx.waitTicks(60);
        ctx.takeScreenshot("grid");
        ctx.runOnClient(mc -> ((PlayerScreen) Compat.screen(mc)).goTo(PlayerScreen.Page.SETTINGS));
        ctx.waitTicks(200);
        ctx.takeScreenshot("settings");
        ctx.runOnClient(mc -> ((PlayerScreen) Compat.screen(mc)).goTo(PlayerScreen.Page.PLAYLISTS));
        ctx.waitTicks(200);
        ctx.takeScreenshot("playlists");
        // drag-free check of the lower part of the settings and of the track picker
        ctx.setScreen(PlayerScreen::new);
        ctx.waitTicks(60);
        ctx.runOnClient(mc -> ((PlayerScreen) Compat.screen(mc)).goTo(PlayerScreen.Page.SETTINGS));
        ctx.waitTicks(100);
        ctx.runOnClient(mc -> ((PlayerScreen) Compat.screen(mc)).testScroll(520));
        ctx.waitTicks(60);
        ctx.takeScreenshot("settings2");
        // Alt + 3 and quieter music while somebody talks
        ctx.runOnClient(mc -> {
            Config.get().hotkeys.put("3", Library.tracks().get(3).id);
            Config.get().hudCardSec = 3;
            Config.get().hudSquareSec = 6;
            Hotkeys.play(3);
        });
        sleep(400);
        if (AudioEngine.I.current() != Library.tracks().get(3)) throw new AssertionError("hotkey did not play");
        short[] voice = new short[960];
        for (int i = 0; i < voice.length; i++) voice[i] = (short) (i % 40 < 20 ? 6000 : -6000);
        AudioEngine.I.heard(voice);
        sleep(400);
        float ducked = AudioEngine.I.duckLevel();
        sleep(3000);
        System.out.println("SMOKE duck while talking=" + ducked + " after=" + AudioEngine.I.duckLevel());
        if (ducked > 0.5f || AudioEngine.I.duckLevel() < 0.8f) throw new AssertionError("ducking does not work");
        // the now-playing card, drawn over an empty screen
        ctx.runOnClient(mc -> AudioEngine.I.play(Library.tracks().get(4), Library.tracks()));
        ctx.runOnClient(mc -> { Config.get().hudCardSec = 10; Config.get().hudSquareSec = 30; });
        ctx.setScreen(HudScreen::new);
        ctx.waitTicks(5);
        float[] ages = {4f, 10.8f, 18f};
        String[] names = {"hud_card", "hud_morph", "hud_square"};
        for (int i = 0; i < 3; i++) {
            float age = ages[i];
            ctx.runOnClient(mc -> Hud.testAge(age));
            ctx.takeScreenshot(names[i]);
        }
        System.out.println("SMOKE perf textures=" + Draw.textureCount() + " renderMs=" + PlayerScreen.averageRenderMs());
        // themes, the first-run tour and dropped files
        ctx.setScreen(PlayerScreen::new);
        ctx.waitTicks(100);
        for (int i = 1; i < 4; i++) {
            int theme = i;
            ctx.runOnClient(mc -> { Config.get().theme = theme; Config.get().accent = Glass.ACCENTS[theme]; });
            ctx.waitTicks(10);
            ctx.takeScreenshot("theme" + i);
        }
        ctx.runOnClient(mc -> { Config.get().theme = 0; Config.get().accent = Glass.ACCENTS[0]; Config.get().grid = false; });
        for (int i : new int[]{0, 2, 4, 7}) {
            ctx.runOnClient(mc -> ((PlayerScreen) Compat.screen(mc)).startGuide(i));
            ctx.waitTicks(20);
            ctx.takeScreenshot("guide" + i);
        }
        ctx.setScreen(PlayerScreen::new);
        ctx.waitTicks(100);
        ctx.runOnClient(mc -> {
            try {
                java.nio.file.Path dir = Files.createTempDirectory("drop");
                java.nio.file.Path song = Files.copy(Library.dir().resolve("Track number 1.mp3"), dir.resolve("Dropped song.mp3"));
                java.awt.image.BufferedImage pic = new java.awt.image.BufferedImage(64, 64, java.awt.image.BufferedImage.TYPE_INT_RGB);
                for (int x = 0; x < 64; x++) for (int y = 0; y < 64; y++) pic.setRGB(x, y, x * 4 << 16 | y * 4);
                javax.imageio.ImageIO.write(pic, "jpg", dir.resolve("pic.jpg").toFile());
                PlayerScreen screen = (PlayerScreen) Compat.screen(mc);
                screen.dropAt(java.util.List.of(dir.resolve("pic.jpg")), 100, 75);     // onto the first row
                screen.dropAt(java.util.List.of(song), 200, 150);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        ctx.waitTicks(100);
        if (Library.byId("Dropped song.mp3") == null) throw new AssertionError("dropped song is not in the library");
        if (!Files.exists(Library.dir().resolve("covers").resolve("Track number 1.mp3.img"))) throw new AssertionError("dropped picture did not become a cover");
        System.out.println("SMOKE drop ok");
        ctx.takeScreenshot("dropped");
        ctx.setScreen(QuickScreen::new);
        ctx.waitTicks(150);
        ctx.takeScreenshot("quick");
        ctx.setScreen(() -> new net.minecraft.client.gui.screens.TitleScreen());
        ctx.waitTicks(20);
    }

    private static final class HudScreen extends net.minecraft.client.gui.screens.Screen {
        HudScreen() { super(net.minecraft.network.chat.Component.literal("hud")); }

        @Override
        public void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor g, int mx, int my, float pt) {
            Hud.draw(g);
        }
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { throw new AssertionError(e); }
    }
}
