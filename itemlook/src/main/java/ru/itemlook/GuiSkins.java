package ru.itemlook;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.*;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import ru.itemlook.mixin.ContainerScreenAccessor;

/** Blends a library picture into the vanilla container background before slots and widgets render. */
public final class GuiSkins {
    public static final String[] IDS = {"inventory","crafting","chest","furnace","blast_furnace","smoker","anvil","smithing","enchanting","brewing","hopper","dispenser","beacon","villager","horse","shulker","cartography","grindstone","loom","stonecutter","crafter"};
    public static final String[] LABELS = {"Инвентарь","Верстак","Сундук","Печь","Плавильная печь","Коптильня","Наковальня","Кузнечный стол","Чары","Зельеварка","Воронка","Раздатчик","Маяк","Торговля","Лошадь","Шалкер","Картографический стол","Точило","Ткацкий станок","Камнерез","Автокрафтер"};
    private record Loaded(String file, DynamicTexture texture) { }
    private static final Map<String, Loaded> TEXTURES = new HashMap<>();
    private GuiSkins() {}

    private static Identifier textureId(String id) { return Identifier.fromNamespaceAndPath("itemlook", "gui/" + id); }

    /** NativeImage reads only PNG, so JPG and GIF (first frame) are converted here. */
    private static DynamicTexture texture(String id) {
        String file = ItemLook.getString("gui.image." + id, "");
        Loaded loaded = TEXTURES.get(id);
        if (loaded != null && loaded.file().equals(file)) return loaded.texture();
        if (loaded != null) Minecraft.getInstance().getTextureManager().release(textureId(id));
        TEXTURES.remove(id);
        Path path = ImageLibrary.image(file);
        DynamicTexture texture = null;
        if (path != null) {
            try {
                var frames = Art.readFrames(path);
                if (!frames.isEmpty()) {
                    BufferedImage img = javax.imageio.ImageIO.read(path.toFile());
                    if (img == null) img = frames.get(0);
                    NativeImage n = new NativeImage(img.getWidth(), img.getHeight(), false);
                    for (int y = 0; y < img.getHeight(); y++)
                        for (int x = 0; x < img.getWidth(); x++) n.setPixel(x, y, img.getRGB(x, y));
                    texture = new DynamicTexture(() -> "Plushki GUI " + id, n);
                    Minecraft.getInstance().getTextureManager().register(textureId(id), texture);
                }
            } catch (IOException | RuntimeException e) { e.printStackTrace(); }
        }
        TEXTURES.put(id, new Loaded(file, texture));
        return texture;
    }

    public static void render(AbstractContainerScreen<?> screen, GuiGraphics g) {
        String id=screenId(screen);
        if (id == null) return;
        DynamicTexture t=texture(id);
        if (t == null) return;
        ContainerScreenAccessor a=(ContainerScreenAccessor)screen;
        int left=a.itemlook$getLeftPos(), top=a.itemlook$getTopPos();
        int width=a.itemlook$getImageWidth(), height=a.itemlook$getImageHeight();
        int opacity=ItemLook.get("gui.opacity."+id,58);
        int size=ItemLook.get("gui.scale."+id,100);
        int dx=ItemLook.get("gui.x."+id,0), dy=ItemLook.get("gui.y."+id,0);
        int drawW=Math.max(1,width*size/100), drawH=Math.max(1,height*size/100);
        int x=left+(width-drawW)/2+dx, y=top+(height-drawH)/2+dy;
        int alpha=Math.max(0,Math.min(100,opacity))*255/100;
        int tint=(alpha<<24)|0xFFFFFF;
        int tw=t.getPixels().getWidth(), th=t.getPixels().getHeight();
        g.blit(RenderPipelines.GUI_TEXTURED,textureId(id),x,y,0f,0f,drawW,drawH,tw,th,tw,th,tint);
    }

    private static String screenId(AbstractContainerScreen<?> s) {
        // instanceof, because class names are obfuscated in the real game
        if (s instanceof InventoryScreen) return "inventory";
        if (s instanceof CraftingScreen) return "crafting";
        if (s instanceof ContainerScreen) return "chest";
        if (s instanceof FurnaceScreen) return "furnace";
        if (s instanceof BlastFurnaceScreen) return "blast_furnace";
        if (s instanceof SmokerScreen) return "smoker";
        if (s instanceof AnvilScreen) return "anvil";
        if (s instanceof SmithingScreen) return "smithing";
        if (s instanceof EnchantmentScreen) return "enchanting";
        if (s instanceof BrewingStandScreen) return "brewing";
        if (s instanceof HopperScreen) return "hopper";
        if (s instanceof DispenserScreen) return "dispenser";
        if (s instanceof BeaconScreen) return "beacon";
        if (s instanceof MerchantScreen) return "villager";
        if (s instanceof HorseInventoryScreen) return "horse";
        if (s instanceof ShulkerBoxScreen) return "shulker";
        if (s instanceof CartographyTableScreen) return "cartography";
        if (s instanceof GrindstoneScreen) return "grindstone";
        if (s instanceof LoomScreen) return "loom";
        if (s instanceof StonecutterScreen) return "stonecutter";
        if (s instanceof CrafterScreen) return "crafter";
        return null;
    }
}
