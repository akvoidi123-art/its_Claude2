package ru.liquidmusic;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** All mod settings, stored in config/liquid_music.json. */
public final class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Config instance;

    // menu look
    public String side = "right";       // right, left, top, bottom: where the menu flies in from
    public float menuScale = 1.0f;
    public float opacity = 0.55f;
    public int accent = 0x7CC4FF;
    public boolean blur = false;
    public int revision = 0;
    public int theme = 0;               // glass, neon, dark, pink
    public boolean live = true;         // the colour spots of the background move
    public boolean beat = true;         // ... and swell with the bass
    public boolean guideSeen = false;   // the first-run tour was closed
    public float corner = 14f;
    public float animSpeed = 1.0f;
    public boolean grid = false;
    public String lang = "auto";        // auto, ru, en

    // audio
    public boolean local = true;
    public float localVolume = 0.8f;
    public boolean voice = true;
    public float voiceVolume = 0.7f;
    public float crossfade = 1.2f;
    public boolean shuffle = false;
    public int repeat = 0;              // 0 off, 1 all, 2 one

    public boolean duck = true;         // quieter music while somebody talks

    // "now playing" card on top of the game
    public boolean hud = true;
    public float hudCardSec = 4f;       // how long the full card stays before it crumples
    public float hudSquareSec = 15f;    // how long the small square stays; above 60 = until the track ends

    // Alt + digit -> track id
    public Map<String, String> hotkeys = new LinkedHashMap<>();

    // library
    public List<String> favorites = new ArrayList<>();
    public Map<String, List<String>> playlists = new LinkedHashMap<>();

    public static Config get() {
        if (instance == null) load();
        return instance;
    }

    public static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("liquid_music.json");
    }

    public static synchronized void load() {
        Config c = null;
        try {
            Path p = path();
            if (Files.exists(p)) c = GSON.fromJson(Files.readString(p, StandardCharsets.UTF_8), Config.class);
        } catch (Exception e) {
            LiquidMusic.LOG.warn("Could not read config, using defaults", e);
        }
        if (c == null) c = new Config();
        if (c.favorites == null) c.favorites = new ArrayList<>();
        if (c.playlists == null) c.playlists = new LinkedHashMap<>();
        if (c.hotkeys == null) c.hotkeys = new LinkedHashMap<>();
        c.menuScale = Math.max(0.5f, Math.min(1.8f, c.menuScale));
        c.opacity = Math.max(0.1f, Math.min(1f, c.opacity));
        if (c.revision < 3) { c.blur = false; c.revision = 3; }
        instance = c;
    }

    public static synchronized void save() {
        try {
            Path p = path();
            Files.createDirectories(p.getParent());
            Files.writeString(p, GSON.toJson(get()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LiquidMusic.LOG.warn("Could not save config", e);
        }
    }

    public boolean isFavorite(String id) { return favorites.contains(id); }

    public void toggleFavorite(String id) {
        if (!favorites.remove(id)) favorites.add(id);
        save();
    }
}
