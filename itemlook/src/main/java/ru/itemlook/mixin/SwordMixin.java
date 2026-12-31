package ru.itemlook.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.itemlook.ItemLook;

/** How the sword is held and how it strikes, in first person. */
@Mixin(ItemInHandRenderer.class)
public class SwordMixin {
    private static boolean itemlook$sword(HumanoidArm arm) {
        var player = Minecraft.getInstance().player;
        return player != null && arm == player.getMainArm() && player.getMainHandItem().is(ItemTags.SWORDS);
    }

    private static void itemlook$tilt(PoseStack pose, HumanoidArm arm) {
        int tilt = ItemLook.get("sword.tilt", 0);
        if (tilt != 0) pose.mulPose(Axis.ZP.rotationDegrees(arm == HumanoidArm.RIGHT ? tilt : -tilt));
    }

    @Inject(method = "swingArm", at = @At("HEAD"), cancellable = true)
    private void itemlook$swing(float progress, PoseStack pose, int side, HumanoidArm arm, CallbackInfo ci) {
        int mode = ItemLook.get("sword.swing", 0);
        if (mode == 0 || !itemlook$sword(arm)) return;
        float s = Mth.sin(Mth.sqrt(progress) * (float) Math.PI);
        if (mode == 1) pose.translate(0, 0, -.55f * s);                              // straight thrust
        else if (mode == 2) pose.mulPose(Axis.XP.rotationDegrees(-75 * s));          // chop down
        else if (mode == 3) pose.mulPose(Axis.YP.rotationDegrees((arm == HumanoidArm.RIGHT ? 70 : -70) * s));
        itemlook$tilt(pose, arm);
        ci.cancel();
    }

    @Inject(method = "swingArm", at = @At("TAIL"))
    private void itemlook$held(float progress, PoseStack pose, int side, HumanoidArm arm, CallbackInfo ci) {
        if (itemlook$sword(arm)) itemlook$tilt(pose, arm);
    }

    /** with an own strike the sword does not dip while the attack recharges */
    @ModifyVariable(method = "applyItemArmTransform", at = @At("HEAD"), argsOnly = true)
    private float itemlook$noDip(float equip, PoseStack pose, HumanoidArm arm) {
        return ItemLook.get("sword.swing", 0) != 0 && itemlook$sword(arm) ? 0 : equip;
    }
}
