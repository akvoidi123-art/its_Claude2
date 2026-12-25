package fcanudo.freeaim.mixin;

import fcanudo.freeaim.FreeAim;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

@Mixin(Projectile.class)
public class ProjectileMixin {
    @Inject(method = "shootFromRotation", at = @At("HEAD"), cancellable = true)
    private void freeaim$shoot(Entity shooter, float xRot, float yRot, float roll, float power, float uncertainty, CallbackInfo ci) {
        if (!(shooter instanceof Player player) || !FreeAim.isLocal(player)) return;
        Vec3 dir = FreeAim.aim(player);
        // roll is the upward offset of splash potions and similar
        if (roll != 0) dir = dir.add(0, -Math.sin(Math.toRadians(roll)), 0).normalize();
        Projectile self = (Projectile) (Object) this;
        self.shoot(dir.x, dir.y, dir.z, power, uncertainty);
        Vec3 movement = shooter.getKnownMovement();
        self.setDeltaMovement(self.getDeltaMovement().add(movement.x, shooter.onGround() ? 0.0 : movement.y, movement.z));
        ci.cancel();
    }
}
