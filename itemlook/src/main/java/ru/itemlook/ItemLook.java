package ru.itemlook;

import com.mojang.blaze3d.platform.InputConstants;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.ImageInputStream;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

public class ItemLook implements ClientModInitializer {
    static final String[] CATS = {"sword", "totem", "apple", "shot", "hit", "kill", "mace", "potion"};
    static final int SHOT = 3, HIT = 4, KILL = 5, MACE = 6, POTION = 7;
    /** how often each sound was asked for, used by the game test */
    static final int[] PLAYED = new int[CATS.length];
    private static SimpleSoundInstance killSound;
    static final Properties CFG = new Properties();
    static boolean dirty, applyNow;
    private boolean eating, drinkingPotion;

    static Path dir() { return Minecraft.getInstance().gameDirectory.toPath().resolve("config/itemlook"); }
    static Path pack() { return Minecraft.getInstance().gameDirectory.toPath().resolve("resourcepacks/itemlook"); }
    static int get(String k, int def) {
        try { return Integer.parseInt(CFG.getProperty(k, "" + def)); } catch (NumberFormatException e) { return def; }
    }
    static String getString(String k, String def) { return CFG.getProperty(k, def); }
    static void set(String k, int v) { if (get(k, Integer.MIN_VALUE) != v) { CFG.setProperty(k, "" + v); dirty = true; } }
    /** Persist an editor choice immediately so closing the screen or the game cannot lose it. */
    static void setPersistent(String k, int v) {
        set(k, v);
        if (dirty) {
            save();
            dirty = false;
        }
    }
    /** Persist an item appearance change and schedule one resource-pack rebuild. */
    static void setPersistentAndApply(String k, int v) {
        int previous = get(k, Integer.MIN_VALUE);
        setPersistent(k, v);
        if (previous != v) applyNow = true;
    }
    static void setPersistent(String k, String value) {
        String previous = CFG.getProperty(k);
        if (!Objects.equals(previous, value)) {
            CFG.setProperty(k, value);
            save();
        }
    }
    /** Persist a sound assignment and rebuild the pack only when it actually changes. */
    static boolean setPersistentAndApply(String k, String value) {
        String previous = CFG.getProperty(k, "");
        if (Objects.equals(previous, value)) return false;
        setPersistent(k, value);
        applyNow = true;
        return true;
    }
    static void save() {
        try {
            Files.createDirectories(dir());
            try (var out = Files.newOutputStream(dir().resolve("config.properties"))) { CFG.store(out, null); }
        } catch (IOException e) { e.printStackTrace(); }
    }

    @Override
    public void onInitializeClient() {
        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("itemlook", "main"));
        KeyMapping key = KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.itemlook.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, category));
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("itemlook", "effects"), Effects::renderHud);
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
            try (var in = Files.newInputStream(dir().resolve("config.properties"))) { CFG.load(in); } catch (IOException ignored) { }
            ImageLibrary.ensure();
            // the pack keeps copies of the sounds, so it must be rebuilt after the mod is updated
            String version = FabricLoader.getInstance().getModContainer("itemlook").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("");
            if (!Files.exists(pack().resolve("pack.mcmeta")) || !version.equals(CFG.getProperty("version"))) {
                CFG.setProperty("version", version);
                applyNow = true;
                save();
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (key.consumeClick()) mc.setScreen(new VisualsMenu());
            if (applyNow && mc.getOverlay() == null) { applyNow = false; apply(); }
            var p = mc.player;
            if (p == null) return;
            ItemStack use = p.getUseItem();
            boolean using = p.isUsingItem();
            boolean food = using && use.has(DataComponents.FOOD);
            boolean potion = using && use.is(Items.POTION);
            if (food && p.getUseItemRemainingTicks() <= 1 && !eating) {
                eating = true;
                play(2); // legacy apple event now also serves the shared food sound slot
            }
            if (!food) eating = false;
            if (potion && p.getUseItemRemainingTicks() <= 1 && !drinkingPotion) {
                drinkingPotion = true;
                play(POTION);
            }
            if (!potion) drinkingPotion = false;
            Effects.tick(mc);
        });
        ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> Combat.spawned(entity));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null) Combat.clear(); else Combat.tick();
        });
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() && player.getMainHandItem().is(ItemTags.SWORDS)) play(0);
            return InteractionResult.PASS;
        });
    }

    static void play(int cat) {
        if (get("snd." + cat, 0) == 1) return;
        var event = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("itemlook", CATS[cat]));
        PLAYED[cat]++;
        var sounds = Minecraft.getInstance().getSoundManager();
        var sound = SimpleSoundInstance.forUI(event, 1f, 1f);
        if (cat == KILL) {                  // the kill sound is long: a new kill starts it over
            if (killSound != null) sounds.stop(killSound);
            killSound = sound;
        }
        sounds.play(sound);
    }

    /** the game plays only Ogg files whose first stream is Vorbis audio (no Opus, no video in front) */
    static boolean isVorbis(Path f) {
        try (var in = Files.newInputStream(f)) {
            byte[] h = in.readNBytes(27 + 255 + 7);
            if (h.length < 35 || !"OggS".equals(new String(h, 0, 4, java.nio.charset.StandardCharsets.ISO_8859_1))) return false;
            int at = 27 + (h[26] & 255);
            return at + 7 <= h.length && h[at] == 1 && "vorbis".equals(new String(h, at + 1, 6, java.nio.charset.StandardCharsets.ISO_8859_1));
        } catch (IOException e) {
            return false;
        }
    }

    // ---------- pictures ----------
    static InputStream res(String name) { return ItemLook.class.getResourceAsStream("/assets/itemlook/res/" + name); }
    static BufferedImage load(String name) {
        try (var in = res(name)) { return ImageIO.read(in); } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    static Path custom(int cat) { return dir().resolve("custom_" + CATS[cat]); }

    private static org.w3c.dom.Node gifNode(org.w3c.dom.Node root, String name) {
        if (root == null) return null;
        if (name.equals(root.getNodeName())) return root;
        for (org.w3c.dom.Node child = root.getFirstChild(); child != null; child = child.getNextSibling()) {
            org.w3c.dom.Node found = gifNode(child, name);
            if (found != null) return found;
        }
        return null;
    }

    private static int gifInt(org.w3c.dom.Node root, String nodeName, String attribute, int fallback) {
        org.w3c.dom.Node node = gifNode(root, nodeName);
        if (node == null || node.getAttributes() == null || node.getAttributes().getNamedItem(attribute) == null)
            return fallback;
        try { return Integer.parseInt(node.getAttributes().getNamedItem(attribute).getNodeValue()); }
        catch (NumberFormatException ignored) { return fallback; }
    }

    /** Decode GIF sub-frames using their offsets and disposal rules before exporting full frames. */
    private static java.util.List<BufferedImage> readCustom(Path f) throws IOException {
        var out = new ArrayList<BufferedImage>();
        try (ImageInputStream in = ImageIO.createImageInputStream(f.toFile())) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw new IOException("not an image");
            var reader = readers.next();
            try {
                reader.setInput(in, false, false);
                boolean gif = reader.getFormatName().equalsIgnoreCase("gif");
                if (!gif) {
                    BufferedImage image = reader.read(0);
                    if (image != null) out.add(scale(image, 128, false));
                    return out;
                }

                javax.imageio.metadata.IIOMetadata streamMetadata = reader.getStreamMetadata();
                org.w3c.dom.Node streamRoot = streamMetadata == null ? null
                        : streamMetadata.getAsTree("javax_imageio_gif_stream_1.0");
                int width = gifInt(streamRoot, "LogicalScreenDescriptor", "logicalScreenWidth", -1);
                int height = gifInt(streamRoot, "LogicalScreenDescriptor", "logicalScreenHeight", -1);
                int count = Math.min(60, reader.getNumImages(true));
                if (width <= 0 || height <= 0) {
                    BufferedImage first = reader.read(0);
                    width = first.getWidth(); height = first.getHeight();
                }
                BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                java.awt.Rectangle previousRect = null;
                String previousDisposal = "none";
                BufferedImage previousCanvas = null;

                for (int i = 0; i < count; i++) {
                    if (i > 0 && previousRect != null) {
                        if ("restoreToBackgroundColor".equals(previousDisposal)) {
                            Graphics2D clear = canvas.createGraphics();
                            clear.setComposite(java.awt.AlphaComposite.Clear);
                            clear.fillRect(previousRect.x, previousRect.y, previousRect.width, previousRect.height);
                            clear.dispose();
                        } else if ("restoreToPrevious".equals(previousDisposal) && previousCanvas != null) {
                            canvas = previousCanvas;
                        }
                    }

                    javax.imageio.metadata.IIOMetadata metadata = reader.getImageMetadata(i);
                    org.w3c.dom.Node root = metadata.getAsTree("javax_imageio_gif_image_1.0");
                    int left = gifInt(root, "ImageDescriptor", "imageLeftPosition", 0);
                    int top = gifInt(root, "ImageDescriptor", "imageTopPosition", 0);
                    BufferedImage frame = reader.read(i);
                    java.awt.Rectangle rect = new java.awt.Rectangle(left, top, frame.getWidth(), frame.getHeight());
                    String disposal = "none";
                    org.w3c.dom.Node control = gifNode(root, "GraphicControlExtension");
                    if (control != null && control.getAttributes() != null
                            && control.getAttributes().getNamedItem("disposalMethod") != null)
                        disposal = control.getAttributes().getNamedItem("disposalMethod").getNodeValue();

                    previousCanvas = "restoreToPrevious".equals(disposal) ? copyImage(canvas) : null;
                    Graphics2D draw = canvas.createGraphics();
                    draw.setComposite(java.awt.AlphaComposite.SrcOver);
                    draw.drawImage(frame, left, top, null);
                    draw.dispose();
                    out.add(scale(copyImage(canvas), 128, false));
                    previousRect = rect;
                    previousDisposal = disposal;
                }
            } finally {
                reader.dispose();
            }
        }
        return out;
    }

    private static BufferedImage copyImage(BufferedImage source) {
        BufferedImage copy = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = copy.createGraphics();
        graphics.drawImage(source, 0, 0, null);
        graphics.dispose();
        return copy;
    }

    private static BufferedImage scale(BufferedImage src, int size, boolean fill) {
        var out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        float a = size / (float) src.getWidth(), b = size / (float) src.getHeight();
        float k = fill ? Math.max(a, b) : Math.min(a, b);
        int w = Math.max(1, Math.round(src.getWidth() * k)), h = Math.max(1, Math.round(src.getHeight() * k));
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, (size - w) / 2, (size - h) / 2, w, h, null);
        g.dispose();
        return out;
    }

    /** vertical strip of square frames, or null when the mode is "off" or there is nothing uploaded */
    static BufferedImage art(int cat, int mode) {
        if (mode == 2) return null;
        java.util.List<BufferedImage> frames = new ArrayList<>();
        String mask = null;
        if (mode == 3) {
            if (!Files.exists(custom(cat))) return null;
            try { frames = readCustom(custom(cat)); } catch (IOException e) { e.printStackTrace(); return null; }
            if (cat == 1) mask = get("shape.1", 0) == 0 ? "m_circle" : "m_totem";
            else if (get("shape." + cat, 1) == 1) mask = cat == 0 ? "m_sword" : "m_apple";
        } else if (cat == 0) {
            frames.add(load(mode == 0 ? "face.png" : "whip.png"));
            if (mode == 0) mask = "m_sword";
        } else if (cat == 1) {
            var strip = load("totem.png");
            for (int y = 0; y < strip.getHeight(); y += strip.getWidth())
                frames.add(strip.getSubimage(0, y, strip.getWidth(), strip.getWidth()));
            mask = mode == 0 ? "m_circle" : "m_totem";
        } else {
            frames.add(load("candy.png"));
            if (mode == 0) mask = "m_apple";
        }
        if (frames.isEmpty()) return null;
        int s = cat == 1 ? 96 : 128;
        var out = new BufferedImage(s, s * frames.size(), BufferedImage.TYPE_INT_ARGB);
        BufferedImage m = mask == null ? null : scale(load(mask + ".png"), s, false);
        for (int i = 0; i < frames.size(); i++) {
            var f = scale(frames.get(i), s, mask != null && cat != 2);
            for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) {
                int c = f.getRGB(x, y);
                if (m != null) {
                    if ((m.getRGB(x, y) >>> 24) < 128) c = 0;
                    else {
                        if (cat == 2) c = over(c, 0xFFFFCD3C);
                        if (cat == 1) {
                            double d = Math.hypot(x - s / 2.0, y + s * .45);
                            if (d < s * .8) c = mix(c, 0xFFFFFFFF, .22);        // glass shine
                            if (edge(m, x, y)) c = 0xFFE1F2FF;                  // rim
                        }
                    }
                }
                out.setRGB(x, i * s + y, c);
            }
        }
        return out;
    }
    private static boolean edge(BufferedImage m, int x, int y) {
        for (int dx = -3; dx <= 3; dx += 3) for (int dy = -3; dy <= 3; dy += 3) {
            int a = x + dx, b = y + dy;
            if (a < 0 || b < 0 || a >= m.getWidth() || b >= m.getHeight() || (m.getRGB(a, b) >>> 24) < 128) return true;
        }
        return false;
    }
    static int mix(int a, int b, double k) {
        int r = 0;
        for (int sh = 0; sh <= 16; sh += 8) r |= (int) (((a >> sh) & 255) * (1 - k) + ((b >> sh) & 255) * k) << sh;
        return r | (a & 0xFF000000);
    }
    private static int over(int top, int bottom) { return mix(bottom, top, (top >>> 24) / 255.0); }

    static BufferedImage purple(BufferedImage in) {
        var out = new BufferedImage(in.getWidth(), in.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < in.getHeight(); y++) for (int x = 0; x < in.getWidth(); x++) {
            int c = in.getRGB(x, y);
            double l = (((c >> 16) & 255) * .3 + ((c >> 8) & 255) * .59 + (c & 255) * .11) / 255;
            int p = l < .5 ? mix(0xFF280046, 0xFFA03CE6, l * 2) : mix(0xFFA03CE6, 0xFFF5D7FF, l * 2 - 1);
            out.setRGB(x, y, (p & 0xFFFFFF) | (c & 0xFF000000));
        }
        return out;
    }

    // ---------- generated resource pack ----------
    private static void write(Path f, String text) throws IOException {
        Files.createDirectories(f.getParent());
        Files.writeString(f, text);
    }

    private static String tr(int cat, String rot, double tx, double ty, double tz, double sc) {
        double k = sc * get("size." + cat, 100) / 100.0;
        return String.format(Locale.ROOT, "{\"rotation\":[%s],\"translation\":[%.3f,%.3f,%.3f],\"scale\":[%.3f,%.3f,%.3f]}",
                rot, tx + get("x." + cat, 0) / 12.5, ty + get("y." + cat, 0) / 12.5, tz + get("z." + cat, 0) / 12.5, k, k, k);
    }

    private static void item(Path assets, int cat, String vanilla, String tex, boolean handheld) throws IOException {
        String third = handheld ? "0,-90,55" : "0,0,0", thirdL = handheld ? "0,90,-55" : "0,0,0";
        String first = "0,-90,25", firstL = "0,90,-25";
        double ty = handheld ? 4 : 3, tz = handheld ? .5 : 1, sc = handheld ? .85 : .55;
        write(assets.resolve("minecraft/items/" + vanilla + ".json"),
                "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"itemlook:item/" + vanilla + "\"}}");
        write(assets.resolve("itemlook/models/item/" + vanilla + ".json"),
                "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"itemlook:item/" + tex + "\"},\"display\":{"
                + "\"thirdperson_righthand\":" + tr(cat, third, 0, ty, tz, sc)
                + ",\"thirdperson_lefthand\":" + tr(cat, thirdL, 0, ty, tz, sc)
                + ",\"firstperson_righthand\":" + tr(cat, first, 1.13, 3.2, 1.13, .68)
                + ",\"firstperson_lefthand\":" + tr(cat, firstL, 1.13, 3.2, 1.13, .68) + "}}");
    }

    private static void texture(Path assets, String name, BufferedImage img) throws IOException {
        Path f = assets.resolve("itemlook/textures/item/" + name + ".png");
        Files.createDirectories(f.getParent());
        ImageIO.write(img, "png", f.toFile());
        if (img.getHeight() > img.getWidth())
            write(f.resolveSibling(name + ".png.mcmeta"), "{\"animation\":{\"frametime\":2}}");
    }

    private static void wipe(Path p) throws IOException {
        if (!Files.exists(p)) return;
        try (var walk = Files.walk(p)) {
            for (Path f : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(f);
        }
    }

    /** Build an animated item texture from the image assigned to this exact item. */
    private static BufferedImage assignedArt(ItemCatalog.Entry entry, int category) {
        Path file = ImageLibrary.assignedImage(entry);
        if (file == null) return null;
        try {
            List<BufferedImage> frames = readCustom(file);
            if (frames.isEmpty()) return null;
            String mask = null;
            if (category == 0) mask = "m_sword";
            else if (category == 1) mask = get("shape.1", 0) == 0 ? "m_circle" : "m_totem";
            else if (category == 2 && get("shape.2", 1) == 1) mask = "m_apple";
            int size = category == 1 ? 96 : 128;
            BufferedImage out = new BufferedImage(size, size * frames.size(), BufferedImage.TYPE_INT_ARGB);
            BufferedImage matte = mask == null ? null : scale(load(mask + ".png"), size, false);
            for (int frame = 0; frame < frames.size(); frame++) {
                BufferedImage scaled = scale(frames.get(frame), size, mask != null && category == 2);
                for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
                    int pixel = scaled.getRGB(x, y);
                    if (matte != null && (matte.getRGB(x, y) >>> 24) < 128) pixel = 0;
                    else if (matte != null && category == 2) pixel = over(pixel, 0xFFFFCD3C);
                    else if (matte != null && category == 1) {
                        double distance = Math.hypot(x - size / 2.0, y + size * .45);
                        if (distance < size * .8) pixel = mix(pixel, 0xFFFFFFFF, .22);
                        if (edge(matte, x, y)) pixel = 0xFFE1F2FF;
                    }
                    out.setRGB(x, frame * size + y, pixel);
                }
            }
            return out;
        } catch (IOException e) {
            e.printStackTrace();
            return null;
        }
    }

    /**
     * Totem options are item-specific even though Minecraft currently has one
     * vanilla totem item. The "off" option leaves the vanilla definition alone.
     */
    private static void applyTotemItem(Path assets) throws IOException {
        ItemCatalog.Entry entry = ItemCatalog.find("minecraft:totem_of_undying");
        if (entry != null && CFG.containsKey(entry.configKey())) {
            int choice = get(entry.configKey(), entry.defaultChoice());
            if (choice == 2) return;
            if (choice < 0 || choice > 3) return;
            BufferedImage image = choice == 3
                    ? assignedArt(entry, 1)
                    : art(1, choice);
            if (image == null) return;
            texture(assets, "totem_individual", image);
            item(assets, 1, "totem_of_undying", "totem_individual", false);
            return;
        }

        // Compatibility for existing installations using the original category setting.
        var legacy = art(1, get("look.1", 0));
        if (legacy != null) {
            texture(assets, "totem", legacy);
            item(assets, 1, "totem_of_undying", "totem", false);
        }
    }

    /**
     * "Обычное" keeps each apple's vanilla appearance. Custom apple textures are
     * deliberately deferred until the shared image library can assign a distinct
     * asset to each registry ID instead of reusing one category-wide upload.
     */
    private static void applyAppleItems(Path assets) throws IOException {
        List<ItemCatalog.Entry> apples = ItemCatalog.in(ItemCatalog.Category.APPLES);
        boolean hasIndividualSettings = apples.stream().anyMatch(entry -> CFG.containsKey(entry.configKey()));
        if (hasIndividualSettings) {
            for (ItemCatalog.Entry entry : apples) {
                if (!CFG.containsKey(entry.configKey()) || get(entry.configKey(), 0) != 1) continue;
                BufferedImage image = assignedArt(entry, 2);
                if (image == null) continue;
                String itemId = entry.registryId().substring(entry.registryId().indexOf(':') + 1);
                String textureId = "apple_" + itemId;
                texture(assets, textureId, image);
                if (itemId.equals("enchanted_golden_apple")) {
                    texture(assets, textureId + "_purple", purple(image));
                    item(assets, 2, itemId, textureId + "_purple", false);
                } else {
                    item(assets, 2, itemId, textureId, false);
                }
            }
            return;
        }

        // Preserve the previous category-wide behavior for older configurations.
        var legacy = art(2, get("look.2", 0));
        if (legacy != null) {
            texture(assets, "apple", legacy);
            texture(assets, "apple_purple", purple(legacy));
            item(assets, 2, "golden_apple", "apple", false);
            item(assets, 2, "enchanted_golden_apple", "apple_purple", false);
        }
    }

    /** Recolor an existing item sprite while preserving its alpha and light/dark detail. */
    private static BufferedImage recolor(BufferedImage source, int tint) {
        if ((tint & 0xFFFFFF) == 0xFFFFFF) return source;
        double tr = ((tint >> 16) & 255) / 255.0;
        double tg = ((tint >> 8) & 255) / 255.0;
        double tb = (tint & 255) / 255.0;
        BufferedImage out = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < source.getHeight(); y++) for (int x = 0; x < source.getWidth(); x++) {
            int pixel = source.getRGB(x, y), alpha = pixel >>> 24;
            if (alpha == 0) { out.setRGB(x, y, 0); continue; }
            double r = ((pixel >> 16) & 255) / 255.0;
            double g = ((pixel >> 8) & 255) / 255.0;
            double b = (pixel & 255) / 255.0;
            // Keep the source's luminance as the shading mask; the selected RGB
            // determines the hue while highlights and shadows remain recognizable.
            double luminance = Math.max(0.12, Math.min(1.0, .2126 * r + .7152 * g + .0722 * b));
            double shade = .28 + luminance * .92;
            int rr = (int) Math.round(Math.min(1, tr * shade) * 255);
            int gg = (int) Math.round(Math.min(1, tg * shade) * 255);
            int bb = (int) Math.round(Math.min(1, tb * shade) * 255);
            out.setRGB(x, y, (alpha << 24) | (rr << 16) | (gg << 8) | bb);
        }
        return out;
    }

    /** Read a vanilla item sprite from Minecraft's active resource manager. */
    private static BufferedImage vanillaItemTexture(String itemPath) throws IOException {
        Identifier id = Identifier.fromNamespaceAndPath("minecraft", "textures/item/" + itemPath + ".png");
        var resource = Minecraft.getInstance().getResourceManager().getResource(id)
                .orElseThrow(() -> new IOException("Missing vanilla item texture: " + id));
        try (InputStream in = resource.open()) {
            BufferedImage image = ImageIO.read(in);
            if (image == null) throw new IOException("Invalid vanilla item texture: " + id);
            return image;
        }
    }

    /**
     * Build a potion liquid layer from the image assigned to this exact potion.
     * The vanilla liquid sprite supplies the alpha silhouette, so the bottle
     * overlay remains a separate vanilla layer in the generated model.
     */
    private static BufferedImage assignedPotionArt(ItemCatalog.Entry entry, String itemId, int tint) throws IOException {
        Path file = ImageLibrary.assignedImage(entry);
        if (file == null) return null;
        List<BufferedImage> frames = readCustom(file);
        if (frames.isEmpty()) return null;
        BufferedImage vanillaMask = vanillaItemTexture(itemId);
        int width = vanillaMask.getWidth(), height = vanillaMask.getHeight();
        int frameSize = Math.max(width, height);
        BufferedImage out = new BufferedImage(width, height * frames.size(), BufferedImage.TYPE_INT_ARGB);
        for (int frame = 0; frame < frames.size(); frame++) {
            BufferedImage source = scale(frames.get(frame), frameSize, false);
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                int maskAlpha = vanillaMask.getRGB(x, y) >>> 24;
                int pixel = source.getRGB(x, y);
                int alpha = ((pixel >>> 24) * maskAlpha) / 255;
                pixel = (pixel & 0x00FFFFFF) | (alpha << 24);
                if (tint != 0xFFFFFF && alpha > 0) pixel = recolorPixel(pixel, tint);
                out.setRGB(x, frame * height + y, pixel);
            }
        }
        return out;
    }

    private static int recolorPixel(int pixel, int tint) {
        double tr = ((tint >> 16) & 255) / 255.0;
        double tg = ((tint >> 8) & 255) / 255.0;
        double tb = (tint & 255) / 255.0;
        double r = ((pixel >> 16) & 255) / 255.0;
        double g = ((pixel >> 8) & 255) / 255.0;
        double b = (pixel & 255) / 255.0;
        double luminance = Math.max(0.12, Math.min(1.0, .2126 * r + .7152 * g + .0722 * b));
        double shade = .28 + luminance * .92;
        return (pixel & 0xFF000000)
                | ((int) Math.round(Math.min(1, tr * shade) * 255) << 16)
                | ((int) Math.round(Math.min(1, tg * shade) * 255) << 8)
                | (int) Math.round(Math.min(1, tb * shade) * 255);
    }

    /** Apply per-item tint to tools, food and potion sprites without changing their silhouettes. */
    private static void applyColorItems(Path assets, ItemCatalog.Category category, int transformCategory) throws IOException {
        for (ItemCatalog.Entry entry : ItemCatalog.in(category)) {
            if (entry.editorKind() != ItemCatalog.EditorKind.COLOR
                    && entry.editorKind() != ItemCatalog.EditorKind.COLOR_AND_CHOICE) continue;
            boolean potion = category == ItemCatalog.Category.POTIONS;
            int choice = get(entry.configKey(), entry.defaultChoice());
            boolean useCustomPotion = potion && choice == 1;
            if (!CFG.containsKey(entry.colorKey()) && !useCustomPotion) continue;
            int tint = get(entry.colorKey(), 0xFFFFFF) & 0xFFFFFF;
            if (tint == 0xFFFFFF && !useCustomPotion) continue;
            String itemId = entry.registryId().substring(entry.registryId().indexOf(':') + 1);
            try {
                BufferedImage original = vanillaItemTexture(itemId);
                BufferedImage tinted = useCustomPotion
                        ? assignedPotionArt(entry, itemId, tint)
                        : recolor(original, tint);
                if (tinted == null) continue;
                String textureId = "editor_" + itemId;
                texture(assets, textureId, tinted);
                if (category == ItemCatalog.Category.POTIONS) {
                    // Keep the vanilla item definition (including its potion tint source)
                    // and the bottle overlay. Replace only the liquid texture layer.
                    write(assets.resolve("minecraft/models/item/" + itemId + ".json"),
                            "{\"parent\":\"minecraft:item/generated\",\"textures\":{"
                            + "\"layer0\":\"minecraft:item/potion_overlay\","
                            + "\"layer1\":\"itemlook:item/" + textureId + "\"}}");
                } else {
                    item(assets, transformCategory, itemId, textureId, false);
                }
            } catch (IOException missingTexture) {
                // One missing/renamed vanilla sprite must not prevent every other
                // configured item and sound from being written into the resource pack.
                System.err.println("[Plushki Visuals] Не удалось перекрасить " + itemId + ": " + missingTexture.getMessage());
            }
        }
    }

    /**
     * Apply the new per-item sword choices when the user has configured at least one
     * individual sword. Unconfigured swords are deliberately left vanilla; this keeps
     * changing one row from unexpectedly changing every sword in the game.
     *
     * Older installations that have never touched the individual editor retain the
     * original category-wide setting as a compatibility fallback.
     */
    private static void applySwordItems(Path assets) throws IOException {
        List<ItemCatalog.Entry> swords = ItemCatalog.in(ItemCatalog.Category.SWORDS);
        boolean hasIndividualSettings = swords.stream().anyMatch(entry -> CFG.containsKey(entry.configKey()));

        if (!hasIndividualSettings) {
            var legacy = art(0, get("look.0", 0));
            if (legacy == null) return;
            texture(assets, "sword", legacy);
            for (String material : new String[]{"wooden", "stone", "copper", "iron", "golden", "diamond", "netherite"}) {
                item(assets, 0, material + "_sword", "sword", get("look.0", 0) == 0);
            }
            return;
        }

        for (ItemCatalog.Entry entry : swords) {
            if (!CFG.containsKey(entry.configKey())) continue;
            int choice = get(entry.configKey(), entry.defaultChoice());
            // "Выкл" means restore the untouched vanilla item definition.
            if (choice == 2) continue;
            if (choice < 0 || choice > 3) continue;

            String itemId = entry.registryId().substring(entry.registryId().indexOf(':') + 1);
            String textureId = "sword_" + itemId;
            BufferedImage image = choice == 3
                    ? assignedArt(entry, 0)
                    : art(0, choice);
            if (image == null) continue;
            texture(assets, textureId, image);
            item(assets, 0, itemId, textureId, choice == 0);
        }
    }

    static void apply() {
        Minecraft mc = Minecraft.getInstance();
        try {
            Path root = pack(), assets = root.resolve("assets");
            wipe(root);
            write(root.resolve("pack.mcmeta"), "{\"pack\":{\"description\":\"Item Look\",\"min_format\":75,\"max_format\":75}}");
            applySwordItems(assets);
            applyTotemItem(assets);
            applyAppleItems(assets);
            applyColorItems(assets, ItemCatalog.Category.TOOLS, 0);
            applyColorItems(assets, ItemCatalog.Category.FOOD, 2);
            applyColorItems(assets, ItemCatalog.Category.POTIONS, 2);
            var events = new ArrayList<String>();
            for (int i = 0; i < CATS.length; i++) {
                Path ogg = assets.resolve("itemlook/sounds/" + CATS[i] + ".ogg");
                Files.createDirectories(ogg.getParent());
                Path own = dir().resolve("sound_" + CATS[i] + ".ogg");
                String editorKey = i == 0 ? "weapon" : i == 2 ? "food" : i == POTION ? "potion" : "";
                String assignedName = editorKey.isEmpty() ? "" : getString("sound.editor." + editorKey, "");
                Path assigned = assignedName.isBlank() ? null : ImageLibrary.soundsRoot().resolve(assignedName).normalize();
                boolean assignedValid = assigned != null && assigned.getParent().equals(ImageLibrary.soundsRoot().toAbsolutePath().normalize())
                        && Files.isRegularFile(assigned) && isVorbis(assigned);
                boolean custom = assignedValid || (get("snd." + i, 0) == 2 && isVorbis(own));
                var names = new ArrayList<String>();
                if (!custom && i == SHOT) {             // two clips, the game picks one at random
                    for (String n : new String[]{"shot1", "shot2"}) {
                        try (var in = res(n + ".ogg")) { Files.copy(in, ogg.resolveSibling(n + ".ogg")); }
                        names.add("\"itemlook:" + n + "\"");
                    }
                } else {
                    if (assignedValid) Files.copy(assigned, ogg);
                    else if (custom) Files.copy(own, ogg);
                    else if (i == POTION) {
                        try (var in = res("apple.ogg")) { Files.copy(in, ogg); }
                    } else try (var in = res(CATS[i] + ".ogg")) { Files.copy(in, ogg); }
                    names.add("\"itemlook:" + CATS[i] + "\"");
                }
                events.add("\"" + CATS[i] + "\":{\"sounds\":[" + String.join(",", names) + "]}");
            }
            try (var in = res("health_alert.ogg")) { Files.copy(in, assets.resolve("itemlook/sounds/health_alert.ogg")); }
            events.add("\"health_alert\":{\"sounds\":[\"itemlook:health_alert\"]}");
            write(assets.resolve("itemlook/sounds.json"), "{" + String.join(",", events) + "}");
            if (get("snd.1", 0) != 1)
                write(assets.resolve("minecraft/sounds.json"), "{\"item.totem.use\":{\"replace\":true,\"sounds\":[\"itemlook:totem\"]}}");
            var repo = mc.getResourcePackRepository();
            repo.reload();
            repo.addPack("file/itemlook");
            if (!mc.options.resourcePacks.contains("file/itemlook")) mc.options.resourcePacks.add("file/itemlook");
            mc.options.save();
            mc.reloadResourcePacks();
        } catch (IOException e) { e.printStackTrace(); }
    }
}
