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
                    byte[] cover = ownCover(t.id);
                    if (cover == null) cover = Id3.cover(t.path);
                    if (cover != null) t.pendingCover = Covers.prepare(cover);
                    t.coverLoaded = true;
                }
            } catch (IOException e) {
                LiquidMusic.LOG.warn("Could not scan the music folder", e);
            }
        });
    }

    private static Path coverFile(String id) { return dir().resolve("covers").resolve(id + ".img"); }

    private static byte[] ownCover(String id) {
        try {
            Path p = coverFile(id);
            return Files.exists(p) ? Files.readAllBytes(p) : null;
        } catch (IOException e) {
            return null;
        }
    }

    /** copies a dropped MP3 into the folder, never over another file; returns its id */
    static String add(Path from) throws IOException {
        Files.createDirectories(dir());
        String name = from.getFileName().toString();
        Path to = dir().resolve(name);
        if (Files.exists(to) && Files.isSameFile(from, to)) return name;
        String base = name.substring(0, name.length() - 4), ext = name.substring(name.length() - 4);
        for (int n = 2; Files.exists(to); n++) {
            if (Files.size(to) == Files.size(from) && Files.mismatch(to, from) == -1) return to.getFileName().toString();
            to = dir().resolve(base + " (" + n + ")" + ext);
        }
        Files.copy(from, to);
        return to.getFileName().toString();
    }

    /** gives a track its own picture (render thread); false if it could not be read */
    static boolean setCover(Track t, Path picture) throws IOException {
        if (Files.size(picture) > 15_000_000L) return false;
        byte[] data = Files.readAllBytes(picture);
        NativeImage img = Covers.prepare(data);
        if (img == null) return false;
        Files.createDirectories(coverFile(t.id).getParent());
        Files.write(coverFile(t.id), data);
        Identifier old = t.coverTex;
        t.pendingCover = img;
        t.coverLoaded = true;
        t.coverTex = null;
        if (old != null && !old.equals(DEFAULT_COVER)) Minecraft.getInstance().getTextureManager().release(old);
        return true;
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
