package ru.bowcart.mixin;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.bowcart.BowCartClient;

@Mixin(MultiPlayerGameMode.class)
public class MultiPlayerGameModeMixin {
    /** Пока мод натягивает лук, игра не должна отпускать его из-за ненажатой кнопки использования. */
    @Inject(method = "releaseUsingItem", at = @At("HEAD"), cancellable = true)
    private void bowcart$keepDrawing(Player player, CallbackInfo ci) {
        if (BowCartClient.isDrawing()) ci.cancel();
    }
}
