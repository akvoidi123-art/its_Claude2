package fcanudo.freeaim.mixin;

import fcanudo.freeaim.FreeAim;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** The held item leans towards the crosshair. */
@Mixin(ItemInHandRenderer.class)
public class HandMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"))
    private void freeaim$push(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand, float swing,
                              ItemStack stack, float equip, PoseStack pose, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        int scale = Minecraft.getInstance().getWindow().getGuiScale();
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees((float) (-FreeAim.cursorX * scale / 16.0)));
        pose.mulPose(Axis.XP.rotationDegrees((float) (-FreeAim.cursorY * scale / 8.0)));
    }

    @Inject(method = "renderArmWithItem", at = @At("RETURN"))
    private void freeaim$pop(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand, float swing,
                             ItemStack stack, float equip, PoseStack pose, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        pose.popPose();
    }
}
