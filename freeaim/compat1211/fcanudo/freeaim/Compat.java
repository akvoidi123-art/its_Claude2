package fcanudo.freeaim;

import fcanudo.freeaim.mixin.GameRendererAccessor;
import net.minecraft.client.Minecraft;

final class Compat {
    static float fov(Minecraft mc, float partialTick) {
        return ((GameRendererAccessor) mc.gameRenderer).freeaim$getFov(mc.gameRenderer.getMainCamera(), partialTick, true);
    }
}
