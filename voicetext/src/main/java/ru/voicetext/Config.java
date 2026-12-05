package ru.voicetext;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/** Mod settings, stored as JSON in the config folder. */
public final class Config {
    public enum FontChoice { NUNITO, COMFORTAA, MINECRAFT }
    public enum EngineChoice { WHISPER, VOSK }
    public enum WhisperModelChoice {
        BASE("ggml-base-q5_1.bin", 60), SMALL("ggml-small-q5_1.bin", 190);
        public final String file; public final int mb;
        WhisperModelChoice(String f, int mb) { this.file = f; this.mb = mb; }
    }
    public enum EffectChoice { SCATTER, FALL, FADE, DISSOLVE, RANDOM }
    public enum ColorChoice {
        WHITE(0xFFFFFF), YELLOW(0xFFE45C), CYAN(0x7CF0FF), LIME(0x9BFF7A), PINK(0xFF9EE0);
        public final int rgb;
        ColorChoice(int rgb) { this.rgb = rgb; }
    }

    public boolean enabled = true;
    /** recognise speech of other players (needs Simple Voice Chat) */
    public boolean recognize = true;
    /** AI assistant: ask a question by voice, the answer floats in the world */
    public boolean aiEnabled = true;
    public String aiEndpoint = "https://text.pollinations.ai/openai";
    public String aiModel = "openai";
    public String aiKey = "";
    public ColorChoice aiColor = ColorChoice.LIME;
    public EngineChoice engine = EngineChoice.WHISPER;
    public WhisperModelChoice whisperModel = WhisperModelChoice.SMALL;
    /** language code for Whisper ("ru", "en", ... or "auto") */
    public String whisperLang = "ru";
    public boolean showNames = true;
    /** how strongly quiet voices are lifted before recognition (1 = normal, more = louder) */
    public float voiceBoost = 2.0f;
    /** also show what you say yourself */
    public boolean showSelf = false;
    /** only players closer than this (blocks) are recognised */
    public float hearRadius = 40f;
    public FontChoice font = FontChoice.NUNITO;
    public EffectChoice effect = EffectChoice.RANDOM;
    public ColorChoice color = ColorChoice.WHITE;
    public boolean shadow = true;
    public boolean seeThrough = false;
    /** letter size multiplier */
    public float size = 1.0f;
    /** how long a subtitle stays fully visible, seconds */
    public float lifetime = 4.0f;
    /** how long the disappearing effect lasts, seconds */
    public float fade = 1.6f;
    /** at most this many subtitles at once */
    public int maxActive = 8;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Config instance = new Config();

    public static Config get() { return instance; }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("voicetext.json");
    }

    public static void load() {
        try {
            Path f = file();
            if (Files.exists(f)) {
                Config c = GSON.fromJson(Files.readString(f), Config.class);
                if (c != null) instance = c;
            }
        } catch (Exception e) {
            System.err.println("[voicetext] cannot read config: " + e);
        }
        instance.sanitize();
    }

    public static void save() {
        try {
            instance.sanitize();
            Files.writeString(file(), GSON.toJson(instance));
        } catch (Exception e) {
            System.err.println("[voicetext] cannot write config: " + e);
        }
    }

    private void sanitize() {
        if (engine == null) engine = EngineChoice.WHISPER;
        if (whisperModel == null) whisperModel = WhisperModelChoice.SMALL;
        if (whisperLang == null || whisperLang.isBlank()) whisperLang = "ru";
        if (aiEndpoint == null || aiEndpoint.isBlank()
                || (aiEndpoint.contains("openrouter.ai") && (aiKey == null || aiKey.isBlank()))) {   // old default: needs a key, switch to the free one
            aiEndpoint = "https://text.pollinations.ai/openai";
            aiModel = "openai";
        }
        if (aiModel == null) aiModel = "";
        if (aiKey == null) aiKey = "";
        if (aiColor == null) aiColor = ColorChoice.LIME;
        if (font == null) font = FontChoice.NUNITO;
        if (effect == null) effect = EffectChoice.RANDOM;
        if (color == null) color = ColorChoice.WHITE;
        size = Math.max(0.4f, Math.min(3.0f, size));
        lifetime = Math.max(1.0f, Math.min(20.0f, lifetime));
        fade = Math.max(0.5f, Math.min(5.0f, fade));
        maxActive = Math.max(1, Math.min(20, maxActive));
        hearRadius = Math.max(5f, Math.min(128f, hearRadius));
        voiceBoost = Math.max(1f, Math.min(5f, voiceBoost));
    }
}
