package ru.akvrec;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;

/** finds or downloads ffmpeg and picks the best H.264 encoder */
final class Ff {
    private Ff() { }
    private static final String URL = "https://github.com/BtbN/FFmpeg-Builds/releases/download/latest/ffmpeg-master-latest-win64-gpl.zip";
    static final boolean WINDOWS = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
    private static String path, encoder;
    private static boolean busy;

    static synchronized String path() {
        if (path != null) return path;
        Path local = Config.dir().resolve("ffmpeg.exe");
        if (Files.exists(local)) return path = local.toString();
        if (run(List.of("ffmpeg", "-version"))) return path = "ffmpeg";
        return null;
    }

    /** true when recording can start now; otherwise prepares ffmpeg in the background */
    static boolean ready() {
        if (encoder != null) return true;
        if (busy) { AkvRec.toast("FFmpeg ещё готовится, подожди"); return false; }
        busy = true;
        AkvRec.toast("Готовлю FFmpeg (первый раз скачается, это долго)...");
        Thread t = new Thread(() -> {
            try {
                if (path() == null) download();
                for (String e : new String[]{"h264_nvenc", "h264_amf", "h264_qsv", "libx264"}) {
                    if (run(List.of(path(), "-hide_banner", "-f", "lavfi", "-i", "color=s=640x360:d=0.2",
                            "-c:v", e, "-pix_fmt", "yuv420p", "-f", "null", "-"))) { encoder = e; break; }
                }
                AkvRec.toast(encoder == null ? "FFmpeg не работает" : "Готово (" + encoder + "). Нажми запись ещё раз");
            } catch (Exception e) {
                AkvRec.LOG.error("ffmpeg", e);
                AkvRec.toast("Не удалось получить FFmpeg: " + e.getMessage());
            } finally { busy = false; }
        }, "akvrec-ffmpeg");
        t.setDaemon(true);
        t.start();
        return false;
    }

    static String encoder() { return Config.cpu ? "libx264" : encoder; }

    /** the video card failed: use the processor until the game is restarted */
    static void gpuFailed() { encoder = "libx264"; }

    /** Windows "below normal": the encoder only takes processor time the game does not need */
    static void lowerPriority(Process p) {
        if (!WINDOWS) return;
        try {
            var k = com.sun.jna.NativeLibrary.getInstance("kernel32");
            var process = (com.sun.jna.Pointer) k.getFunction("OpenProcess")
                    .invoke(com.sun.jna.Pointer.class, new Object[]{0x0200, 0, (int) p.pid()});
            if (process == null) return;
            k.getFunction("SetPriorityClass").invokeInt(new Object[]{process, 0x4000});
            k.getFunction("CloseHandle").invokeInt(new Object[]{process});
        } catch (Throwable e) { AkvRec.LOG.warn("priority", e); }
    }

    static boolean run(List<String> cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            lowerPriority(p);
            if (!p.waitFor(6, TimeUnit.HOURS)) { p.destroyForcibly(); return false; }
            return p.exitValue() == 0;
        } catch (IOException | InterruptedException e) { return false; }
    }

    private static void download() throws Exception {
        if (!WINDOWS) throw new IOException("установи ffmpeg");
        HttpClient c = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
        HttpResponse<InputStream> r = c.send(HttpRequest.newBuilder(URI.create(URL)).build(), HttpResponse.BodyHandlers.ofInputStream());
        if (r.statusCode() != 200) throw new IOException("HTTP " + r.statusCode());
        try (ZipInputStream z = new ZipInputStream(r.body())) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (!e.getName().endsWith("bin/ffmpeg.exe")) continue;
                Path part = Config.dir().resolve("ffmpeg.part");
                Files.copy(z, part, StandardCopyOption.REPLACE_EXISTING);
                Files.move(part, Config.dir().resolve("ffmpeg.exe"), StandardCopyOption.REPLACE_EXISTING);
                return;
            }
        }
        throw new IOException("ffmpeg.exe не найден в архиве");
    }
}
