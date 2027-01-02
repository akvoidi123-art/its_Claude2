package ru.itemlook;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.Items;

/** bow, crossbow and mace events: shot, confirmed hit, kill */
public final class Combat {
    private Combat() { }

    private static final class Victim {
        final LivingEntity who;
        int age;
        boolean announced;
        Victim(LivingEntity who) { this.who = who; }
    }
    private static final Map<Integer, Victim> VICTIMS = new HashMap<>();
    private static long lastShot = -1;

    /** our own arrow appeared in the world; three arrows of one multishot count as one shot */
    static void spawned(Entity e) {
        var mc = Minecraft.getInstance();
        var p = mc.player;
        if (p == null || mc.level == null || !(e instanceof AbstractArrow arrow) || e instanceof ThrownTrident) return;
        if (arrow.getOwner() != p || arrow.tickCount > 1 || e.distanceToSqr(p) > 36) return;
        if (!p.isHolding(Items.BOW) && !p.isHolding(Items.CROSSBOW)) return;
        long now = mc.level.getGameTime();
        if (now == lastShot) return;
        lastShot = now;
        ItemLook.play(Sounds.SHOT);
    }

    public static void damaged(LivingEntity victim, DamageSource source) {
        var mc = Minecraft.getInstance();
        var p = mc.player;
        if (p == null || !victim.level().isClientSide()) return;
        if (victim == p) { Vstavai.hurt(); return; }
        if (source.getEntity() == p) Players.hit(victim);
        if (source.getEntity() == p && source.is(DamageTypes.ARROW)) {
            VICTIMS.put(victim.getId(), new Victim(victim));
        } else {
            VICTIMS.remove(victim.getId());        // somebody or something else hurt it since our arrow
            if (source.getEntity() == p && source.getDirectEntity() == p && p.getMainHandItem().is(Items.MACE)) ItemLook.play(Sounds.MACE);
        }
    }

    /** a kill is announced instead of the hit, so the hit waits two ticks to see whether the target dies */
    static void tick() {
        for (var it = VICTIMS.values().iterator(); it.hasNext(); ) {
            Victim v = it.next();
            v.age++;
            if (v.who.isDeadOrDying()) {
                ItemLook.play(Sounds.KILL);
                it.remove();
                continue;
            }
            if (v.age >= 2 && !v.announced) {
                v.announced = true;
                ItemLook.play(Sounds.HIT);
            }
            if (v.age > 100 || v.who.isRemoved()) it.remove();
        }
    }

    static void clear() { VICTIMS.clear(); lastShot = -1; }
}
