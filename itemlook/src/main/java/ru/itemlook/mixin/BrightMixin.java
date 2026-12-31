package ru.itemlook.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import ru.itemlook.World;

/** Raises the brightness only while the light map is made; the saved video setting stays as it was. */
@Mixin(LightTexture.class)
public class BrightMixin {
    @Redirect(method = "updateLightTexture", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;"))
    private Object itemlook$gamma(OptionInstance<?> option) {
        if (option == Minecraft.getInstance().options.gamma()) {
            Double boosted = World.gamma();
            if (boosted != null) return boosted;
        }
        return option.get();
    }
}
