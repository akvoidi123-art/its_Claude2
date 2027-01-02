package ru.itemlook;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

public class ItemLook implements ClientModInitializer {
    /** how often each sound was asked for, used by the game test */
    static final int[] PLAYED = new int[Sounds.IDS.length];
    private static SimpleSoundInstance killSound;
    static final Properties CFG = new Properties();
    static boolean applyNow;
    private int eating = -1;

    static Path dir() { return Minecraft.getInstance().gameDirectory.toPath().resolve("config/itemlook"); }
    public static int get(String k, int def) { return get(CFG, k, def); }
    static int get(Properties p, String k, int def) {
        try { return Integer.parseInt(p.getProperty(k, "" + def)); } catch (NumberFormatException e) { return def; }
    }
    static String getString(String k, String def) { return CFG.getProperty(k, def); }
    static void set(String k, int v) { CFG.setProperty(k, "" + v); }
    static void save() {
        try {
            Files.createDirectories(dir());
            try (var out = Files.newOutputStream(dir().resolve("config.properties"))) { CFG.store(out, null); }
        } catch (IOException e) { e.printStackTrace(); }
    }

    /** the chosen appearance of an item; what the menu shows is exactly what the pack gets */
    static String look(ItemCatalog.Entry e) { return look(CFG, e); }
    static String look(Properties p, ItemCatalog.Entry e) {
        String def = e.choices().get(0).id();
        String v = p.getProperty(e.lookKey(), def);
        return e.choices().stream().anyMatch(c -> c.id().equals(v)) ? v : def;
    }

    /** Settings of versions up to 1.6.0 are carried over once. */
    static void migrate() {
        if (get("config.version", 0) >= 2) return;
        for (ItemCatalog.Entry e : ItemCatalog.all()) {
            int cat = switch (e.category()) { case SWORDS -> 0; case TOTEMS -> 1; case APPLES -> 2; default -> -1; };
            String look = null;
            if (CFG.containsKey(e.base())) {
                int old = get(e.base(), 0);
                if (cat == 0) look = new String[]{"art", "whip", "vanilla", "custom"}[Math.floorMod(old, 4)];
                else if (cat == 1) look = new String[]{"round", "shape", "vanilla", "custom"}[Math.floorMod(old, 4)];
                else if (old == 1) look = "custom";
                else if (cat == 2) look = "vanilla";
            } else if (cat >= 0 && CFG.containsKey("look." + cat)) {
                int old = Math.floorMod(get("look." + cat, 0), 4);
                look = (cat == 0 ? new String[]{"art", "whip", "vanilla", "custom"}
                        : cat == 1 ? new String[]{"round", "shape", "vanilla", "custom"}
                        : new String[]{"candy", "cutout", "vanilla", "custom"})[old];
                Path legacy = dir().resolve("custom_" + Sounds.IDS[cat]);
                if (old == 3) copyLegacy(legacy, ImageLibrary.images().resolve("legacy_" + Sounds.IDS[cat] + ".png"), e.textureKey());
            }
            if (look != null) CFG.setProperty(e.lookKey(), look);
            if (cat >= 0) for (String k : new String[]{"size", "x", "y", "z"})
                if (CFG.containsKey(k + "." + cat)) CFG.setProperty(e.key(k), CFG.getProperty(k + "." + cat));
        }
        for (int i = 0; i <= Sounds.POTION; i++) {
            String id = Sounds.IDS[i];
            int old = get("snd." + i, 0);
            if (old == 1) set("sound." + id + ".mode", Sounds.OFF);
            if (old == 2) copyLegacy(dir().resolve("sound_" + id + ".ogg"),
                    ImageLibrary.sounds().resolve("legacy_" + id + ".ogg"), "sound." + id + ".file");
            if (old == 2 && CFG.containsKey("sound." + id + ".file")) set("sound." + id + ".mode", Sounds.FILE);
        }
        String[][] editor = {{"weapon", "sword"}, {"food", "apple"}, {"potion", "potion"}};
        for (String[] pair : editor) {
            String file = getString("sound.editor." + pair[0], "");
            if (!file.isBlank()) {
                CFG.setProperty("sound." + pair[1] + ".file", file);
                set("sound." + pair[1] + ".mode", Sounds.FILE);
            }
        }
        for (String id : GuiSkins.IDS)
            copyLegacy(dir().resolve("gui_" + id + ".png"), ImageLibrary.images().resolve("legacy_gui_" + id + ".png"), "gui.image." + id);
        set("config.version", 2);
        save();
    }

    private static void copyLegacy(Path from, Path to, String key) {
        try {
            if (!Files.isRegularFile(from)) return;
            Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
            CFG.setProperty(key, to.getFileName().toString());
        } catch (IOException e) { e.printStackTrace(); }
    }

    @Override
    public void onInitializeClient() {
        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("itemlook", "main"));
        KeyMapping key = KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.itemlook.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, category));
        // under the hotbar and the hearts, so they stay readable
        Hands.register();
        HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath("itemlook", "vstavai"), (g, delta) -> Vstavai.renderHearts(g));
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("itemlook", "effects"), Effects::renderHud);
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
            try (var in = Files.newInputStream(dir().resolve("config.properties"))) { CFG.load(in); } catch (IOException ignored) { }
            ImageLibrary.ensure();
            migrate();
            // the pack keeps copies of the sounds, so it must be rebuilt after the mod is updated
            String version = FabricLoader.getInstance().getModContainer("itemlook").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("");
            if (!Files.exists(PackBuilder.root().resolve("pack.mcmeta")) || !version.equals(CFG.getProperty("version"))) {
                CFG.setProperty("version", version);
                applyNow = true;
                save();
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (key.consumeClick()) mc.setScreen(new PlushkiScreen());
            if (applyNow && mc.getOverlay() == null) { applyNow = false; PackBuilder.apply(); }
            var p = mc.player;
            Vstavai.tick(mc);
            Effects.tick(mc);
            World.tick(mc);
            Players.tick(mc);
            if (p == null) return;
            // one sound when something has been eaten or drunk to the end
            ItemStack use = p.getUseItem();
            int sound = -1;
            if (p.isUsingItem()) {
                if (use.is(Items.GOLDEN_APPLE) || use.is(Items.ENCHANTED_GOLDEN_APPLE)) sound = Sounds.APPLE;
                else if (use.is(Items.POTION)) sound = Sounds.POTION;
                else if (use.has(DataComponents.FOOD)) sound = Sounds.FOOD;
            }
            if (sound >= 0 && p.getUseItemRemainingTicks() <= 1) {
                if (eating != sound) play(sound);
                eating = sound;
            } else eating = -1;
        });
        ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> Combat.spawned(entity));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null) Combat.clear(); else Combat.tick();
        });
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() && player.getMainHandItem().is(ItemTags.SWORDS)) play(Sounds.SWORD);
            return InteractionResult.PASS;
        });
    }

    static void play(int cat) {
        int mode = Sounds.mode(cat);
        // the totem sound replaces the vanilla one inside the pack, the game plays it itself
        if (mode == Sounds.OFF || (mode == Sounds.MOD && Sounds.BUILT_IN[cat].length == 0)) return;
        var event = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("itemlook", Sounds.IDS[cat]));
        PLAYED[cat]++;
        var sounds = Minecraft.getInstance().getSoundManager();
        var sound = SimpleSoundInstance.forUI(event, 1f, 1f);
        if (cat == Sounds.KILL) {           // the kill sound is long: a new kill starts it over
            if (killSound != null) sounds.stop(killSound);
            killSound = sound;
        }
        sounds.play(sound);
    }

    /** the game plays only Ogg files whose first stream is Vorbis audio (no Opus, no video in front) */
    static boolean isVorbis(Path f) {
        try (var in = Files.newInputStream(f)) {
            byte[] h = in.readNBytes(27 + 255 + 7);
            if (h.length < 35 || !"OggS".equals(new String(h, 0, 4, StandardCharsets.ISO_8859_1))) return false;
            int at = 27 + (h[26] & 255);
            return at + 7 <= h.length && h[at] == 1 && "vorbis".equals(new String(h, at + 1, 6, StandardCharsets.ISO_8859_1));
        } catch (IOException e) {
            return false;
        }
    }

    static InputStream res(String name) { return ItemLook.class.getResourceAsStream("/assets/itemlook/res/" + name); }
}
