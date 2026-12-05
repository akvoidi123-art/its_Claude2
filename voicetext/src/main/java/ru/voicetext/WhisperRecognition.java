package ru.voicetext;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Offline speech recognition with Whisper (an AI model). Unlike Vosk it works on whole phrases: the voice frames of a
 * speaker are collected until he stops talking, then the phrase is recognised in the background.
 */
final class WhisperRecognition {
    private static final int RATE = 16000;
    private static final int MAX_SAMPLES = RATE * 20;      // a phrase is cut after 20 s
    private static final int MIN_SAMPLES = RATE / 2;       // shorter sounds are ignored
    private static final long GAP_MS = 700;                // silence that ends a phrase
    private static final int MAX_JOBS = 4;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "voicetext-whisper");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);      // the game must not stutter while a phrase is being recognised
        return t;
    });
    private static final AtomicInteger JOBS = new AtomicInteger();
    private static final AtomicInteger PHRASES = new AtomicInteger();

    private static volatile long ctx;
    private static volatile boolean loading, failed;
    private static volatile long failedAt;
    private static volatile String lastError = "нет", lastHeard = "нет";
    private static volatile long lastMs;
    private static volatile String loadedModel = "";
    private static volatile String stage = "-";
    private static volatile long dlBytes, dlTotal;

    private static final class Buf {
        final short[] data = new short[MAX_SAMPLES];
        int n;
        long last;
        String name;
    }

    private static final Map<UUID, Buf> BUFS = new ConcurrentHashMap<>();

    private WhisperRecognition() { }

    private static Path dir() { return FabricLoader.getInstance().getConfigDir().resolve("voicetext"); }

    private static void chat(String text) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.player != null) mc.player.sendSystemMessage(Component.literal("[Voice Text] " + text));
        });
    }

    // ------------------------------------------------------------------ loading

    static synchronized void ensureModel() {
        Config.WhisperModelChoice wanted = Config.get().whisperModel;
        if (ctx != 0 && loadedModel.equals(wanted.file)) return;
        if (loading) return;
        if (failed && System.currentTimeMillis() - failedAt < 60_000) return;
        failed = false;
        loading = true;
        Thread t = new Thread(() -> {
            try {
                Path d = dir();
                Path modelFile = d.resolve("whisper").resolve(wanted.file);
                Files.createDirectories(modelFile.getParent());
                stage = "проверка файла модели";
                if (!Files.exists(modelFile)) {
                    stage = "скачивание модели";
                    chat("Скачиваю модель Whisper (около " + wanted.mb + " МБ), это один раз...");
                    download(wanted.file, modelFile);
                }
                long old = ctx;
                ctx = 0;
                if (old != 0) WORKER.execute(() -> WhisperJni.free(old));
                stage = "загрузка библиотеки и открытие модели";
                ctx = loadNative(d, modelFile);
                stage = "готово";
                if (ctx == 0) throw new IllegalStateException("модель не открылась: " + modelFile);
                loadedModel = wanted.file;
                chat("Распознавание речи (Whisper) готово.");
            } catch (Throwable e) {
                failed = true;
                failedAt = System.currentTimeMillis();
                Throwable root = e;
                while (root.getCause() != null && root.getCause() != root) root = root.getCause();
                lastError = root == e ? String.valueOf(e) : e + " <- " + root;
                System.err.println("[voicetext] whisper setup failed: " + lastError);
                e.printStackTrace();
                chat("Не удалось запустить Whisper: " + lastError + ". Через минуту попробую снова.");
            } finally {
                loading = false;
            }
        }, "voicetext-whisper-loader");
        t.setDaemon(true);
        t.start();
    }

    private static boolean libLoaded;

    private static long loadNative(Path configDir, Path modelFile) throws Exception {
        String os = System.getProperty("os.name").toLowerCase();
        String arch = System.getProperty("os.arch").toLowerCase();
        boolean arm = arch.contains("aarch64") || arch.contains("arm64");
        boolean x86 = arch.contains("amd64") || arch.contains("x86_64");
        String res;
        boolean phone = false;
        if (os.contains("win")) {
            if (!x86) throw new IllegalStateException("Windows на ARM не поддерживается");
            res = "win32-x86-64/voicewhisper.dll";
        } else if (os.contains("mac")) {
            if (!arm) throw new IllegalStateException("Mac на процессорах Intel не поддерживается, выбери движок Vosk");
            res = "darwin-arm64/libvoicewhisper.dylib";
        } else if (arm) {
            res = "android-aarch64/libvoicewhisper.so";
            phone = true;
        } else if (x86) {
            res = "linux-x86-64/libvoicewhisper.so";
        } else {
            throw new IllegalStateException("неподдерживаемый процессор: " + arch);
        }
        String file = res.substring(res.indexOf('/') + 1);

        if (libLoaded) return WhisperJni.init(modelFile.toAbsolutePath().toString());

        List<Path> candidates = new ArrayList<>();
        if (phone) {
            // Android only loads native code from the launcher's private folders, not from shared storage
            try {
                Path home = Path.of(System.getProperty("java.home")).toAbsolutePath();
                if (home.getParent() != null && home.getParent().getParent() != null)
                    candidates.add(home.getParent().getParent().resolve("voicetext-native"));
                candidates.add(home.resolve("voicetext-native"));
            } catch (Exception ignored) { }
            String tmp = System.getProperty("java.io.tmpdir");
            if (tmp != null) candidates.add(Path.of(tmp).resolve("voicetext-native"));
            String uh = System.getProperty("user.home");
            if (uh != null) candidates.add(Path.of(uh).resolve("voicetext-native"));
        }
        candidates.add(configDir.resolve("native"));

        StringBuilder errors = new StringBuilder();
        for (Path c : candidates) {
            try {
                Files.createDirectories(c);
                Path target = c.resolve(file);
                try (InputStream in = WhisperRecognition.class.getClassLoader().getResourceAsStream(res)) {
                    if (in == null) throw new IllegalStateException("в моде нет библиотеки " + res);
                    Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                }
                System.load(target.toAbsolutePath().toString());
                libLoaded = true;
                return WhisperJni.init(modelFile.toAbsolutePath().toString());
            } catch (Throwable t) {
                String m = String.valueOf(t);
                errors.append("\n").append(c).append(": ").append(m.length() > 160 ? m.substring(0, 160) : m);
            }
        }
        throw new IllegalStateException("не удалось загрузить библиотеку ни из одной папки:" + errors);
    }

    private static void download(String file, Path target) throws Exception {
        String[] urls = {
                "https://github.com/akvoidi123-art/its_Claude2/releases/download/whisper-models/" + file,
                "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/" + file
        };
        Path part = target.resolveSibling(file + ".part");
        Exception last = null;
        for (String url : urls) {
            try {
                HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
                c.setInstanceFollowRedirects(true);
                c.setConnectTimeout(20000);
                c.setReadTimeout(60000);
                c.setRequestProperty("User-Agent", "voicetext-mod");
                if (c.getResponseCode() != 200) throw new IllegalStateException("ответ " + c.getResponseCode() + " от " + url);
                dlTotal = c.getContentLengthLong();
                dlBytes = 0;
                long nextReport = 0;
                try (InputStream in = c.getInputStream(); OutputStream out = Files.newOutputStream(part)) {
                    byte[] buf = new byte[64 * 1024];
                    int r;
                    while ((r = in.read(buf)) > 0) {
                        out.write(buf, 0, r);
                        dlBytes += r;
                        if (dlTotal > 0 && dlBytes >= nextReport) {
                            if (nextReport > 0) chat("Скачано " + (dlBytes * 100 / dlTotal) + "% модели...");
                            nextReport = dlBytes + Math.max(dlTotal / 5, 1);
                        }
                    }
                }
                if (dlTotal > 0 && dlBytes != dlTotal) throw new IllegalStateException("скачано " + dlBytes + " из " + dlTotal + " байт");
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (Exception e) {
                last = e;
                System.err.println("[voicetext] download from " + url + " failed: " + e);
            }
        }
        throw last;
    }

    // ------------------------------------------------------------------ audio

    static void feed(UUID speaker, String name, short[] pcm48k, boolean own) {
        if (!Config.get().recognize || pcm48k == null || pcm48k.length < 6) return;
        if (ctx == 0) { ensureModel(); return; }
        short[] s = Recognition.downsample(pcm48k);
        Buf b = BUFS.computeIfAbsent(speaker, k -> new Buf());
        boolean full = false;
        synchronized (b) {
            int room = MAX_SAMPLES - b.n;
            int k = Math.min(room, s.length);
            System.arraycopy(s, 0, b.data, b.n, k);
            b.n += k;
            b.last = System.currentTimeMillis();
            b.name = name;
            full = b.n >= MAX_SAMPLES;
        }
        if (full) submit(speaker);
    }

    static void endSpeech(UUID speaker) { submit(speaker); }

    /** called every client tick: phrases whose speaker has been silent for a while are sent to recognition */
    static void tick() {
        if (BUFS.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (var e : BUFS.entrySet()) {
            Buf b = e.getValue();
            boolean due;
            synchronized (b) { due = b.n > 0 && now - b.last > GAP_MS; }
            if (due) submit(e.getKey());
        }
    }

    private static void submit(UUID speaker) {
        Buf b = BUFS.get(speaker);
        if (b == null) return;
        short[] pcm;
        String name;
        synchronized (b) {
            if (b.n < MIN_SAMPLES) { b.n = 0; return; }
            pcm = java.util.Arrays.copyOf(b.data, b.n);
            name = b.name;
            b.n = 0;
        }
        long h = ctx;
        if (h == 0 || JOBS.get() >= MAX_JOBS) return;     // too busy: drop instead of lagging more and more
        JOBS.incrementAndGet();
        WORKER.execute(() -> {
            try {
                recognise(h, name, pcm);
            } catch (Throwable t) {
                lastError = String.valueOf(t);
                System.err.println("[voicetext] whisper error: " + t);
            } finally {
                JOBS.decrementAndGet();
            }
        });
    }

    /** normalises the phrase and runs Whisper; returns the cleaned text or an empty string */
    private static String transcribePcm(long h, short[] pcm) {
        Config cfg = Config.get();
        int peak = 0;
        for (short v : pcm) peak = Math.max(peak, Math.abs((int) v));
        if (peak < 250) return "";                                // silence
        double target = Math.max(0.35, Math.min(0.95, 0.35 * cfg.voiceBoost));
        double gain = Math.min(14.0, target * 32767.0 / peak);
        int pad = RATE / 4;
        int total = Math.max(pcm.length + pad * 2, RATE + RATE / 5);   // Whisper wants at least one second
        float[] f = new float[total];
        for (int i = 0; i < pcm.length; i++) f[pad + i] = (float) (pcm[i] * gain / 32768.0);

        int cores = Runtime.getRuntime().availableProcessors();
        int threads = Math.max(2, Math.min(4, cores / 3));   // leave most cores to the game
        long t0 = System.currentTimeMillis();
        byte[] out = WhisperJni.transcribe(h, f, f.length, cfg.whisperLang, threads);
        lastMs = System.currentTimeMillis() - t0;
        if (out == null) return "";
        return clean(new String(out, StandardCharsets.UTF_8));
    }

    private static void recognise(long h, String name, short[] pcm) {
        Config cfg = Config.get();
        String text = transcribePcm(h, pcm);
        if (text.isEmpty()) return;
        PHRASES.incrementAndGet();
        lastHeard = text;
        String line = (cfg.showNames && name != null && !name.isEmpty()) ? name + ": " + text : text;
        Minecraft.getInstance().execute(() -> SubtitleManager.say(line));
    }

    /** for the AI assistant: recognise one phrase (16 kHz) in the background and hand the text to the callback */
    static void transcribeAsync(short[] pcm16k, java.util.function.Consumer<String> done) {
        ensureModel();
        WORKER.execute(() -> {
            long h = ctx;
            String text = "";
            try {
                if (h != 0) text = transcribePcm(h, pcm16k);
                else lastError = "модель Whisper ещё не готова";
            } catch (Throwable t) {
                lastError = String.valueOf(t);
            }
            done.accept(text);
        });
    }

    static boolean ready() { return ctx != 0; }

    private static final String[] JUNK = {"субтитры", "продолжение следует", "спасибо за просмотр", "подписывайтесь",
            "редактор субтитров", "корректор", "thanks for watching", "[музыка]", "[music]"};

    /** Whisper sometimes "hears" stock phrases in noise; those are thrown away */
    private static String clean(String t) {
        t = t.replaceAll("\\s+", " ").trim();
        String low = t.toLowerCase();
        if (low.chars().noneMatch(Character::isLetterOrDigit)) return "";
        for (String j : JUNK) if (low.contains(j)) return "";
        String[] w = low.split(" ");
        if (w.length >= 6) {                                       // the same word over and over
            int same = 0;
            for (String x : w) if (x.equals(w[0])) same++;
            if (same >= w.length - 1) return "";
        }
        return t;
    }

    static String status() {
        return "движок Whisper (" + Config.get().whisperModel.name().toLowerCase() + ", этап: " + stage
                + (dlTotal > 0 && "скачивание модели".equals(stage) ? ", скачано " + dlBytes / 1048576 + " из " + dlTotal / 1048576 + " МБ" : "") + "): "
                + (ctx != 0 ? "готов" : loading ? "загружается" : failed ? "ошибка" : "не запускался")
                + "; фраз распознано: " + PHRASES.get() + ", последняя заняла " + lastMs + " мс"
                + "; очередь: " + JOBS.get() + "; последняя ошибка: " + lastError + "; последний текст: " + lastHeard;
    }
}
