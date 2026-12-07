package ru.hugs.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.hugs.Anim;
import ru.hugs.FirstPerson;

@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
    /** while our animation runs, the usual hands and items are replaced by the animated hands */
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void hugs$hands(AbstractClientPlayer player, float frameInterp, float xRot, InteractionHand hand, float attack,
                            ItemStack item, float inverseArmHeight, PoseStack ps, SubmitNodeCollector collector, int light,
                            CallbackInfo ci) {
        if (player != Minecraft.getInstance().player) return;
        Anim a = Anim.of(player.getUUID());
        if (a == null) return;
        if (hand == InteractionHand.MAIN_HAND) FirstPerson.render(a, player, ps, collector, light);
        ci.cancel();
    }
}
