package ru.liquidmusic;

import net.minecraft.client.KeyMapping;

/**
 * Keeps the voice chat push-to-talk key held while music is playing, so the music is transmitted even in
 * push-to-talk mode. In voice-activation mode the key does nothing, so holding it is harmless.
 * Has no voice chat classes on purpose: it works (as a no-op) when Simple Voice Chat is absent.
 */
public final class VoiceKeys {
    static volatile boolean connected;
    static volatile String lastError = "";
    private static KeyMapping ptt;
    private static boolean held;

    private VoiceKeys() { }

    static void tick() {
        Config c = Config.get();
        boolean want = connected && c.voice && c.holdMic && AudioEngine.I.isPlaying();
        if (want) {
            if (ptt == null) ptt = KeyMapping.get("key.push_to_talk");
            if (ptt != null) {
                ptt.setDown(true);
                held = true;
            }
        } else if (held) {
            held = false;
            KeyMapping.setAll();                 // hand every key back to its real state
        }
    }
}
