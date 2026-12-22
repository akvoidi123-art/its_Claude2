package ru.liquidmusic;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MergeClientSoundEvent;

/** Simple Voice Chat entry point (found through the "voicechat" entrypoint): mixes the music into the microphone stream. */
public final class VoiceBridge implements VoicechatPlugin {

    @Override
    public String getPluginId() { return "liquid_music"; }

    @Override
    public void registerEvents(EventRegistration reg) {
        reg.registerEvent(MergeClientSoundEvent.class, this::onMerge);
        // for turning the music down while somebody talks
        reg.registerEvent(ClientSoundEvent.class, e -> AudioEngine.I.sending(e.getRawAudio()));
        reg.registerEvent(ClientReceiveSoundEvent.EntitySound.class, e -> AudioEngine.I.heard(e.getRawAudio()));
        reg.registerEvent(ClientReceiveSoundEvent.LocationalSound.class, e -> AudioEngine.I.heard(e.getRawAudio()));
        reg.registerEvent(ClientReceiveSoundEvent.StaticSound.class, e -> AudioEngine.I.heard(e.getRawAudio()));
    }

    private void onMerge(MergeClientSoundEvent e) {
        try {
            short[] frame = AudioEngine.I.pollVoice();
            if (frame != null) e.mergeAudio(frame);
        } catch (Throwable t) {
            LiquidMusic.LOG.warn("Could not mix music into voice chat", t);
        }
    }
}
