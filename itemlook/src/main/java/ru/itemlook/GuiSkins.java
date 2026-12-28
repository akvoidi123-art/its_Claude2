package ru.itemlook;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import ru.itemlook.mixin.ContainerScreenAccessor;

/** Blends user artwork into the vanilla container background before slots and widgets render. */
public final class GuiSkins {
    public static final String[] IDS = {"inventory","crafting","chest","furnace","blast_furnace","smoker","anvil","smithing","enchanting","brewing","hopper","dispenser","beacon","villager","horse","shulker","cartography","grindstone","loom","stonecutter","crafter"};
    public static final String[] LABELS = {"Инвентарь","Верстак","Сундук","Печь","Плавильная печь","Коптильня","Наковальня","Кузнечный стол","Чары","Зельеварка","Воронка","Раздатчик","Маяк","Торговля","Лошадь","Шалкер","Картографический стол","Точило","Ткацкий станок","Камнерез","Автокрафтер"};
    private static final Map<String, DynamicTexture> TEXTURES = new ConcurrentHashMap<>();
    private GuiSkins() {}

    public static Path path(String id) { return ItemLook.dir().resolve("gui_" + id + ".png"); }
    public static boolean hasImage(String id) { return Files.isRegularFile(path(id)); }

    public static void reload(String id) {
        DynamicTexture old = TEXTURES.remove(id);
        if (old != null) old.close();
        if (!hasImage(id)) return;
        try (var in = Files.newInputStream(path(id))) {
            NativeImage image = NativeImage.read(in);
            DynamicTexture texture = new DynamicTexture(() -> "Plushki GUI " + id, image);
            Identifier textureId = textureId(id);
            MinecraftAccess.textureManager().register(textureId, texture);
            TEXTURES.put(id, texture);
        } catch (IOException e) { e.printStackTrace(); }
    }

    private static Identifier textureId(String id) { return Identifier.fromNamespaceAndPath("itemlook", "gui/" + id); }

    private static DynamicTexture texture(String id) {
        DynamicTexture t = TEXTURES.get(id);
        if (t == null && hasImage(id)) { reload(id); t = TEXTURES.get(id); }
        return t;
    }

    public static void preview(GuiGraphics g, String id, int x, int y, int w, int h) {
        DynamicTexture t = texture(id);
        if (t == null) return;
        int sw=t.getPixels().getWidth(), sh=t.getPixels().getHeight();
        float k=Math.min(w/(float)sw,h/(float)sh);
        int dw=Math.max(1,(int)(sw*k)), dh=Math.max(1,(int)(sh*k));
        g.blit(RenderPipelines.GUI_TEXTURED,textureId(id),x+(w-dw)/2,y+(h-dh)/2,0f,0f,dw,dh,sw,sh,sw,sh,0xFFFFFFFF);
    }

    public static void render(AbstractContainerScreen<?> screen, GuiGraphics g) {
        String simple=screen.getClass().getSimpleName();
        String id=screenId(simple);
        if (id == null || !hasImage(id)) return;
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

    private static String screenId(String name) {
        return switch (name) {
            case "InventoryScreen" -> "inventory";
            case "CraftingScreen" -> "crafting";
            case "GenericContainerScreen" -> "chest";
            case "FurnaceScreen" -> "furnace";
            case "BlastFurnaceScreen" -> "blast_furnace";
            case "SmokerScreen" -> "smoker";
            case "AnvilScreen" -> "anvil";
            case "SmithingScreen" -> "smithing";
            case "EnchantmentScreen" -> "enchanting";
            case "BrewingStandScreen" -> "brewing";
            case "HopperScreen" -> "hopper";
            case "DispenserScreen" -> "dispenser";
            case "BeaconScreen" -> "beacon";
            case "MerchantScreen" -> "villager";
            case "HorseInventoryScreen" -> "horse";
            case "ShulkerBoxScreen" -> "shulker";
            case "CartographyTableScreen" -> "cartography";
            case "GrindstoneScreen" -> "grindstone";
            case "LoomScreen" -> "loom";
            case "StonecutterScreen" -> "stonecutter";
            case "CrafterScreen" -> "crafter";
            default -> null;
        };
    }

    public static boolean applyToAll(String source, boolean onlyMissing) {
        if (!hasImage(source)) return false;
        try {
            int[] defaults={58,100,0,0};
            String[] keys={"opacity","scale","x","y"};
            for (String id:IDS) {
                if (onlyMissing && hasImage(id)) continue;
                if (!source.equals(id)) Files.copy(path(source),path(id),StandardCopyOption.REPLACE_EXISTING);
                for (int i=0;i<keys.length;i++)
                    ItemLook.set("gui."+keys[i]+"."+id,ItemLook.get("gui."+keys[i]+"."+source,defaults[i]));
                reload(id);
            }
            ItemLook.dirty=true;
            return true;
        } catch (IOException e) { e.printStackTrace(); return false; }
    }

    private static final class MinecraftAccess {
        static net.minecraft.client.renderer.texture.TextureManager textureManager() {
            return net.minecraft.client.Minecraft.getInstance().getTextureManager();
        }
    }
}
