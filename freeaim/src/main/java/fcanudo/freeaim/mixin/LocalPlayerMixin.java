package fcanudo.freeaim.mixin;

import fcanudo.freeaim.FreeAim;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;

@Mixin(LocalPlayer.class)
public class LocalPlayerMixin {
    @Inject(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At("HEAD"), cancellable = true)
    private static void freeaim$pick(Entity viewer, double blockRange, double entityRange, float partialTick, CallbackInfoReturnable<HitResult> cir) {
        cir.setReturnValue(FreeAim.pick(viewer, blockRange, entityRange, partialTick));
    }
}
