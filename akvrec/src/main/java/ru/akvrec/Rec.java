package ru.akvrec;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import javax.sound.sampled.*;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

public final class Rec {
    private Rec() { }
    private static volatile boolean on;
    private static volatile byte[] latest;
    private static final GpuBuffer[] gpu = new GpuBuffer[3];
    private static final boolean[] busy = new boolean[3];
    private static byte[][] pool;
    private static int next;
    private static int w, h;
    private static long started, nextGrab;
    private static Thread worker;
    static int shotDelay;

    static boolean on() { return on; }
    static int seconds() { return on ? (int) ((System.nanoTime() - started) / 1_000_000_000L) : 0; }
    private static String stamp() { return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS")); }

    static void screenshot() { shotDelay = 3; }

    /** render thread, once per frame */
    public static void frame() {
        if (shotDelay > 0 && --shotDelay == 0)
            Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget(), Rec::save);
        if (!on) return;
        long now = System.nanoTime();
        if (now < nextGrab) return;
        nextGrab = Math.max(nextGrab + 1_000_000_000L / Config.fps, now - 5_000_000L);
        var target = Minecraft.getInstance().getMainRenderTarget();
        GpuTexture tex = target.getColorTexture();
        int tw = target.width, th = target.height, px = tex.getFormat().pixelSize();
        if (px != 4) return;
        int slot = -1;
        for (int i = 0; i < 3; i++) if (!busy[i]) { slot = i; break; }
        if (slot < 0) return;                       // the GPU is behind: skip, never wait
        long size = (long) tw * th * px;
        if (gpu[slot] == null || gpu[slot].size() != size) {
            if (gpu[slot] != null) gpu[slot].close();
            gpu[slot] = RenderSystem.getDevice().createBuffer(() -> "akvrec frame", GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, size);
        }
        GpuBuffer buffer = gpu[slot];
        busy[slot] = true;
        int n = slot;
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.copyTextureToBuffer(tex, buffer, 0, () -> {
            try (GpuBuffer.MappedView view = encoder.mapBuffer(buffer, true, false)) {
                if (on) latest = copy(view.data(), tw, th);
            } finally { busy[n] = false; }
        }, 0);
    }

    /** RGBA rows, bottom first (ffmpeg flips them); a resized window is cropped to the starting size */
    private static byte[] copy(ByteBuffer data, int tw, int th) {
        byte[] out = pool[next = (next + 1) % pool.length];
        if (tw == w && th == h) data.get(0, out, 0, out.length);
        else {
            int row = Math.min(w, tw) * 4;
            for (int y = 0; y < Math.min(h, th); y++) data.get(y * tw * 4, out, y * w * 4, row);
        }
        return out;
    }

    private static void save(NativeImage img) {
        Path file = Config.videos().resolve(stamp() + ".png");
        Thread t = new Thread(() -> {
            try (img; NativeImage small = new NativeImage(320, 180, false)) {
                img.writeToFile(file);
                img.resizeSubRectTo(0, 0, img.getWidth(), img.getHeight(), small);
                small.writeToFile(file.resolveSibling(file.getFileName().toString().replace(".png", ".thumb.png")));
                AkvRec.toast("Скриншот сохранён");
            } catch (IOException e) { AkvRec.LOG.error("screenshot", e); AkvRec.toast("Скриншот не сохранился"); }
        }, "akvrec-shot");
        t.start();
    }

    static void toggle() {
        if (on) { on = false; AkvRec.toast("Сохраняю запись..."); return; }
        if (worker != null && worker.isAlive()) { AkvRec.toast("Прошлая запись ещё сохраняется"); return; }
        if (!Ff.ready()) return;
        var target = Minecraft.getInstance().getMainRenderTarget();
        w = target.width & ~1;
        h = target.height & ~1;
        if (w < 2 || h < 2) return;
        latest = null;
        pool = new byte[4][w * h * 4];
        started = nextGrab = System.nanoTime();
        on = true;
        worker = new Thread(Rec::record, "akvrec-record");
        worker.start();
        AkvRec.toast("Запись началась");
    }

    static void stopAndWait() {
        on = false;
        try { if (worker != null) worker.join(15000); } catch (InterruptedException ignored) { }
    }

    private static void record() {
        String name = stamp();
        Path video = Config.videos().resolve(name + ".video.mkv"), audio = Config.videos().resolve(name + ".pcm");
        Path out = Config.videos().resolve(name + ".mp4");
        int fps = Config.fps;
        String codec = Ff.encoder();
        Thread sound = new Thread(() -> audio(audio), "akvrec-audio");
        try {
            String quality = codec.equals("libx264") ? "-preset ultrafast -crf 21 -threads " + Math.max(2, Runtime.getRuntime().availableProcessors() / 2) : "-b:v 16M -maxrate 24M -bufsize 32M";
            var cmd = new java.util.ArrayList<>(List.of(Ff.path(), "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgba",
                    "-s", w + "x" + h, "-r", "" + fps, "-i", "-", "-c:v", codec));
            cmd.addAll(List.of(quality.split(" ")));
            String filter = Config.res > 0 && h > Config.res ? "vflip,scale=-2:" + Config.res + ":flags=fast_bilinear" : "vflip";
            cmd.addAll(List.of("-vf", filter, "-pix_fmt", "yuv420p", video.toString()));
            Process p = new ProcessBuilder(cmd).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(Config.dir().resolve("ffmpeg.log").toFile()).start();
            sound.setDaemon(true);
            sound.start();
            long written = 0;
            try (OutputStream os = p.getOutputStream()) {
                while (on) {
                    byte[] frame = latest;
                    long due = (System.nanoTime() - started) * fps / 1_000_000_000L;
                    if (frame == null || written >= due) { Thread.sleep(2); continue; }
                    os.write(frame);                 // repeats the last frame if the game is slower
                    written++;
                }
            }
            if (p.waitFor() != 0) throw new IOException("ffmpeg: ошибка кодирования");
            sound.join();
            boolean ok = Ff.run(List.of(Ff.path(), "-y", "-i", video.toString(), "-f", "s16le", "-ar", "48000", "-ac", "2",
                    "-i", audio.toString(), "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-shortest", out.toString()));
            if (!ok) throw new IOException("не получилось соединить звук и видео");
            Files.writeString(Config.videos().resolve(name + ".len"), "" + written / fps);
            Ff.run(List.of(Ff.path(), "-y", "-i", out.toString(), "-frames:v", "1", "-vf", "scale=320:-2",
                    Config.videos().resolve(name + ".thumb").toString().concat(".png")));
            Files.deleteIfExists(video);
            Files.deleteIfExists(audio);
            AkvRec.toast("Запись сохранена");
        } catch (Exception e) {
            boolean retry = on || e.getMessage() != null && e.getMessage().startsWith("ffmpeg");
            on = false;
            AkvRec.LOG.error("record", e);
            if (retry && !codec.equals("libx264")) {
                try {
                    sound.join();
                    Files.deleteIfExists(video);
                    Files.deleteIfExists(audio);
                } catch (Exception ignored) { }
                Ff.gpuFailed();
                Minecraft.getInstance().execute(() -> {
                    worker = null;
                    toggle();
                    AkvRec.toast("Видеокарта не справилась, пишу через процессор");
                });
                return;
            }
            AkvRec.toast("Ошибка записи, смотри latest.log и config/akvrec/ffmpeg.log");
        }
    }

    /** mixes game sound and microphone, paced by the same clock as the video */
    private static void audio(Path file) {
        Fifo game = new Fifo(), voice = new Fifo();
        try (OutputStream os = new BufferedOutputStream(Files.newOutputStream(file))) {
            Loopback loop = null;
            TargetDataLine mic = null;
            try { if (Ff.WINDOWS) loop = new Loopback(); }
            catch (Throwable e) { AkvRec.LOG.error("game sound", e); }
            if (loop == null) AkvRec.toast("Звук игры недоступен (нужна Windows 10 2004+)");
            try {
                AudioFormat f = new AudioFormat(48000, 16, 2, true, false);
                mic = AudioSystem.getTargetDataLine(f);
                mic.open(f, 48000);
                mic.start();
            } catch (Exception e) { AkvRec.LOG.error("microphone", e); AkvRec.toast("Микрофон не найден"); mic = null; }
            long written = 0;
            while (on) {
                if (loop != null) loop.read(game::add);
                if (mic != null) {
                    int n = mic.available() & ~3;
                    byte[] raw = new byte[n];
                    n = mic.read(raw, 0, n);
                    short[] s = new short[n / 2];
                    ByteBuffer.wrap(raw, 0, n).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(s);
                    if (Config.mic) voice.add(s);
                }
                int frames = (int) ((System.nanoTime() - started) * 48000 / 1_000_000_000L - written);
                if (frames > 0) {
                    ByteBuffer b = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN);
                    for (int i = 0; i < frames * 2; i++) b.putShort((short) Math.max(-32768, Math.min(32767, game.next() + voice.next())));
                    os.write(b.array());
                    written += frames;
                }
                Thread.sleep(10);
            }
            if (mic != null) mic.close();
            if (loop != null) loop.close();
        } catch (Exception e) { AkvRec.LOG.error("audio", e); }
    }

    /** short ring buffer: silence when empty, drops the oldest sound when it lags more than 0.3 s */
    private static final class Fifo {
        private final short[] data = new short[28800];
        private int head, size;
        void add(short[] s) {
            for (short v : s) {
                data[(head + size) % data.length] = v;
                if (size < data.length) size++; else head = (head + 1) % data.length;
            }
        }
        int next() {
            if (size == 0) return 0;
            int v = data[head];
            head = (head + 1) % data.length;
            size--;
            return v;
        }
    }
}
