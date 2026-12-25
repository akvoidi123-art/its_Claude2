package fcanudo.freeaim;

import net.minecraft.client.Minecraft;

final class Compat {
    static float fov(Minecraft mc, float partialTick) {
        return mc.gameRenderer.getMainCamera().getFov();
    }
}
