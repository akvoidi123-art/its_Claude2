package ru.itemlook.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.itemlook.Players;

@Mixin(LevelRenderer.class)
public class GizmoMixin {
    @Inject(method = "finalizeGizmoCollection", at = @At("HEAD"))
    private void itemlook$players(CallbackInfo ci) {
        try (var collector = ((LevelRenderer) (Object) this).collectPerFrameGizmos()) {
            Players.draw();
        }
    }
}
