package ru.voicetext;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Offline speech recognition (Vosk). Audio frames come from Simple Voice Chat (48 kHz, mono, 16 bit), are cut down
 * to 16 kHz and given to one recogniser per speaker. Everything runs on one background thread, so the game
 * and the voice chat never wait for it.
 */
public final class Recognition {
    private static final String MODEL_NAME = "vosk-model-small-ru-0.22";
    private static final String[] MODEL_URLS = {
            "https://alphacephei.com/vosk/models/" + MODEL_NAME + ".zip",
            "https://github.com/akvoidi123-art/its_Claude2/releases/download/vosk-model/" + MODEL_NAME + ".zip"
    };
    private static volatile long failedAt;
    private static final long GAP_MS = 900;          // pause in the voice stream that ends a phrase
    private static final int MAX_QUEUE = 150;        // frames waiting for the worker; more are dropped
    private static final int MAX_SPEAKERS = 4;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "voicetext-recognition");
        t.setDaemon(true);
        return t;
    });
    private static final AtomicInteger PENDING = new AtomicInteger();

    // counters for /voicetext status
    static final AtomicInteger FRAMES_IN = new AtomicInteger(), FRAMES_DONE = new AtomicInteger(), PHRASES = new AtomicInteger();
    static volatile String lastError = "нет", lastHeard = "нет";

    private static volatile Engine model;
    private static volatile boolean phone;
    private static volatile boolean loading, failed;

    /** only touched by the worker thread */
    private static final Map<UUID, Speaker> SPEAKERS = new HashMap<>();

    private static final class Speaker {
        Engine.Rec rec;
        long lastFrame;
        String name;
    }

    private Recognition() { }

    private static Path dir() {
        return FabricLoader.getInstance().getConfigDir().resolve("voicetext");
    }

    private static void chat(String text) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.player != null) mc.player.sendSystemMessage(Component.literal("[Voice Text] " + text));
        });
    }

    /** starts loading (and, the first time, downloading) the model in the background */
    public static synchronized void ensureModel() {
        if (model != null || loading) return;
        if (failed && System.currentTimeMillis() - failedAt < 60_000) return;   // try again a minute after a failure
        failed = false;
        loading = true;
        Thread t = new Thread(() -> {
            try {
                Path d = dir();
                Files.createDirectories(d);
                extractNatives(d.resolve("native"));
                Path modelDir = d.resolve(MODEL_NAME);
                if (!Files.isDirectory(modelDir.resolve("am"))) {
                    chat("Скачиваю модель распознавания речи (около 46 МБ), это один раз...");
                    download(d);
                }
                if (phone) {
                    model = loadOnPhone(modelDir);
                } else {
                    model = new Engine.Jna(modelDir.toString());
                }
                chat("Распознавание речи готово.");
            } catch (Throwable e) {
                failed = true;
                failedAt = System.currentTimeMillis();
                lastError = String.valueOf(e);
                Throwable root = e;
                while (root.getCause() != null && root.getCause() != root) root = root.getCause();
                if (root != e) lastError = e + " <- " + root;
                System.err.println("[voicetext] recognition setup failed: " + lastError);
                e.printStackTrace();
                chat("Не удалось запустить распознавание речи: " + lastError + ". Через минуту попробую снова. Можно положить файл " + MODEL_NAME + ".zip в папку config/voicetext вручную.");
            } finally {
                loading = false;
            }
        }, "voicetext-model-loader");
        t.setDaemon(true);
        t.start();
    }

    // ---------------------------------------------------------------- natives and model

    /**
     * Android only lets the app load native code from its own private folders (not from /storage/emulated, where the
     * game folder usually is), so several private places are tried one after another.
     */
    private static Engine loadOnPhone(Path modelDir) throws Exception {
        java.util.List<Path> candidates = new java.util.ArrayList<>();
        String[] props = {"java.io.tmpdir", "user.home", "java.home"};
        for (String pr : props) {
            String v = System.getProperty(pr);
            if (v == null || v.isEmpty()) continue;
            Path b = Path.of(v);
            candidates.add(b.resolve("voicetext-native"));
            if (pr.equals("java.home") && b.getParent() != null) candidates.add(b.getParent().resolve("voicetext-native"));
        }
        StringBuilder errors = new StringBuilder();
        for (Path c : candidates) {
            try {
                extractNatives(c);
                for (String f : new String[]{"libvosk.so", "libvoskjni.so"}) c.resolve(f).toFile().setExecutable(true, false);
                return new Engine.Jni(c.resolve("libvosk.so").toAbsolutePath().toString(),
                        c.resolve("libvoskjni.so").toAbsolutePath().toString(), modelDir.toString());
            } catch (Throwable t) {
                String m = String.valueOf(t);
                errors.append("\n").append(c).append(": ").append(m.length() > 160 ? m.substring(0, 160) : m);
            }
        }
        throw new IllegalStateException("не удалось загрузить библиотеку ни из одной папки:" + errors);
    }

    private static void extractNatives(Path dir) throws Exception {
        Files.createDirectories(dir);
        String os = System.getProperty("os.name").toLowerCase();
        String arch = System.getProperty("os.arch").toLowerCase();
        boolean arm = arch.contains("aarch64") || arch.contains("arm64");
        boolean x86 = arch.contains("amd64") || arch.contains("x86_64");
        if (!arm && !x86) throw new IllegalStateException("неподдерживаемый процессор: " + arch);

        String[] files;
        String folder;
        if (os.contains("win")) {
            if (!x86) throw new IllegalStateException("Windows на ARM не поддерживается");
            folder = "win32-x86-64/";
            files = new String[]{"libwinpthread-1.dll", "libgcc_s_seh-1.dll", "libstdc++-6.dll", "libvosk.dll"};
        } else if (os.contains("mac")) {
            folder = "darwin/";
            files = new String[]{"libvosk.dylib"};
        } else if (arm) {
            // phones and tablets (PojavLauncher, Zalith, ...): the Android build of the library
            folder = "android-aarch64/";
            files = new String[]{"libvosk.so", "libvoskjni.so"};
            phone = true;
        } else {
            folder = "linux-x86-64/";
            files = new String[]{"libvosk.so"};
        }
        for (String f : files) {
            Path target = dir.resolve(f);
            try (InputStream in = Recognition.class.getClassLoader().getResourceAsStream(folder + f)) {
                if (in == null) throw new IllegalStateException("в моде нет библиотеки " + folder + f);
                if (!Files.exists(target)) Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        if (os.contains("win")) {
            Files.copy(dir.resolve("libvosk.dll"), dir.resolve("vosk.dll"), StandardCopyOption.REPLACE_EXISTING);
            for (String f : files) System.load(dir.resolve(f).toAbsolutePath().toString());
        }
        System.setProperty("jna.library.path", dir.toAbsolutePath().toString());
    }

    private static void download(Path d) throws Exception {
        Path zip = d.resolve(MODEL_NAME + ".zip");        // a file the player put here by hand is used as it is
        Path part = d.resolve(MODEL_NAME + ".zip.part");
        if (!Files.exists(zip)) {
            Exception last = null;
            for (String url : MODEL_URLS) {
                try {
                    HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
                    c.setInstanceFollowRedirects(true);
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(60000);
                    c.setRequestProperty("User-Agent", "voicetext-mod");
                    if (c.getResponseCode() != 200) throw new IllegalStateException("ответ " + c.getResponseCode() + " от " + url);
                    try (InputStream in = c.getInputStream(); OutputStream out = Files.newOutputStream(part)) {
                        in.transferTo(out);
                    }
                    Files.move(part, zip, StandardCopyOption.REPLACE_EXISTING);
                    last = null;
                    break;
                } catch (Exception e) {
                    last = e;
                    System.err.println("[voicetext] download from " + url + " failed: " + e);
                }
            }
            if (last != null) throw last;
        }
        try (ZipInputStream zin = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry e;
            Path root = d.toAbsolutePath().normalize();
            while ((e = zin.getNextEntry()) != null) {
                Path out = root.resolve(e.getName()).normalize();
                if (!out.startsWith(root)) throw new IllegalStateException("плохой архив");
                if (e.isDirectory()) { Files.createDirectories(out); continue; }
                Files.createDirectories(out.getParent());
                Files.copy(zin, out, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        Files.deleteIfExists(zip);
    }

    // ---------------------------------------------------------------- audio

    /** called from the voice chat thread for every frame of someone's voice */
    public static void feed(UUID speaker, String name, short[] pcm48k) {
        FRAMES_IN.incrementAndGet();
        if (!Config.get().recognize || pcm48k == null || pcm48k.length < 3) return;
        if (model == null) { ensureModel(); return; }
        if (PENDING.get() > MAX_QUEUE) return;

        int n = pcm48k.length / 3;
        short[] pcm16k = new short[n];
        for (int i = 0; i < n; i++) {                       // 48 kHz -> 16 kHz: average of three samples
            int s = pcm48k[i * 3] + pcm48k[i * 3 + 1] + pcm48k[i * 3 + 2];
            pcm16k[i] = (short) (s / 3);
        }
        long now = System.currentTimeMillis();
        PENDING.incrementAndGet();
        WORKER.execute(() -> {
            try {
                process(speaker, name, pcm16k, now);
                FRAMES_DONE.incrementAndGet();
            } catch (Throwable t) {
                lastError = String.valueOf(t);
                System.err.println("[voicetext] recognition error: " + t);
            } finally {
                PENDING.decrementAndGet();
            }
        });
    }

    private static void process(UUID id, String name, short[] pcm, long now) {
        Engine m = model;
        if (m == null) return;
        flushIdle(now);
        Speaker sp = SPEAKERS.get(id);
        if (sp == null) {
            if (SPEAKERS.size() >= MAX_SPEAKERS) return;
            sp = new Speaker();
            try {
                sp.rec = m.newRecognizer(16000.0f);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            SPEAKERS.put(id, sp);
        }
        sp.name = name;
        sp.lastFrame = now;
        if (sp.rec.accept(pcm, pcm.length)) emit(sp, sp.rec.result());
    }

    /** speakers that stopped talking: finish their phrase and free the recogniser */
    private static void flushIdle(long now) {
        var it = SPEAKERS.entrySet().iterator();
        while (it.hasNext()) {
            Speaker sp = it.next().getValue();
            if (now - sp.lastFrame > GAP_MS) {
                emit(sp, sp.rec.finalResult());
                sp.rec.close();
                it.remove();
            }
        }
    }

    private static void emit(Speaker sp, String json) {
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            String text = o.has("text") ? o.get("text").getAsString().trim() : "";
            if (text.isEmpty()) return;
            PHRASES.incrementAndGet();
            lastHeard = text;
            Config cfg = Config.get();
            String line = (cfg.showNames && sp.name != null && !sp.name.isEmpty()) ? sp.name + ": " + text : text;
            Minecraft.getInstance().execute(() -> SubtitleManager.say(line));
        } catch (Exception ignored) { }
    }

    /** a sentence that ended in silence is only finished when the next frame (or the idle check) comes, so poke it */
    public static String status() {
        return "модель: " + (model != null ? "загружена" : loading ? "загружается" : failed ? "ошибка" : "не запускалась")
                + "; кадров голоса получено: " + FRAMES_IN.get() + ", обработано: " + FRAMES_DONE.get()
                + "; фраз распознано: " + PHRASES.get() + "; последняя ошибка: " + lastError + "; последний текст: " + lastHeard;
    }

    public static void tick() {
        if (model == null || SPEAKERS.isEmpty()) return;
        WORKER.execute(() -> flushIdle(System.currentTimeMillis()));
    }
}
