package ru.akvrec.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.akvrec.Rec;

/** the finished frame (world + GUI) is in the main target right before the buffers are swapped */
@Mixin(value = RenderSystem.class, remap = true)
public class RenderSystemMixin {
    @Inject(method = "flipFrame", at = @At("HEAD"))
    private static void akvrec$frame(CallbackInfo ci) { Rec.frame(); }
}
