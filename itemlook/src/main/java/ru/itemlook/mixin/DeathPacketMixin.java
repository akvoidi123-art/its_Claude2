package ru.itemlook.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.itemlook.Vstavai;

/** a server may respawn the player before the next tick, so the death is taken from its packets */
@Mixin(ClientPacketListener.class)
public class DeathPacketMixin {
    @Inject(method = "handleSetHealth", at = @At("TAIL"))
    private void itemlook$health(ClientboundSetHealthPacket packet, CallbackInfo ci) {
        if (packet.getHealth() <= 0) Vstavai.die();
    }

    @Inject(method = "handlePlayerCombatKill", at = @At("TAIL"))
    private void itemlook$killed(ClientboundPlayerCombatKillPacket packet, CallbackInfo ci) {
        var player = Minecraft.getInstance().player;
        if (player != null && packet.playerId() == player.getId()) Vstavai.die();
    }
}
