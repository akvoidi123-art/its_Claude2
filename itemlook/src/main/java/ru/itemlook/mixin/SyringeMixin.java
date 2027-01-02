package ru.itemlook.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.itemlook.Syringe;

/** a chosen potion is shown as a syringe in both hands */
@Mixin(ItemInHandRenderer.class)
public class SyringeMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void itemlook$syringe(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand,
                                  float swing, ItemStack stack, float equip, PoseStack pose,
                                  SubmitNodeCollector out, int light, CallbackInfo ci) {
        if (Syringe.render(player, partial, hand, stack, pose, out, light)) ci.cancel();
    }
}
