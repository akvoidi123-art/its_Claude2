package ru.liquidmusic;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientVoicechatConnectionEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MergeClientSoundEvent;

/** Simple Voice Chat entry point (found through the "voicechat" entrypoint): mixes the music into the microphone stream. */
public final class VoiceBridge implements VoicechatPlugin {

    @Override
    public String getPluginId() { return "liquid_music"; }

    @Override
    public void registerEvents(EventRegistration reg) {
        reg.registerEvent(MergeClientSoundEvent.class, this::onMerge);
        reg.registerEvent(ClientVoicechatConnectionEvent.class, e -> VoiceKeys.connected = e.isConnected());
    }

    private void onMerge(MergeClientSoundEvent e) {
        try {
            VoiceKeys.connected = true;
            short[] frame = AudioEngine.I.pollVoice();
            if (frame != null) e.mergeAudio(frame);
        } catch (Throwable t) {
            VoiceKeys.lastError = String.valueOf(t);
        }
    }
}
