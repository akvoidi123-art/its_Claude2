package fcanudo.freeaim.mixin;

import fcanudo.freeaim.FreeAim;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.phys.Vec3;

@Mixin(CrossbowItem.class)
public class CrossbowItemMixin {
    @Shadow private static float getShotPitch(RandomSource random, int index) { throw new AssertionError(); }

    @Inject(method = "shootProjectile", at = @At("HEAD"), cancellable = true)
    private void freeaim$shoot(LivingEntity shooter, Projectile projectile, int index, float power, float uncertainty, float angle, LivingEntity target, CallbackInfo ci) {
        if (target != null || !(shooter instanceof Player player) || !FreeAim.isLocal(player)) return;
        Vec3 dir = FreeAim.aim(player);
        // multishot side arrows
        if (angle != 0) {
            Vec3 up = shooter.getUpVector(1f);
            var rotation = new org.joml.Quaternionf().setAngleAxis(Math.toRadians(angle), up.x, up.y, up.z);
            var v = dir.toVector3f().rotate(rotation);
            dir = new Vec3(v.x(), v.y(), v.z());
        }
        projectile.shoot(dir.x, dir.y, dir.z, power, uncertainty);
        shooter.level().playSound(null, shooter.getX(), shooter.getY(), shooter.getZ(), SoundEvents.CROSSBOW_SHOOT,
                shooter.getSoundSource(), 1f, getShotPitch(shooter.getRandom(), index));
        ci.cancel();
    }
}
