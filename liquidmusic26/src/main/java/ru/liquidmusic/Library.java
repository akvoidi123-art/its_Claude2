package ru.liquidmusic;

import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/** The MP3 files in <game dir>/liquid_music/. */
public final class Library {
    public static final Identifier DEFAULT_COVER = Identifier.fromNamespaceAndPath("liquid_music", "textures/gui/default_cover.png");

    private static volatile List<Track> tracks = List.of();
    private static final Map<String, Track> byId = new HashMap<>();
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "liquid_music-loader");
        t.setDaemon(true);
        return t;
    });
    private static int texCounter;

    private Library() { }

    public static Path dir() {
        return FabricLoader.getInstance().getGameDir().resolve("liquid_music");
    }

    public static List<Track> tracks() { return tracks; }

    public static Track byId(String id) { synchronized (byId) { return byId.get(id); } }

    /** rescans the folder; cheap, safe to call whenever the menu opens */
    public static void refresh() {
        POOL.execute(() -> {
            try {
                Files.createDirectories(dir());
                List<Path> files = new ArrayList<>();
                try (Stream<Path> s = Files.list(dir())) {
                    s.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mp3")).forEach(files::add);
                }
                files.sort((a, b) -> a.getFileName().toString().compareToIgnoreCase(b.getFileName().toString()));
                List<Track> list = new ArrayList<>();
                List<Track> fresh = new ArrayList<>();
                synchronized (byId) {
                    Map<String, Track> old = new HashMap<>(byId);
                    byId.clear();
                    for (Path p : files) {
                        String id = p.getFileName().toString();
                        Track t = old.get(id);
                        if (t == null) { t = new Track(p); fresh.add(t); }
                        byId.put(id, t);
                        list.add(t);
                    }
                }
                tracks = List.copyOf(list);
                for (Track t : fresh) {
                    t.durationMs = Mp3Reader.duration(t.path);
                    byte[] cover = Id3.cover(t.path);
                    if (cover != null) t.pendingCover = Covers.prepare(cover);
                    t.coverLoaded = true;
                }
            } catch (IOException e) {
                LiquidMusic.LOG.warn("Could not scan the music folder", e);
            }
        });
    }

    /** the texture to draw for a track; must be called on the render thread */
    public static Identifier cover(Track t) {
        if (t == null) return DEFAULT_COVER;
        Identifier id = t.coverTex;
        if (id != null) return id;
        NativeImage img = t.pendingCover;
        if (img != null) {
            t.pendingCover = null;
            try {
                Identifier tid = Identifier.fromNamespaceAndPath("liquid_music", "cover/c" + (texCounter++));
                Minecraft.getInstance().getTextureManager().register(tid, new DynamicTexture(() -> "liquid_music cover", img));
                t.coverTex = tid;
                return tid;
            } catch (Throwable e) {
                LiquidMusic.LOG.warn("Cover upload failed", e);
            }
        }
        if (t.coverLoaded) t.coverTex = DEFAULT_COVER;
        return DEFAULT_COVER;
    }
}
