package ru.voicetext;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;

/** Entry point that Simple Voice Chat finds through the "voicechat" entrypoint. */
public final class VoiceTextPlugin implements VoicechatPlugin {

    @Override
    public String getPluginId() { return "voicetext"; }

    @Override
    public void registerEvents(EventRegistration reg) {
        // Simple Voice Chat dispatches received audio by its concrete kind, so each kind is registered on its own
        reg.registerEvent(ClientReceiveSoundEvent.EntitySound.class, this::onReceive);
        reg.registerEvent(ClientReceiveSoundEvent.LocationalSound.class, this::onReceive);
        reg.registerEvent(ClientReceiveSoundEvent.StaticSound.class, this::onReceive);
        reg.registerEvent(ClientSoundEvent.class, this::onOwnVoice);
    }

    static final java.util.concurrent.atomic.AtomicInteger EVENTS = new java.util.concurrent.atomic.AtomicInteger(), FAR = new java.util.concurrent.atomic.AtomicInteger();
    static volatile String lastKind = "нет", lastErr = "нет";

    private void onReceive(ClientReceiveSoundEvent e) {
        try {
            handle(e);
        } catch (Throwable t) {
            lastErr = String.valueOf(t);
        }
    }

    private void handle(ClientReceiveSoundEvent e) {
        EVENTS.incrementAndGet();
        lastKind = e.getClass().getSimpleName();
        Config cfg = Config.get();
        if (!cfg.enabled || !cfg.recognize) return;
        UUID id = e.getId();
        if (e instanceof ClientReceiveSoundEvent.EntitySound es && es.getEntityId() != null) id = es.getEntityId();
        short[] audio = e.getRawAudio();
        if (audio == null || audio.length == 0) {          // end of the transmission
            Recognition.endSpeech(id);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        String name = null;
        var level = mc.level;
        if (level != null && mc.player != null) {
            Player p = level.getPlayerByUUID(id);
            if (p != null) {
                if (p.distanceTo(mc.player) > cfg.hearRadius) { FAR.incrementAndGet(); return; }
                name = p.getName().getString();
            }
        }
        Recognition.feed(id, name, audio, false);
    }

    private void onOwnVoice(ClientSoundEvent e) {
        AiAssistant.frame(e.getRawAudio());
        Config cfg = Config.get();
        if (!cfg.enabled || !cfg.recognize || !cfg.showSelf) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        Recognition.feed(mc.player.getUUID(), mc.player.getName().getString(), e.getRawAudio(), true);
    }
}
