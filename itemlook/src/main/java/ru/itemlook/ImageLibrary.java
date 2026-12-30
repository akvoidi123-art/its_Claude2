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

    static boolean isImage(String name) {
        return name.toLowerCase(Locale.ROOT).matches(".*\\.(png|jpe?g|gif)$");
    }

    static void ensure() {
        try {
            Files.createDirectories(images());
            Files.createDirectories(sounds());
            Files.writeString(images().resolve("README.txt"), "Сюда клади картинки PNG, JPG и GIF. Они появятся в галерее мода.\n");
            Files.writeString(sounds().resolve("README.txt"), "Сюда клади звуки OGG (кодек Vorbis). Они появятся в галерее мода.\n");
        } catch (IOException e) { e.printStackTrace(); }
    }

    private static List<Path> list(Path dir, java.util.function.Predicate<Path> ok) {
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(Files::isRegularFile).filter(ok)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT))).toList();
        } catch (IOException e) { return List.of(); }
    }

    static List<Path> imageFiles() { return list(images(), p -> isImage(p.getFileName().toString())); }
    static List<Path> soundFiles() {
        return list(sounds(), p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".ogg") && ItemLook.isVorbis(p));
    }

    private static Path inside(Path dir, String name) {
        if (name == null || name.isBlank()) return null;
        Path p = dir.resolve(name).normalize();
        return dir.normalize().equals(p.getParent()) && Files.isRegularFile(p) ? p : null;
    }

    static Path image(String name) { return inside(images(), name); }
    static Path sound(String name) { return inside(sounds(), name); }

    /** copies a dropped or chosen file into the matching folder; returns false when it is not usable */
    static boolean add(Path source) {
        if (source == null || !Files.isRegularFile(source)) return false;
        String name = source.getFileName().toString();
        boolean sound = name.toLowerCase(Locale.ROOT).endsWith(".ogg") && ItemLook.isVorbis(source);
        if (!sound && !isImage(name)) return false;
        Path dir = sound ? sounds() : images();
        try {
            Files.createDirectories(dir);
            int dot = name.lastIndexOf('.');
            Path target = dir.resolve(name);
            for (int i = 2; Files.exists(target); i++) target = dir.resolve(name.substring(0, dot) + "_" + i + name.substring(dot));
            Files.copy(source, target);
            return true;
        } catch (IOException e) { return false; }
    }
}
