package ru.itemlook;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Shared user image library. All newly imported images live directly in images/,
 * independent of the item/category they are assigned to.
 */
public final class ImageLibrary {
    private static final List<String> IMAGE_EXTENSIONS = List.of(".png", ".jpg", ".jpeg", ".gif");

    private ImageLibrary() { }

    public static Path root() { return ItemLook.dir().resolve("images"); }
    public static Path soundsRoot() { return ItemLook.dir().resolve("sounds"); }

    /** Legacy category folders are retained so existing user files are never moved or lost. */
    public static Path folder(String category) { return root().resolve(category); }

    public static void ensure() {
        try {
            Files.createDirectories(root());
            Files.createDirectories(soundsRoot());
            Path soundsReadme = soundsRoot().resolve("README.txt");
            if (!Files.exists(soundsReadme)) {
                Files.writeString(soundsReadme,
                    "Plushki Visuals — библиотека звуков\\n\\n" +
                    "Помещай сюда звуковые файлы в формате OGG Vorbis:\\n" +
                    "config/itemlook/sounds/\\n\\n" +
                    "Добавить файл можно также кнопкой «Добавить OGG» в разделе «Звуки».\\n" +
                    "Поддерживается именно кодек Vorbis внутри контейнера OGG.\\n" +
                    "Переименование файлов после назначения может сбросить привязку.\\n" +
                    "Чтобы заменить звук, выбери другой файл в меню мода.\\n");
            }
            migrateLegacyFolder("swords");
            migrateLegacyFolder("totems");
            migrateLegacyFolder("gui");
            Path readme = root().resolve("README.txt");
            if (!Files.exists(readme)) {
                Files.writeString(readme,
                    "Plushki Visuals — общая библиотека изображений\n\n" +
                    "Клади PNG, JPG, JPEG или GIF прямо в эту папку: config/itemlook/images/\n" +
                    "Одна картинка может использоваться для разных предметов.\n" +
                    "Старые папки swords, totems и gui оставлены для совместимости.\n\n" +
                    "Анимированные изображения поддерживаются в формате GIF.\n" +
                    "Чтобы использовать MP4 как фон GUI или анимацию тотема, сначала\n" +
                    "конвертируй видео в GIF, затем положи GIF в эту папку. MP4 напрямую\n" +
                    "не поддерживается. Для плавной работы лучше уменьшить разрешение\n" +
                    "и длительность GIF; мод ограничивает загрузку 60 кадрами.\n\n" +
                    "Звуки для библиотеки помещай в config/itemlook/sounds/. Поддерживается только OGG Vorbis.\n" +
                    "MP3, Opus и MP4 не поддерживаются; файлы проверяются перед добавлением.\n");
            }
            migrate(ItemLook.custom(0), root().resolve("legacy_sword_current.png"));
            migrate(ItemLook.custom(1), root().resolve("legacy_totem_current.png"));
            for (String id : GuiSkins.IDS)
                migrate(GuiSkins.path(id), root().resolve("legacy_gui_" + id + ".png"));
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private static void migrateLegacyFolder(String name) throws IOException {
        Path legacy = folder(name);
        if (!Files.isDirectory(legacy)) return;
        try (Stream<Path> files = Files.list(legacy)) {
            for (Path source : files.filter(Files::isRegularFile).toList()) {
                String filename = source.getFileName().toString();
                if (!isImage(filename)) continue;
                Path target = root().resolve(name + "_" + filename).normalize();
                if (!target.getParent().equals(root().normalize()))
                    throw new IOException("Invalid legacy image filename");
                if (!Files.exists(target)) Files.copy(source, target);
            }
        }
    }

    private static void migrate(Path oldFile, Path libraryFile) throws IOException {
        if (Files.isRegularFile(oldFile) && !Files.exists(libraryFile))
            Files.copy(oldFile, libraryFile, StandardCopyOption.REPLACE_EXISTING);
    }

    private static boolean isImage(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        return IMAGE_EXTENSIONS.stream().anyMatch(lower::endsWith);
    }

    private static Path uniqueTarget(String filename) throws IOException {
        Path candidate = root().resolve(filename).normalize();
        if (!candidate.getParent().equals(root().normalize()))
            throw new IOException("Invalid image filename");
        if (!Files.exists(candidate)) return candidate;
        String name = filename;
        int dot = filename.lastIndexOf('.');
        String stem = dot > 0 ? filename.substring(0, dot) : filename;
        String ext = dot > 0 ? filename.substring(dot) : "";
        for (int i = 2; ; i++) {
            candidate = root().resolve(stem + "_" + i + ext);
            if (!Files.exists(candidate)) return candidate;
        }
    }

    private static final List<String> SOUND_EXTENSIONS = List.of(".ogg");

    private static boolean isSound(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        return SOUND_EXTENSIONS.stream().anyMatch(lower::endsWith);
    }

    /** Available Vorbis sound files in the shared sound library. */
    public static List<Path> sounds() {
        try (Stream<Path> files = Files.list(soundsRoot())) {
            return files.filter(Files::isRegularFile)
                    .filter(path -> isSound(path.getFileName().toString()))
                    .filter(ItemLook::isVorbis)
                    .sorted(Comparator.comparing(path -> path.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /** Import only valid Ogg/Vorbis files; invalid or unsupported audio is rejected. */
    public static Path importSound(Path source) throws IOException {
        if (source == null || !Files.isRegularFile(source)
                || !isSound(source.getFileName().toString()) || !ItemLook.isVorbis(source))
            throw new IOException("Нужен файл OGG с кодеком Vorbis");
        Files.createDirectories(soundsRoot());
        String filename = source.getFileName().toString();
        Path candidate = soundsRoot().resolve(filename);
        if (Files.exists(candidate)) {
            String stem = filename.substring(0, filename.length() - 4);
            for (int i = 2; ; i++) {
                candidate = soundsRoot().resolve(stem + "_" + i + ".ogg");
                if (!Files.exists(candidate)) break;
            }
        }
        Files.copy(source, candidate);
        return candidate;
    }

    /** List images in the shared root; legacy subfolders are not mixed into the gallery. */
    public static List<Path> images() {
        try (Stream<Path> files = Files.list(root())) {
            return files.filter(Files::isRegularFile)
                    .filter(path -> isImage(path.getFileName().toString()))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /** Import an image into the common root without allowing path traversal. */
    public static Path importImage(Path source) throws IOException {
        if (source == null || !Files.isRegularFile(source) || !isImage(source.getFileName().toString()))
            throw new IOException("Unsupported image file");
        Files.createDirectories(root());
        Path target = uniqueTarget(source.getFileName().toString());
        Files.copy(source, target);
        return target;
    }

    /** Compatibility overload for old callers; imports now always use the shared root. */
    public static Path importImage(Path source, String ignoredCategory) throws IOException {
        return importImage(source);
    }

    /** Resolve an assigned library filename and reject paths outside images/. */
    public static Path assignedImage(ItemCatalog.Entry entry) {
        String filename = ItemLook.getString(entry.textureKey(), "");
        if (filename.isBlank()) return null;
        Path candidate = root().resolve(filename).normalize();
        if (!candidate.getParent().equals(root().normalize()) || !Files.isRegularFile(candidate)
                || !isImage(candidate.getFileName().toString())) return null;
        return candidate;
    }

    /** Store only a filename, never an absolute path, so config remains portable. */
    public static void assign(ItemCatalog.Entry entry, Path libraryImage) throws IOException {
        if (entry == null || libraryImage == null) throw new IOException("Missing item or image");
        Path normalized = libraryImage.toAbsolutePath().normalize();
        if (!normalized.getParent().equals(root().toAbsolutePath().normalize())
                || !Files.isRegularFile(normalized) || !isImage(normalized.getFileName().toString()))
            throw new IOException("Image must be inside the shared Plushki library");
        ItemLook.setPersistent(entry.textureKey(), normalized.getFileName().toString());
    }
}
