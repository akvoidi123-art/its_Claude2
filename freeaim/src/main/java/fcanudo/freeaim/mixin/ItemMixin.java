package fcanudo.freeaim.mixin;

import fcanudo.freeaim.FreeAim;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

/** Buckets, boats, spawn eggs and other items that do their own raycast. */
@Mixin(Item.class)
public class ItemMixin {
    @Inject(method = "getPlayerPOVHitResult", at = @At("HEAD"), cancellable = true)
    private static void freeaim$raycast(Level level, Player player, ClipContext.Fluid fluid, CallbackInfoReturnable<BlockHitResult> cir) {
        if (!FreeAim.isLocal(player)) return;
        cir.setReturnValue(FreeAim.blockHit(Minecraft.getInstance().getCameraEntity(), player.blockInteractionRange(), 0f, fluid));
    }
}
