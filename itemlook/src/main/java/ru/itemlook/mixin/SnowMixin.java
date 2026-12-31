package ru.itemlook.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.itemlook.ItemLook;

@Mixin(Biome.class)
public class SnowMixin {
    @Inject(method = "getPrecipitationAt", at = @At("HEAD"), cancellable = true)
    private void itemlook$snow(BlockPos pos, int seaLevel, CallbackInfoReturnable<Biome.Precipitation> cir) {
        // only what this client draws; the single player server keeps the real weather
        var mc = Minecraft.getInstance();
        if (mc != null && mc.isSameThread() && ItemLook.get("world.weather", 0) == 4) cir.setReturnValue(Biome.Precipitation.SNOW);
    }
}
