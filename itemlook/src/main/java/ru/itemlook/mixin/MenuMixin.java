package ru.itemlook.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.itemlook.MenuBackground;

@Mixin(Screen.class)
public class MenuMixin {
    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
    private void itemlook$background(GuiGraphics g, int mouseX, int mouseY, float partial, CallbackInfo ci) {
        if (Minecraft.getInstance().level == null && MenuBackground.draw((Screen) (Object) this, g)) ci.cancel();
    }

    @Inject(method = "renderPanorama", at = @At("HEAD"), cancellable = true)
    private void itemlook$panorama(GuiGraphics g, float partial, CallbackInfo ci) {
        if (MenuBackground.draw((Screen) (Object) this, g)) ci.cancel();
    }
}
