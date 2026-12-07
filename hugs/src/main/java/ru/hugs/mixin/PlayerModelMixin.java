package ru.hugs.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.hugs.Anim;
import ru.hugs.Poses;

@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
    private void hugs$pose(AvatarRenderState state, CallbackInfo ci) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        Entity e = level.getEntity(state.id);
        if (e == null) return;
        Anim a = Anim.of(e.getUUID());
        if (a != null) Poses.apply((PlayerModel) (Object) this, a);
    }
}
