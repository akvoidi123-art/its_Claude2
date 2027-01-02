package ru.itemlook;

import java.util.Arrays;
import net.minecraft.sounds.SoundSource;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

public class SmokeTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext ctx) {
        ctx.runOnClient(mc -> {
        try {
            var picture = new java.awt.image.BufferedImage(640, 360, java.awt.image.BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < 360; y++) for (int x = 0; x < 640; x++) picture.setRGB(x, y, (x * 255 / 640) << 16 | (y * 255 / 360) << 8 | 160);
            java.nio.file.Files.createDirectories(ImageLibrary.images());
            javax.imageio.ImageIO.write(picture, "png", ImageLibrary.images().resolve("menubg.png").toFile());
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        });
        ItemLook.CFG.setProperty("menu.image.main", "menubg.png");
        ctx.waitFor(mc -> mc.getOverlay() == null);
        ctx.waitTicks(60);
        ctx.takeScreenshot("menu_background");
        ItemLook.CFG.remove("menu.image.main");
        ctx.runOnClient(mc -> {
            try { java.nio.file.Files.delete(ImageLibrary.images().resolve("menubg.png")); }
            catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        });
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
            ctx.runOnClient(mc -> { var menu = (PlushkiScreen) mc.screen; menu.showTab(8); menu.worldPage = true; });
            ctx.waitTicks(15);
            ctx.takeScreenshot("effects_world");
            ctx.runOnClient(mc -> { var menu = (PlushkiScreen) mc.screen; menu.worldPage = false; menu.playersPage = true; });
            ctx.waitTicks(15);
            ctx.takeScreenshot("effects_players");
            ctx.runOnClient(mc -> { var menu = (PlushkiScreen) mc.screen; menu.playersPage = false; menu.hudPage = true; });
            ctx.waitTicks(15);
            ctx.takeScreenshot("effects_fight");
            ctx.runOnClient(mc -> {
                var menu = (PlushkiScreen) mc.screen;
                menu.hudPage = false;
                var editor = new TextureEditor(menu);
                mc.setScreen(editor);
                for (int p = 4; p < 28; p++) { editor.paint(p, 31 - p); editor.paint(p, 30 - p); }
            });
            ctx.waitTicks(10);
            ctx.takeScreenshot("editor_canvas");
            ctx.runOnClient(mc -> ((TextureEditor) mc.screen).choosing = true);
            ctx.waitTicks(10);
            ctx.takeScreenshot("editor_choose");
            ctx.runOnClient(mc -> ((TextureEditor) mc.screen).onClose());
            ctx.runOnClient(mc -> ((TextureEditor) mc.screen).onClose());
            ctx.waitTicks(5);
            ctx.runOnClient(mc -> ((PlushkiScreen) mc.screen).hudPage = false);
            ctx.runOnClient(mc -> ((PlushkiScreen) mc.screen).playersPage = false);
            ctx.runOnClient(mc -> { var menu = (PlushkiScreen) mc.screen; menu.worldPage = false; menu.showTab(9); menu.menuPage = true; });
            ctx.waitTicks(15);
            ctx.takeScreenshot("gui_menus");
            ctx.runOnClient(mc -> ((PlushkiScreen) mc.screen).menuPage = false);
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
        ctx.runOnClient(mc -> {
            System.out.println("SMOKE render distance " + mc.options.getEffectiveRenderDistance());
            mc.options.renderDistance().set(12);
        });
        ctx.waitTicks(100);
        ctx.takeScreenshot("world_plain_far");
        ItemLook.CFG.setProperty("world.sky", "1");
        ctx.waitTicks(40);
        ctx.takeScreenshot("world_sky");
        ItemLook.CFG.setProperty("world.weather", "4");
        ctx.waitTicks(60);
        ctx.takeScreenshot("world_snow");
        ItemLook.CFG.remove("world.sky");
        ItemLook.CFG.remove("world.weather");
        ItemLook.CFG.setProperty("world.time", "3");
        ctx.waitTicks(40);
        ctx.takeScreenshot("world_night");
        ItemLook.CFG.setProperty("world.brightness", "100");
        ctx.waitTicks(40);
        ctx.takeScreenshot("world_night_bright");
        ItemLook.CFG.remove("world.time");
        ItemLook.CFG.remove("world.brightness");
        ItemLook.CFG.setProperty("world.absurd", "1");
        ItemLook.CFG.setProperty("world.time", "3");
        ctx.waitTicks(40);
        ctx.takeScreenshot("world_night_absurd");
        ItemLook.CFG.remove("world.absurd");
        ItemLook.CFG.remove("world.time");
        Players.testTargets = true;
        ItemLook.CFG.setProperty("fx.shape", "2");
        ItemLook.CFG.setProperty("friend.list", "test");
        ItemLook.CFG.setProperty("friend.color", "5");
        ItemLook.CFG.setProperty("fx.color", "1");
        ctx.waitTicks(30);
        ctx.takeScreenshot("players_stars");
        ItemLook.CFG.setProperty("fx.shape", "1");
        ItemLook.CFG.setProperty("fx.color", "3");
        ItemLook.CFG.setProperty("world.time", "3");
        ctx.waitTicks(40);
        ctx.takeScreenshot("players_spheres_night");
        ItemLook.CFG.remove("world.time");
        ItemLook.CFG.setProperty("hat.on", "1");
        ItemLook.CFG.setProperty("hat.color", "6");
        ctx.runOnClient(mc -> {
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            Players.ring(mc.player.position());
        });
        ctx.waitTicks(4);
        ctx.takeScreenshot("players_hat_ring");
        ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
        ItemLook.CFG.setProperty("keys.on", "1");
        ItemLook.CFG.setProperty("armor.on", "1");
        server.runCommand("item replace entity @e[type=minecraft:iron_golem] armor.head with minecraft:diamond_helmet");
        server.runCommand("item replace entity @e[type=minecraft:iron_golem] weapon.mainhand with minecraft:netherite_sword");
        ctx.waitTicks(20);
        ctx.takeScreenshot("hud_keys_armor");
        server.runCommand("item replace entity @a hotbar.0 with minecraft:netherite_sword");
        ItemLook.CFG.setProperty("sword.tilt", "45");
        ItemLook.CFG.setProperty("sword.swing", "1");
        ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
        ctx.waitTicks(30);
        ctx.takeScreenshot("sword_held");
        ctx.runOnClient(mc -> mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND));
        ctx.waitTicks(2);
        ctx.takeScreenshot("sword_thrust");
        ItemLook.CFG.remove("sword.tilt");
        ItemLook.CFG.remove("sword.swing");
        ItemLook.CFG.remove("keys.on");
        ItemLook.CFG.remove("armor.on");
        Players.testTargets = false;
        for (String key : new String[]{"fx.shape", "friend.list", "friend.color", "fx.color", "hat.on", "hat.color"}) ItemLook.CFG.remove(key);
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
            ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
            server.runCommand("clear @a");
            server.runCommand("gamemode survival @a");
            ctx.waitTicks(20);
            server.runCommand("item replace entity @p hotbar.0 with minecraft:potion[minecraft:potion_contents={potion:\"minecraft:healing\"}]");
            ctx.waitTicks(3);
            pause(ctx, 500);
            ctx.takeScreenshot("syringe_draw");
            pause(ctx, 2000);
            ctx.takeScreenshot("syringe_ready");
            ctx.getInput().holdMouse(1);
            ctx.waitTicks(10);
            ctx.takeScreenshot("syringe_use1");
            ctx.waitTicks(10);
            ctx.takeScreenshot("syringe_use2");
            ctx.waitTicks(20);
            ctx.getInput().releaseMouse(1);
            ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
            server.runCommand("clear @a");
            server.runCommand("gamemode survival @a");
            server.runCommand("effect give @a minecraft:instant_health 1 5");
            ctx.waitTicks(20);
            server.runCommand("gamerule minecraft:natural_health_regeneration false");
            int[] hits = {12, 2, 2};
            for (int i = 0; i < 3; i++) {
                server.runCommand("damage @p " + hits[i] + " minecraft:out_of_world");
                pause(ctx, 1500);
                ctx.takeScreenshot("vstavai_hearts_" + (4 - i));
            }
            server.runCommand("kill @a");
            pause(ctx, 2600);
            ctx.takeScreenshot("vstavai_eye");
            pause(ctx, 900);
            ctx.takeScreenshot("vstavai_flash");
            pause(ctx, 1500);
            ctx.takeScreenshot("vstavai_after");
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
