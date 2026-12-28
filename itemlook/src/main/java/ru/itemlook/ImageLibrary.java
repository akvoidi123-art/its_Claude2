package ru.itemlook;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** User-managed image folders for sword, totem and GUI artwork. */
public final class ImageLibrary {
    private ImageLibrary() { }

    public static Path root() { return ItemLook.dir().resolve("images"); }
    public static Path folder(String category) { return root().resolve(category); }

    public static void ensure() {
        try {
            Files.createDirectories(folder("swords"));
            Files.createDirectories(folder("totems"));
            Files.createDirectories(folder("gui"));
            Path readme = root().resolve("README.txt");
            if (!Files.exists(readme)) {
                Files.writeString(readme,
                    "Plushki — пользовательские изображения\n\n" +
                    "swords — изображения мечей (PNG/JPG/GIF)\n" +
                    "totems — изображения тотемов (PNG/JPG/GIF)\n" +
                    "gui — фоны интерфейсов (PNG/JPG)\n\n" +
                    "Положи изображения в нужную папку, открой меню Plushki и нажми\n" +
                    "«Выбрать фото из папки» для меча/тотема или «Добавить фото» в GUI.\n" +
                    "Оригинальные файлы остаются в этих папках; выбранная картинка\n" +
                    "копируется в активные настройки мода.\n");
            }
            migrate(ItemLook.custom(0), folder("swords").resolve("current.png"));
            migrate(ItemLook.custom(1), folder("totems").resolve("current.png"));
            for (String id : GuiSkins.IDS)
                migrate(GuiSkins.path(id), folder("gui").resolve(id + ".png"));
        } catch (IOException e) { e.printStackTrace(); }
    }

    private static void migrate(Path oldFile, Path libraryFile) throws IOException {
        if (Files.isRegularFile(oldFile) && !Files.exists(libraryFile))
            Files.copy(oldFile, libraryFile, StandardCopyOption.REPLACE_EXISTING);
    }

    public static Path importImage(Path source, String category) throws IOException {
        Files.createDirectories(folder(category));
        Path target = folder(category).resolve(source.getFileName()).normalize();
        if (!target.getParent().equals(folder(category).normalize()))
            throw new IOException("Invalid image filename");
        if (!source.toAbsolutePath().normalize().equals(target.toAbsolutePath().normalize()))
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        return target;
    }
}
