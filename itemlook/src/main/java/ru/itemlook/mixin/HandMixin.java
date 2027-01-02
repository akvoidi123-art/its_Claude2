package ru.itemlook.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.itemlook.Hands;

@Mixin(ItemInHandRenderer.class)
public class HandMixin {
    @Inject(method = "renderItem", at = @At("HEAD"))
    private void itemlook$move(LivingEntity e, ItemStack stack, ItemDisplayContext ctx, PoseStack pose,
                               SubmitNodeCollector out, int light, CallbackInfo ci) {
        pose.pushPose();
        Hands.transform(ctx, pose);
    }

    @Inject(method = "renderItem", at = @At("RETURN"))
    private void itemlook$back(LivingEntity e, ItemStack stack, ItemDisplayContext ctx, PoseStack pose,
                               SubmitNodeCollector out, int light, CallbackInfo ci) {
        pose.popPose();
    }
}
