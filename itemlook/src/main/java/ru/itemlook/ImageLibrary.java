package ru.itemlook;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** The two user folders: config/itemlook/images (PNG, JPG, GIF) and config/itemlook/sounds (OGG). */
public final class ImageLibrary {
    private ImageLibrary() { }

    public static Path images() { return ItemLook.dir().resolve("images"); }
    public static Path sounds() { return ItemLook.dir().resolve("sounds"); }

    /** pictures are recognised by their first bytes, so a photo with a wrong or missing ending still counts */
    static boolean isImage(Path p) {
        try (var in = Files.newInputStream(p)) {
            byte[] h = in.readNBytes(8);
            if (h.length < 8) return false;
            return (h[0] == (byte) 0x89 && h[1] == 'P') || (h[0] == (byte) 0xFF && h[1] == (byte) 0xD8)
                    || (h[0] == 'G' && h[1] == 'I' && h[2] == 'F') || (h[0] == 'B' && h[1] == 'M');
        } catch (IOException e) { return false; }
    }

    /** files that look like media but cannot be shown (phone HEIC, WEBP, video, MP3) */
    static List<String> unsupported(boolean sound) {
        String bad = sound ? ".*\\.(mp3|wav|m4a|aac|opus|flac|mp4|ogg)$" : ".*\\.(heic|heif|webp|avif|tiff?|mp4|mov|svg|jpe?g|png|gif)$";
        return list(sound ? sounds() : images(), p -> p.getFileName().toString().toLowerCase(Locale.ROOT).matches(bad)
                && !(sound ? p.toString().toLowerCase(Locale.ROOT).endsWith(".ogg") && ItemLook.isVorbis(p) : isImage(p)))
                .stream().map(p -> p.getFileName().toString()).toList();
    }

    static void ensure() {
        try {
            Files.createDirectories(images());
            Files.createDirectories(sounds());
            Files.writeString(images().resolve("README.txt"), "Сюда клади картинки PNG, JPG и GIF. Они появятся в галерее мода.\n");
            Files.writeString(sounds().resolve("README.txt"), "Сюда клади звуки OGG (кодек Vorbis). Они появятся в галерее мода.\n");
        } catch (IOException e) { e.printStackTrace(); }
    }

    /** subfolders count too: people sort their photos */
    private static List<Path> list(Path dir, java.util.function.Predicate<Path> ok) {
        try (Stream<Path> files = Files.walk(dir, 3)) {
            return files.filter(Files::isRegularFile).filter(ok)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT))).toList();
        } catch (IOException e) { return List.of(); }
    }

    static List<Path> imageFiles() { return list(images(), ImageLibrary::isImage); }
    static List<Path> soundFiles() {
        return list(sounds(), p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".ogg") && ItemLook.isVorbis(p));
    }

    /** how a file is remembered in the settings: its path inside the folder */
    static String name(Path dir, Path file) { return dir.relativize(file).toString().replace('\\', '/'); }

    private static Path inside(Path dir, String name) {
        if (name == null || name.isBlank()) return null;
        Path p = dir.resolve(name).normalize();
        return p.startsWith(dir.normalize()) && Files.isRegularFile(p) ? p : null;
    }

    static Path image(String name) { return inside(images(), name); }
    static Path sound(String name) { return inside(sounds(), name); }

    /** copies a dropped or chosen file into the matching folder; returns false when it is not usable */
    static boolean add(Path source) {
        if (source == null || !Files.isRegularFile(source)) return false;
        String name = source.getFileName().toString();
        boolean sound = name.toLowerCase(Locale.ROOT).endsWith(".ogg") && ItemLook.isVorbis(source);
        if (!sound && !isImage(source)) return false;
        Path dir = sound ? sounds() : images();
        try {
            Files.createDirectories(dir);
            int dot = name.lastIndexOf('.');
            String stem = dot > 0 ? name.substring(0, dot) : name, end = dot > 0 ? name.substring(dot) : "";
            Path target = dir.resolve(name);
            for (int i = 2; Files.exists(target); i++) target = dir.resolve(stem + "_" + i + end);
            Files.copy(source, target);
            return true;
        } catch (IOException e) { return false; }
    }
}
