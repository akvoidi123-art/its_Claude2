package ru.itemlook.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.SkyRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.itemlook.ItemLook;
import ru.itemlook.WorldColors;

@Mixin(SkyRenderer.class)
public class SkyMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void itemlook$sky(ClientLevel level, float partial, Camera camera, SkyRenderState state, CallbackInfo ci) {
        int choice = ItemLook.get("world.sky", 0);
        if (choice > 0 && choice < WorldColors.SKY.length) state.skyColor = 0xFF000000 | WorldColors.SKY[choice];
    }
}
