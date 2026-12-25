package fcanudo.freeaim.mixin;

import fcanudo.freeaim.FreeAim;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

@Mixin(FishingHook.class)
public class FishingHookMixin {
    @Inject(method = "<init>(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;II)V", at = @At("TAIL"))
    private void freeaim$cast(Player player, Level level, int luck, int lure, CallbackInfo ci) {
        if (!FreeAim.isLocal(player)) return;
        FishingHook self = (FishingHook) (Object) this;
        double speed = self.getDeltaMovement().length();
        Vec3 velocity = FreeAim.aim(player).scale(speed);
        self.setDeltaMovement(velocity);
        self.setYRot((float) Math.toDegrees(Math.atan2(velocity.x, velocity.z)));
        self.setXRot((float) Math.toDegrees(Math.atan2(velocity.y, velocity.horizontalDistance())));
        self.yRotO = self.getYRot();
        self.xRotO = self.getXRot();
    }
}
