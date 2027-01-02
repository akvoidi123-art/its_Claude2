package ru.itemlook;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** Writes the generated resource pack from the saved settings. Untouched items stay vanilla. */
final class PackBuilder {
    private PackBuilder() { }

    static Path root() { return Minecraft.getInstance().gameDirectory.toPath().resolve("resourcepacks/itemlook"); }

    static void apply() {
        Minecraft mc = Minecraft.getInstance();
        try {
            Path root = root(), assets = root.resolve("assets");
            wipe(root);
            write(root.resolve("pack.mcmeta"), "{\"pack\":{\"description\":\"Plushki Visuals\",\"min_format\":75,\"max_format\":75}}");
            for (ItemCatalog.Entry e : ItemCatalog.all()) {
                try { item(assets, e); }
                catch (IOException | RuntimeException ex) {
                    System.err.println("[Plushki Visuals] " + e.item() + ": " + ex);
                }
            }
            sounds(assets);
            armor(assets);
            gui(assets);
            var repo = mc.getResourcePackRepository();
            repo.reload();
            repo.addPack("file/itemlook");
            if (!mc.options.resourcePacks.contains("file/itemlook")) mc.options.resourcePacks.add("file/itemlook");
            mc.options.save();
            mc.reloadResourcePacks();
        } catch (IOException e) { e.printStackTrace(); }
    }

    /** the enchanted apple has no texture of its own */
    static String sprite(String item) { return item.equals("enchanted_golden_apple") ? "golden_apple" : item; }

    /** straight from the game's own jar, never from a pack (ours would tint twice) */
    private static BufferedImage vanillaFile(String path) throws IOException {
        var res = Minecraft.getInstance().getVanillaPackResources().getResource(
                net.minecraft.server.packs.PackType.CLIENT_RESOURCES,
                Identifier.fromNamespaceAndPath("minecraft", path));
        if (res == null) throw new IOException("нет файла " + path);
        try (InputStream in = res.get()) {
            BufferedImage image = ImageIO.read(in);
            if (image == null) throw new IOException("плохая картинка " + path);
            return image;
        }
    }

    private static BufferedImage vanilla(String name) throws IOException {
        return vanillaFile("textures/item/" + name + ".png");
    }

    private static int colorOf(String item) {
        for (ItemCatalog.Entry e : ItemCatalog.in(ItemCatalog.Category.ARMOR))
            if (e.item().equals(item)) return ItemLook.get(e.colorKey(), 0xFFFFFF) & 0xFFFFFF;
        return 0xFFFFFF;
    }

    /**
     * The armour seen on the player. One texture holds helmet, chestplate and boots, so each
     * part of it gets the colour of its own piece.
     */
    private static void armor(Path assets) throws IOException {
        String[][] materials = {{"netherite", "netherite"}, {"diamond", "diamond"}, {"iron", "iron"}, {"copper", "copper"},
                {"gold", "golden"}, {"chainmail", "chainmail"}, {"leather", "leather"}, {"turtle_scute", "turtle"}};
        for (String[] m : materials) {
            int helmet = colorOf(m[1] + "_helmet"), chest = colorOf(m[1] + "_chestplate");
            int legs = colorOf(m[1] + "_leggings"), boots = colorOf(m[1] + "_boots");
            if ((helmet & chest & legs & boots) == 0xFFFFFF) continue;
            try {
                String body = "textures/entity/equipment/humanoid/" + m[0] + ".png";
                BufferedImage source = vanillaFile(body);
                BufferedImage a = Art.tint(source, helmet), b = Art.tint(source, chest), c = Art.tint(source, boots);
                BufferedImage out = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < out.getHeight(); y++) for (int x = 0; x < out.getWidth(); x++) {
                    boolean head = y < out.getHeight() / 2, foot = x < out.getWidth() / 4;
                    out.setRGB(x, y, (head ? a : foot ? c : b).getRGB(x, y));
                }
                png(assets.resolve("minecraft/" + body), out);
                if (!m[0].equals("turtle_scute")) {
                    String lower = "textures/entity/equipment/humanoid_leggings/" + m[0] + ".png";
                    png(assets.resolve("minecraft/" + lower), Art.tint(vanillaFile(lower), legs));
                }
                // leather is normally dyed by the game; without this our colour would be mixed with brown
                if (m[0].equals("leather")) write(assets.resolve("minecraft/equipment/leather.json"),
                        "{\"layers\":{\"humanoid\":[{\"texture\":\"minecraft:leather\"}],"
                        + "\"humanoid_leggings\":[{\"texture\":\"minecraft:leather\"}],"
                        + "\"horse_body\":[{\"texture\":\"minecraft:leather\"}]}}");
            } catch (IOException e) { System.err.println("[Plushki Visuals] " + m[0] + ": " + e); }
        }
    }

    /** pictures of the game windows; applied together with everything else */
    private static void gui(Path assets) {
        // one texture pixel per screen pixel at the current interface scale
        int k = Math.max(1, Math.min(6, (int) Math.round((double) Minecraft.getInstance().getWindow().getGuiScale())));
        for (int i = 0; i < GuiSkins.IDS.length; i++) {
            String id = GuiSkins.IDS[i];
            Path file = ImageLibrary.image(ItemLook.getString("gui.image." + id, ""));
            int color = ItemLook.get("gui.color." + id, 0xC6C6C6);
            if (file == null && color == 0xC6C6C6) continue;
            try {
                BufferedImage picture = file == null ? null : ImageIO.read(file.toFile());    // full size, readFrames shrinks
                String texture = "textures/gui/container/" + GuiSkins.FILES[i] + ".png";
                png(assets.resolve("minecraft/" + texture), GuiSkins.bake(vanillaFile(texture), picture,
                        GuiSkins.width(id), GuiSkins.height(id), k,
                        ItemLook.get("gui.opacity." + id, 100), ItemLook.get("gui.scale." + id, 100),
                        ItemLook.get("gui.x." + id, 0), ItemLook.get("gui.y." + id, 0), color));
            } catch (IOException | RuntimeException e) { System.err.println("[Plushki Visuals] gui " + id + ": " + e); }
        }
    }

    private static void png(Path f, BufferedImage img) throws IOException {
        Files.createDirectories(f.getParent());
        ImageIO.write(img, "png", f.toFile());
    }

    /** the picture for this item before tinting; null when the item keeps the vanilla sprite */
    private static BufferedImage art(ItemCatalog.Entry e, String look) throws IOException {
        int mask = ItemLook.get(e.key("mask"), 0);
        switch (look) {
            case "art": return Art.strip(List.of(Art.res("face.png")), 128, "m_sword", true, false, false);
            case "whip": return Art.strip(List.of(Art.res("whip.png")), 128, null, false, false, false);
            case "candy": return Art.strip(List.of(Art.res("candy.png")), 128, "m_apple", false, true, false);
            case "cutout": return Art.strip(List.of(Art.res("candy.png")), 128, null, false, false, false);
            case "round", "shape": {
                BufferedImage sheet = Art.res("totem.png");
                var frames = new ArrayList<BufferedImage>();
                for (int y = 0; y + sheet.getWidth() <= sheet.getHeight(); y += sheet.getWidth())
                    frames.add(sheet.getSubimage(0, y, sheet.getWidth(), sheet.getWidth()));
                return Art.strip(frames, 96, look.equals("round") ? "m_circle" : "m_totem", true, false, true);
            }
            case "custom": {
                Path file = ImageLibrary.image(ItemLook.getString(e.textureKey(), ""));
                if (file == null) return null;
                List<BufferedImage> frames = Art.readFrames(file);
                if (frames.isEmpty()) return null;
                return switch (e.category()) {
                    case SWORDS -> Art.strip(frames, 128, mask == 0 ? null : "m_sword", mask != 0, false, false);
                    case APPLES -> Art.strip(frames, 128, mask == 0 ? null : "m_apple", false, mask != 0, false);
                    case TOTEMS -> Art.strip(frames, 96, mask == 0 ? null : mask == 2 ? "m_totem" : "m_circle", mask != 0, false, mask != 0);
                    default -> Art.strip(frames, 128, null, false, false, false);
                };
            }
            default: return null;
        }
    }

    private static void item(Path assets, ItemCatalog.Entry e) throws IOException {
        String look = ItemLook.look(e);
        int tint = ItemLook.get(e.colorKey(), 0xFFFFFF) & 0xFFFFFF;
        boolean moved = ItemLook.get(e.key("size"), 100) != 100 || ItemLook.get(e.key("x"), 0) != 0
                || ItemLook.get(e.key("y"), 0) != 0 || ItemLook.get(e.key("z"), 0) != 0;
        BufferedImage picture = art(e, look);
        if (picture == null && tint == 0xFFFFFF && !moved) return;

        String id = e.item(), tex = "look_" + id;
        if (e.category() == ItemCatalog.Category.POTIONS) {
            potion(assets, e, picture, tint, moved);
            return;
        }
        boolean fromVanilla = picture == null;
        if (fromVanilla) picture = vanilla(sprite(id));
        picture = Art.tint(picture, tint);
        if (id.equals("enchanted_golden_apple")) {
            // the enchanted apple must still look enchanted when the player picked no colour of their own
            if (!fromVanilla && tint == 0xFFFFFF) picture = Art.purple(picture);
        }
        texture(assets, tex, picture);
        // pictures other than the whip are flat images, held like ordinary items
        boolean handheld = e.tool() && (fromVanilla || look.equals("whip"));
        model(assets, e, "minecraft:item/" + (handheld ? "handheld" : "generated"),
                "\"layer0\":\"itemlook:item/" + tex + "\"", handheld, moved);
    }

    /**
     * Vanilla potion: layer0 is the liquid (coloured by the effect), layer1 the white bottle.
     * The chosen colour goes only on the bottle; an own picture replaces the liquid.
     */
    private static void potion(Path assets, ItemCatalog.Entry e, BufferedImage picture, int tint, boolean moved) throws IOException {
        String id = e.item();
        BufferedImage mask = vanilla("potion_overlay");
        String liquid = "minecraft:item/potion_overlay", bottle = "minecraft:item/" + id;
        if (tint != 0xFFFFFF) {
            texture(assets, "rim_" + id, Art.tint(vanilla(id), tint));
            bottle = "itemlook:item/rim_" + id;
        }
        if (picture != null && ItemLook.getString(e.textureKey(), "").startsWith("plushki_draw_")) {
            texture(assets, "look_" + id, picture);
            write(assets.resolve("itemlook/models/item/" + id + ".json"),
                    "{\\"parent\\":\\"minecraft:item/generated\\",\\"textures\\":{\\"layer0\\":\\"itemlook:item/look_" + id + "\\"}"
                    + (moved ? "," + display(e, false) : "") + "}");
            write(assets.resolve("minecraft/items/" + id + ".json"),
                    "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"itemlook:item/" + id + "\"}}");
            return;
        }
        if (picture != null) {
            int w = mask.getWidth() * 4, h = mask.getHeight() * 4;
            int frames = picture.getHeight() / picture.getWidth();
            BufferedImage own = new BufferedImage(w, h * frames, BufferedImage.TYPE_INT_ARGB);
            for (int f = 0; f < frames; f++) {
                BufferedImage src = Art.scale(picture.getSubimage(0, f * picture.getWidth(), picture.getWidth(), picture.getWidth()), w, true);
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
                    if ((mask.getRGB(x / 4, y / 4) >>> 24) != 0) own.setRGB(x, f * h + y, src.getRGB(x, y * w / h));
            }
            texture(assets, "look_" + id, own);
            liquid = "itemlook:item/look_" + id;
        }
        write(assets.resolve("itemlook/models/item/" + id + ".json"),
                "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"" + liquid + "\",\"layer1\":\"" + bottle + "\"}"
                + (moved ? "," + display(e, false) : "") + "}");
        String tints = picture != null ? "" : ",\"tints\":[{\"type\":\"minecraft:potion\",\"default\":-13083194}]";
        write(assets.resolve("minecraft/items/" + id + ".json"),
                "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"itemlook:item/" + id + "\"" + tints + "}}");
    }

    private static void model(Path assets, ItemCatalog.Entry e, String parent, String textures, boolean handheld, boolean moved) throws IOException {
        String id = e.item();
        write(assets.resolve("itemlook/models/item/" + id + ".json"),
                "{\"parent\":\"" + parent + "\",\"textures\":{" + textures + "}" + (moved ? "," + display(e, handheld) : "") + "}");
        write(assets.resolve("minecraft/items/" + id + ".json"),
                "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"itemlook:item/" + id + "\"}}");
    }

    private static String transform(ItemCatalog.Entry e, String rot, double x, double y, double z, double scale) {
        double k = scale * ItemLook.get(e.key("size"), 100) / 100.0;
        return String.format(Locale.ROOT, "{\"rotation\":[%s],\"translation\":[%.3f,%.3f,%.3f],\"scale\":[%.3f,%.3f,%.3f]}", rot,
                x + ItemLook.get(e.key("x"), 0) / 12.5, y + ItemLook.get(e.key("y"), 0) / 12.5,
                z + ItemLook.get(e.key("z"), 0) / 12.5, k, k, k);
    }

    private static String display(ItemCatalog.Entry e, boolean handheld) {
        double y = handheld ? 4 : 3, z = handheld ? .5 : 1, s = handheld ? .85 : .55;
        return "\"display\":{\"thirdperson_righthand\":" + transform(e, handheld ? "0,-90,55" : "0,0,0", 0, y, z, s)
                + ",\"thirdperson_lefthand\":" + transform(e, handheld ? "0,90,-55" : "0,0,0", 0, y, z, s)
                + ",\"firstperson_righthand\":" + transform(e, "0,-90,25", 1.13, 3.2, 1.13, .68)
                + ",\"firstperson_lefthand\":" + transform(e, "0,90,-25", 1.13, 3.2, 1.13, .68) + "}";
    }

    private static void sounds(Path assets) throws IOException {
        var events = new ArrayList<String>();
        Path dir = assets.resolve("itemlook/sounds");
        Files.createDirectories(dir);
        for (int i = 0; i < Sounds.IDS.length; i++) {
            String id = Sounds.IDS[i];
            int mode = Sounds.mode(i);
            if (mode == Sounds.OFF) continue;
            Path own = mode == Sounds.FILE ? ImageLibrary.sound(ItemLook.getString("sound." + id + ".file", "")) : null;
            var names = new ArrayList<String>();
            if (own != null) {
                Files.copy(own, dir.resolve(id + ".ogg"));
                names.add("\"itemlook:" + id + "\"");
            } else {
                // built-in clips; a missing own file falls back to them too
                for (String clip : Sounds.BUILT_IN[i]) {
                    try (var in = ItemLook.res(clip + ".ogg")) { Files.copy(in, dir.resolve(clip + ".ogg"), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
                    names.add("\"itemlook:" + clip + "\"");
                }
            }
            if (names.isEmpty()) continue;
            events.add("\"" + id + "\":{\"sounds\":[" + String.join(",", names) + "]}");
            if (i == Sounds.TOTEM) write(assets.resolve("minecraft/sounds.json"),
                    "{\"item.totem.use\":{\"replace\":true,\"sounds\":[" + String.join(",", names) + "]}}");
        }
        try (var in = ItemLook.res("health_alert.ogg")) { Files.copy(in, dir.resolve("health_alert.ogg")); }
        events.add("\"health_alert\":{\"sounds\":[\"itemlook:health_alert\"]}");
        write(assets.resolve("itemlook/sounds.json"), "{" + String.join(",", events) + "}");
    }

    private static void write(Path f, String text) throws IOException {
        Files.createDirectories(f.getParent());
        Files.writeString(f, text);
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
}
