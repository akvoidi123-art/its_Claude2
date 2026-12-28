package ru.akvrec;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.systems.RenderPass;
import net.minecraft.client.renderer.RenderPipelines;
import java.util.OptionalInt;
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
    private static GpuTexture small;
    private static GpuTextureView smallView;
    private static long copyNanos;
    private static int copies;
    private static long started, nextGrab;
    private static Thread worker;
    static int shotDelay;
    private static volatile boolean compressing;
    static boolean compressing() { return compressing; }
    private static final long MIN_FREE = 3L << 30;

    static boolean on() { return on; }

    private static long free, freeChecked, taken, takenChecked;
    private static volatile Path video, audio;

    private static String size(double bytes) {
        return bytes < 1e9 ? Math.round(bytes / 1e6) + " МБ" : String.format(java.util.Locale.forLanguageTag("ru"), "%.1f ГБ", bytes / 1e9);
    }

    /** the line in the menu: how much space a recording takes (render thread) */
    static String space() {
        long now = System.currentTimeMillis();
        if (now - freeChecked > 1000) {
            freeChecked = now;
            free = Config.videos().toFile().getUsableSpace();
        }
        if (on) {
            if (now - takenChecked > 1000 && video != null) {
                takenChecked = now;
                taken = video.toFile().length() + audio.toFile().length();
            }
            return "Занято " + size(taken) + ", свободно " + size(free);
        }
        var target = Minecraft.getInstance().getMainRenderTarget();
        int th = Config.res > 0 ? Math.min(Config.res, target.height) : target.height;
        double pixels = (double) target.width * th / Math.max(1, target.height) * th * Config.fps * 60;
        // bytes per pixel, measured on a test clip: light file about 0.86, finished mp4 about 0.2
        double minute = pixels * (Config.later ? 0.86 : 0.2) + 192_000 * 60;
        long minutes = (long) (Math.max(0, free - (Config.later ? MIN_FREE : 0)) / minute);
        return "≈" + size(minute) + "/мин, хватит на ≈" + (minutes > 600 ? "600+" : "" + minutes) + " мин";
    }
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
        int slot = -1;
        for (int i = 0; i < 3; i++) if (!busy[i]) { slot = i; break; }
        if (slot < 0) return;                       // the GPU is behind: skip, never wait
        long size = (long) w * h * 4;
        if (small == null || small.getWidth(0) != w || small.getHeight(0) != h) {
            closeSmall();
            small = RenderSystem.getDevice().createTexture(() -> "akvrec small",
                    GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_SRC, TextureFormat.RGBA8, w, h, 1, 1);
            smallView = RenderSystem.getDevice().createTextureView(small);
        }
        if (gpu[slot] == null || gpu[slot].size() != size) {
            if (gpu[slot] != null) gpu[slot].close();
            gpu[slot] = RenderSystem.getDevice().createBuffer(() -> "akvrec frame", GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_HINT_CLIENT_STORAGE, size);
        }
        GpuBuffer buffer = gpu[slot];
        busy[slot] = true;
        int n = slot;
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        // the video card shrinks the frame itself, so only the video-sized picture is read back
        try (RenderPass pass = encoder.createRenderPass(() -> "akvrec shrink", smallView, OptionalInt.empty())) {
            pass.setPipeline(RenderPipelines.TRACY_BLIT);
            pass.bindTexture("InSampler", target.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(0, 3);
        }
        encoder.copyTextureToBuffer(small, buffer, 0, () -> {
            try (GpuBuffer.MappedView view = encoder.mapBuffer(buffer, true, false)) {
                if (on && size == (long) w * h * 4) latest = copy(view.data());
            } finally { busy[n] = false; }
        }, 0);
    }

    /** RGBA rows, bottom first (ffmpeg flips them) */
    private static byte[] copy(ByteBuffer data) {
        long t = System.nanoTime();
        byte[] out = pool[next = (next + 1) % pool.length];
        data.get(0, out, 0, out.length);
        copyNanos += System.nanoTime() - t;
        if (++copies % 120 == 0) {
            AkvRec.LOG.info("copy of one frame: {} ms", copyNanos / 120 / 100_000 / 10.0);
            copyNanos = 0;
        }
        return out;
    }

    private static void closeSmall() {
        if (small == null) return;
        smallView.close();
        small.close();
        small = null;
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
        int th = Config.res > 0 ? Math.min(Config.res, target.height) : target.height;
        h = th & ~1;
        w = (int) ((long) target.width * th / Math.max(1, target.height)) & ~1;
        if (w < 2 || h < 2) return;
        if (Config.later && Config.videos().toFile().getUsableSpace() < MIN_FREE) {
            AkvRec.toast("Меньше 3 ГБ свободно. Освободите место или выберите сжатие сразу");
            return;
        }
        latest = null;
        pool = new byte[4][w * h * 4];
        copyNanos = 0;
        copies = 0;
        AkvRec.LOG.info("recording {}x{} from a {}x{} window, {} fps, {}", w, h, target.width, target.height, Config.fps, Ff.encoder());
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
        Rec.video = video;
        Rec.audio = audio;
        takenChecked = 0;
        taken = 0;
        Path out = Config.videos().resolve(name + ".mp4");
        int fps = Config.fps;
        boolean later = Config.later;
        String codec = later ? "utvideo" : Ff.encoder();
        Thread sound = new Thread(() -> audio(audio), "akvrec-audio");
        try {
            String quality = later ? "" : codec.equals("libx264") ? "-preset ultrafast -crf 21 -threads " + Math.max(2, Runtime.getRuntime().availableProcessors() / 2) : "-b:v 16M -maxrate 24M -bufsize 32M";
            var cmd = new java.util.ArrayList<>(List.of(Ff.path(), "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgba",
                    "-s", w + "x" + h, "-r", "" + fps, "-i", "-", "-c:v", codec));
            if (!quality.isEmpty()) cmd.addAll(List.of(quality.split(" ")));
            cmd.addAll(List.of("-vf", "vflip", "-pix_fmt", "yuv420p", video.toString()));
            Process p = new ProcessBuilder(cmd).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(Config.dir().resolve("ffmpeg.log").toFile()).start();
            Ff.lowerPriority(p);                     // the game goes first
            sound.setDaemon(true);
            sound.start();
            long written = 0, checked = 0;
            try (OutputStream os = p.getOutputStream()) {
                while (on) {
                    if (later && System.nanoTime() - checked > 1_000_000_000L) {
                        checked = System.nanoTime();
                        if (Config.videos().toFile().getUsableSpace() < MIN_FREE) {
                            on = false;
                            AkvRec.toast("Мало места на диске, запись остановлена");
                        }
                    }
                    byte[] frame = latest;
                    long due = (System.nanoTime() - started) * fps / 1_000_000_000L;
                    if (frame == null || written >= due) { Thread.sleep(2); continue; }
                    os.write(frame);                 // repeats the last frame if the game is slower
                    written++;
                }
            }
            if (p.waitFor() != 0) throw new IOException("ffmpeg: ошибка кодирования");
            sound.join();
            compressing = later;
            if (later) AkvRec.toast("Сжимаю видео, не закрывайте игру");
            // written under another name so the list does not show a half-made video
            Path part = Config.videos().resolve(name + ".mp4.part");
            var join = new java.util.ArrayList<>(List.of(Ff.path(), "-y", "-i", video.toString(), "-f", "s16le", "-ar", "48000", "-ac", "2",
                    "-i", audio.toString()));
            join.addAll(List.of((later ? "-c:v libx264 -preset veryfast -crf 18 -pix_fmt yuv420p" : "-c:v copy").split(" ")));
            join.addAll(List.of("-c:a", "aac", "-b:a", "192k", "-shortest", "-f", "mp4", part.toString()));
            if (!Ff.run(join)) throw new IOException("не получилось соединить звук и видео");
            Files.move(part, out, StandardCopyOption.REPLACE_EXISTING);
            Files.writeString(Config.videos().resolve(name + ".len"), "" + written / fps);
            Ff.run(List.of(Ff.path(), "-y", "-i", out.toString(), "-frames:v", "1", "-vf", "scale=320:-2",
                    Config.videos().resolve(name + ".thumb").toString().concat(".png")));
            Files.deleteIfExists(video);
            Files.deleteIfExists(audio);
            AkvRec.toast("Запись сохранена");
        } catch (Exception e) {
            boolean retry = !later && on || !later && e.getMessage() != null && e.getMessage().startsWith("ffmpeg");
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
        } finally { compressing = false; }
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
