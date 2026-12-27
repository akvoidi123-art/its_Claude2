package ru.itemlook.mixin;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.itemlook.Combat;

/** the server tells the client who hurt whom: that is how a confirmed arrow or mace hit is seen */
@Mixin(LivingEntity.class)
public class DamageMixin {
    @Inject(method = "handleDamageEvent", at = @At("HEAD"))
    private void itemlook$onDamage(DamageSource source, CallbackInfo ci) {
        Combat.damaged((LivingEntity) (Object) this, source);
    }
}
