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
    private static float itemlook$last;
    private static boolean itemlook$back;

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
        float k = ItemLook.get("sword.power", 100) / 100f;
        if (!itemlook$sword(arm) || (mode == 0 && k == 1f)) return;
        int dir = arm == HumanoidArm.RIGHT ? 1 : -1;
        float root = Mth.sqrt(progress);
        float s = Mth.sin(root * (float) Math.PI);
        if (progress < itemlook$last - .3f) itemlook$back = !itemlook$back;     // a new strike has begun
        itemlook$last = progress;
        if (mode == 0) {                          // the usual strike, made stronger or weaker
            float f = Mth.sin(progress * progress * (float) Math.PI);
            pose.translate(side * -.4f * s * k, .2f * Mth.sin(root * (float) Math.PI * 2) * k,
                    -.2f * Mth.sin(progress * (float) Math.PI) * k);
            pose.mulPose(Axis.YP.rotationDegrees(dir * (45 - 20 * f * k)));
            pose.mulPose(Axis.ZP.rotationDegrees(dir * -20 * s * k));
            pose.mulPose(Axis.XP.rotationDegrees(-80 * s * k));
            pose.mulPose(Axis.YP.rotationDegrees(dir * -45));
        } else if (mode == 1) pose.translate(0, 0, -.55f * s * k);                       // straight thrust
        else if (mode == 2) pose.mulPose(Axis.XP.rotationDegrees(-75 * s * k));          // chop down
        else if (mode == 3) pose.mulPose(Axis.YP.rotationDegrees(dir * 70 * s * k));     // sideways
        else if (mode == 5) {                                                             // circle
            float turn = progress * (float) Math.PI * 2;
            pose.translate(dir * -.3f * s * k * Mth.cos(turn), .3f * s * k * Mth.sin(turn), 0);
            pose.mulPose(Axis.ZP.rotationDegrees(dir * 60 * s * k * Mth.sin(turn)));
        } else if (mode == 6) {                                                           // cross cut
            int way = itemlook$back ? -dir : dir;
            pose.translate(dir * -.25f * s * k, 0, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(way * 55 * s * k));
            pose.mulPose(Axis.XP.rotationDegrees(-60 * s * k));
        } else if (mode == 7) {                                                           // uppercut
            pose.translate(0, .35f * s * k, -.15f * s * k);
            pose.mulPose(Axis.XP.rotationDegrees(70 * s * k));
        } else if (mode == 8) {                                                           // full spin
            pose.translate(0, .1f * s * k, -.2f * s * k);
            pose.mulPose(Axis.XP.rotationDegrees(-360 * progress));
        }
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
        return (ItemLook.get("sword.swing", 0) != 0 || ItemLook.get("sword.power", 100) != 100) && itemlook$sword(arm) ? 0 : equip;
    }
}
