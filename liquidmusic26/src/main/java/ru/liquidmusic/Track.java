package ru.liquidmusic;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.resources.Identifier;

import java.nio.file.Path;

/** One MP3 file of the library. */
public final class Track {
    public final Path path;
    public final String id;        // file name, used as a stable key in favorites and playlists
    public final String name;      // file name without extension
    public volatile long durationMs;
    volatile NativeImage pendingCover;
    volatile Identifier coverTex;
    volatile boolean coverLoaded;

    Track(Path path) {
        this.path = path;
        this.id = path.getFileName().toString();
        int dot = id.lastIndexOf('.');
        this.name = dot > 0 ? id.substring(0, dot) : id;
    }
}
