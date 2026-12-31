package ru.itemlook;

import java.util.Arrays;
import net.minecraft.sounds.SoundSource;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

public class SmokeTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext ctx) {
        // temporary: print the real names of the game methods the next features hook into
        for (String name : new String[]{"net.minecraft.client.renderer.SkyRenderer", "net.minecraft.client.renderer.state.SkyRenderState",
                "net.minecraft.world.level.biome.Biome", "net.minecraft.client.gui.screens.Screen", "net.minecraft.client.gui.screens.TitleScreen"}) {
            try {
                Class<?> type = Class.forName(name, false, SmokeTest.class.getClassLoader());
                for (var m : type.getDeclaredMethods())
                    if (m.getName().matches("(?i).*(sky|precipitation|background|panorama|extractRenderState|^render$).*"))
                        System.out.println("SMOKE API " + type.getSimpleName() + "#" + m.getName() + java.util.Arrays.stream(m.getParameterTypes()).map(Class::getSimpleName).toList() + " -> " + m.getReturnType().getSimpleName());
                if (name.endsWith("State"))
                    for (var f : type.getDeclaredFields()) System.out.println("SMOKE API field " + f.getType().getSimpleName() + " " + f.getName());
            } catch (ClassNotFoundException e) { System.out.println("SMOKE API missing " + name); }
        }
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
            check("shot and hit", ItemLook.PLAYED[Sounds.SHOT] == 1 && ItemLook.PLAYED[Sounds.HIT] == 1 && ItemLook.PLAYED[Sounds.KILL] == 0);
            server.runCommand("data merge entity @e[type=minecraft:iron_golem,limit=1] {Health:1f}");
            ctx.waitTicks(30);
            shoot(ctx);
            check("kill instead of hit", ItemLook.PLAYED[Sounds.KILL] == 1 && ItemLook.PLAYED[Sounds.HIT] == 1);
            server.runCommand("kill @e[type=!player]");
            server.runCommand("item replace entity @a weapon.mainhand with minecraft:crossbow[minecraft:charged_projectiles=[{id:\"minecraft:arrow\",count:1}]]");
            ctx.waitTicks(30);
            ctx.getInput().holdMouse(1);
            ctx.waitTicks(3);
            ctx.getInput().releaseMouse(1);
            ctx.waitTicks(30);
            check("crossbow shot", ItemLook.PLAYED[Sounds.SHOT] == 3);
            server.runCommand("item replace entity @a weapon.mainhand with minecraft:mace");
            server.runCommand("summon minecraft:iron_golem 0 100 2 {NoAI:1b}");
            server.runCommand("tp @a 0 100 0 0 0");
            ctx.waitTicks(40);
            ctx.getInput().holdMouse(0);
            ctx.waitTicks(2);
            ctx.getInput().releaseMouse(0);
            ctx.waitTicks(20);
            check("mace hit", ItemLook.PLAYED[Sounds.MACE] == 1);

            // each sound alone, with silence around it, to compare the game's output with the files
            ctx.runOnClient(mc -> mc.getSoundManager().stop());
            pause(ctx, 2000);
            for (int cat : new int[]{Sounds.MACE, Sounds.SWORD, Sounds.APPLE, Sounds.HIT, Sounds.SHOT}) {
                ctx.runOnClient(mc -> ItemLook.play(cat));
                pause(ctx, 3500);
            }

            ctx.getInput().resizeWindow(1600, 900);
            ctx.runOnClient(mc -> { mc.options.guiScale().set(3); mc.resizeDisplay(); });
            ctx.setScreen(PlushkiScreen::new);
            ctx.waitTicks(30);
            ctx.takeScreenshot("home");
            ctx.runOnClient(mc -> ((PlushkiScreen) mc.screen).openEditor(0));
            String[] names = {"swords", "tools", "apples", "food", "totems", "potions", "armor", "sounds", "effects", "gui"};
            for (int i = 0; i < names.length; i++) {
                int tab = i;
                ctx.runOnClient(mc -> ((PlushkiScreen) mc.screen).showTab(tab));
                ctx.waitTicks(15);
                ctx.takeScreenshot(names[i]);
            }
            // every kind of item change must build a pack the game accepts
            ctx.runOnClient(mc -> {
                mc.setScreen(null);
                for (ItemCatalog.Entry e : ItemCatalog.all()) ItemLook.set(e.colorKey(), 0xD94DD9);
                ItemLook.applyNow = true;
            });
            ctx.waitTicks(200);
            server.runCommand("item replace entity @a hotbar.0 with minecraft:diamond_sword");
            server.runCommand("item replace entity @a hotbar.1 with minecraft:diamond_pickaxe");
            server.runCommand("item replace entity @a hotbar.2 with minecraft:golden_apple");
            server.runCommand("item replace entity @a hotbar.3 with minecraft:potion");
            server.runCommand("item replace entity @a hotbar.4 with minecraft:totem_of_undying");
            server.runCommand("item replace entity @a hotbar.5 with minecraft:bread");
            ctx.waitTicks(40);
            ctx.takeScreenshot("items_ingame");

            // own files from the two folders: sword, potion, totem, sound and inventory background
            ctx.runOnClient(mc -> {
                try {
                    ImageLibrary.ensure();
                    javax.imageio.ImageIO.write(Art.res("face.png"), "jpg".equals("png") ? "jpg" : "png",
                            ImageLibrary.images().resolve("test.png").toFile());
                    try (var in = ItemLook.res("kill.ogg")) {
                        java.nio.file.Files.copy(in, ImageLibrary.sounds().resolve("test.ogg"));
                    }
                } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
                ItemLook.CFG.clear();
                ItemLook.set("config.version", 2);
                for (ItemCatalog.Entry e : ItemCatalog.all()) {
                    String id = e.item();
                    if (id.equals("diamond_sword") || id.equals("potion") || id.equals("totem_of_undying") || id.equals("bread")) {
                        ItemLook.CFG.setProperty(e.lookKey(), "custom");
                        ItemLook.CFG.setProperty(e.textureKey(), "test.png");
                    }
                    if (id.equals("enchanted_golden_apple")) {
                        ItemLook.CFG.setProperty(e.lookKey(), "vanilla");
                        ItemLook.set(e.colorKey(), 0x45C878);
                    }
                }
                ItemLook.set("sound.sword.mode", Sounds.FILE);
                ItemLook.CFG.setProperty("sound.sword.file", "test.ogg");
                for (String id : GuiSkins.IDS) ItemLook.CFG.setProperty("gui.image." + id, "test.png");
                ItemLook.applyNow = true;
            });
            ctx.waitTicks(200);
            server.runCommand("item replace entity @a hotbar.6 with minecraft:enchanted_golden_apple");
            ctx.waitTicks(20);
            ctx.takeScreenshot("custom_hotbar");
            ctx.setScreen(() -> new net.minecraft.client.gui.screens.inventory.InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
            ctx.waitTicks(20);
            ctx.takeScreenshot("custom_inventory");
            ctx.setScreen(PlushkiScreen::new);
            ctx.runOnClient(mc -> ((PlushkiScreen) mc.screen).openEditor(0));
            ctx.waitTicks(10);
            ctx.takeScreenshot("swords_custom");
            ctx.runOnClient(mc -> ((PlushkiScreen) mc.screen).testPicker("image", "x"));
            ctx.waitTicks(10);
            ctx.takeScreenshot("gallery_media");
            ctx.runOnClient(mc -> ((PlushkiScreen) mc.screen).testPicker("sound", "x"));
            ctx.runOnClient(mc -> ((PlushkiScreen) mc.screen).testDome());
            ctx.waitTicks(15);
            ctx.takeScreenshot("gallery_sounds_dome");

            // a photo without an ending in a subfolder and one in a format that cannot be shown
            ctx.runOnClient(mc -> {
                try {
                    var sub = ImageLibrary.images().resolve("sub");
                    java.nio.file.Files.createDirectories(sub);
                    javax.imageio.ImageIO.write(Art.res("whip.png"), "png", sub.resolve("photo").toFile());
                    java.nio.file.Files.writeString(ImageLibrary.images().resolve("phone.heic"), "not a picture");
                } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
                ((PlushkiScreen) mc.screen).testPicker("image", "x");
                if (ImageLibrary.imageFiles().size() != 2) throw new AssertionError("gallery " + ImageLibrary.imageFiles());
            });
            ctx.waitTicks(15);
            ctx.takeScreenshot("gallery_refresh");

            // themes, toys, settings, coloured armour and potion outline
            ctx.runOnClient(mc -> {
                ItemLook.set("visuals.theme", 1);
                for (int i = 0; i < Theme.TOYS.length; i++) ItemLook.set("visuals.toy." + i, 1);
                mc.setScreen(new PlushkiScreen());
            });
            ctx.waitTicks(8);
            ctx.takeScreenshot("intro");
            ctx.waitTicks(40);
            ctx.runOnClient(mc -> ((PlushkiScreen) mc.screen).testSide("settings"));
            ctx.waitTicks(20);
            ctx.takeScreenshot("winter_settings");
            for (int theme : new int[]{2, 3, 4}) {
                ctx.runOnClient(mc -> ItemLook.set("visuals.theme", theme));
                ctx.waitTicks(20);
                ctx.takeScreenshot("theme_" + theme);
            }
            ctx.runOnClient(mc -> {
                mc.setScreen(null);
                for (ItemCatalog.Entry e : ItemCatalog.in(ItemCatalog.Category.ARMOR))
                    ItemLook.set(e.colorKey(), e.item().endsWith("chestplate") ? 0xF23A3A : e.item().endsWith("helmet") ? 0x45C878 : 0x438BFF);
                for (ItemCatalog.Entry e : ItemCatalog.in(ItemCatalog.Category.POTIONS)) {
                    ItemLook.CFG.remove(e.lookKey());
                    ItemLook.set(e.colorKey(), 0xFFE04A);
                }
                ItemLook.applyNow = true;
            });
            ctx.waitTicks(200);
            server.runCommand("kill @e[type=!player]");
            server.runCommand("clear @a");
            server.runCommand("item replace entity @a armor.head with minecraft:diamond_helmet");
            server.runCommand("item replace entity @a armor.chest with minecraft:diamond_chestplate");
            server.runCommand("item replace entity @a armor.legs with minecraft:leather_leggings");
            server.runCommand("item replace entity @a armor.feet with minecraft:diamond_boots");
            server.runCommand("item replace entity @a hotbar.0 with minecraft:potion[minecraft:potion_contents={potion:\"minecraft:healing\"}]");
            server.runCommand("item replace entity @a hotbar.1 with minecraft:diamond_chestplate");
            ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT));
            ctx.waitTicks(40);
            ctx.takeScreenshot("armor_worn");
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
