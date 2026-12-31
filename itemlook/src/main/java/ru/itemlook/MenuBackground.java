package ru.itemlook;

import com.mojang.blaze3d.platform.NativeImage;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Own pictures behind Minecraft's menus, made at the window's pixel size so they stay sharp. */
public final class MenuBackground {
    static final String[] KEYS = {"main", "multiplayer", "singleplayer", "create", "other"};
    static final String[] LABELS = {"Главное меню", "Сетевая игра", "Одиночная игра", "Создание мира", "Остальные меню"};
    private record Made(String source, int w, int h) {}
    private static final Map<String, Made> MADE = new HashMap<>();

    private MenuBackground() {}

    public static boolean draw(Screen screen, GuiGraphics g) {
        int i = screen instanceof TitleScreen ? 0 : screen instanceof JoinMultiplayerScreen ? 1
                : screen instanceof SelectWorldScreen ? 2 : screen instanceof CreateWorldScreen ? 3 : 4;
        String name = ItemLook.getString("menu.image." + KEYS[i], "");
        Path file = ImageLibrary.image(name);
        if (file == null) return false;
        var mc = Minecraft.getInstance();
        int w = Math.max(1, mc.getWindow().getWidth()), h = Math.max(1, mc.getWindow().getHeight());
        Identifier id = Identifier.fromNamespaceAndPath("itemlook", "menu_" + KEYS[i]);
        Made wanted = new Made(name, w, h);
        if (!wanted.equals(MADE.get(KEYS[i]))) {
            try {
                BufferedImage picture = ImageIO.read(file.toFile());
                if (picture == null) return false;
                BufferedImage fitted = GuiSkins.cover(picture, w, h);
                NativeImage image = new NativeImage(w, h, false);
                for (int y = 0; y < h; y++)
                    for (int x = 0; x < w; x++) image.setPixel(x, y, 0xFF000000 | fitted.getRGB(x, y));
                mc.getTextureManager().register(id, new DynamicTexture(() -> "Plushki menu", image));
                MADE.put(KEYS[i], wanted);
            } catch (java.io.IOException | RuntimeException e) {
                System.err.println("[Plushki Visuals] menu picture: " + e);
                return false;
            }
        }
        g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0f, 0f, screen.width, screen.height, w, h, w, h);
        return true;
    }
}
