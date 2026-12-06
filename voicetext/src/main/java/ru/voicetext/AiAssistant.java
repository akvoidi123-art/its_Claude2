package ru.voicetext;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * AI mode: a key starts listening to your microphone, the question is recognised by Whisper and sent to an
 * OpenAI-compatible chat service; the answer floats in the world like a subtitle.
 */
final class AiAssistant {
    private static final int RATE = 16000;
    private static final int MAX_SAMPLES = RATE * 15;

    private static volatile boolean listening;
    private static final short[] BUF = new short[MAX_SAMPLES];
    private static int n;
    private static volatile boolean heard;
    private static volatile long startedAt, lastFrameAt;

    private AiAssistant() { }

    /** the free service answers once per ~45 seconds; this carries how long to wait */
    private static final class RateLimit extends Exception {
        final int seconds;
        RateLimit(int seconds, String body) { super("лимит бесплатного сервиса: " + (body.length() > 160 ? body.substring(0, 160) : body)); this.seconds = seconds; }
    }

    private static void chat(String text) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.player != null) mc.player.sendSystemMessage(Component.literal("[Voice Text] " + text));
        });
    }

    /** moment before which the free service will not answer again */
    private static volatile long nextAllowed;

    /** waits with a live countdown above the hotbar */
    private static void countdown(long untilMs) throws InterruptedException {
        long left;
        boolean told = false;
        while ((left = untilMs - System.currentTimeMillis()) > 0) {
            int sec = (int) ((left + 999) / 1000);
            if (!told) { chat("Подождите " + sec + " с до следующего вопроса — отправлю автоматически."); told = true; }
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> mc.gui.setOverlayMessage(Component.literal("ИИ: подождите " + sec + " с до следующего вопроса"), false));
            Thread.sleep(Math.min(1000, left));
        }
    }

    static boolean isListening() { return listening; }

    /** the AI key: starts listening, or stops and sends the question */
    static void toggle() {
        if (listening) finish(); else begin();
    }

    static void begin() {
        Config cfg = Config.get();
        if (!cfg.aiEnabled) { chat("ИИ-режим выключен в настройках."); return; }
        WhisperRecognition.ensureModel();
        synchronized (BUF) { n = 0; }
        heard = false;
        startedAt = System.currentTimeMillis();
        listening = true;
        chat("Слушаю вопрос... говори в микрофон (если у тебя «по кнопке», держи её).");
    }

    /** mic frames from Simple Voice Chat (48 kHz); only used while listening */
    static void frame(short[] pcm48k) {
        if (!listening || pcm48k == null || pcm48k.length < 6) return;
        short[] s = Recognition.downsample(pcm48k);
        synchronized (BUF) {
            int k = Math.min(s.length, MAX_SAMPLES - n);
            System.arraycopy(s, 0, BUF, n, k);
            n += k;
        }
        heard = true;
        lastFrameAt = System.currentTimeMillis();
    }

    /** every client tick */
    static void tick() {
        if (!listening) return;
        long now = System.currentTimeMillis();
        if (heard && now - lastFrameAt > 1300) finish();
        else if (now - startedAt > 15000) finish();
        else if (!heard && now - startedAt > 9000) {
            listening = false;
            chat("Не услышал вопрос. Проверь микрофон Simple Voice Chat и попробуй ещё раз.");
        }
    }

    private static void finish() {
        listening = false;
        short[] pcm;
        synchronized (BUF) { pcm = java.util.Arrays.copyOf(BUF, n); n = 0; }
        if (pcm.length < RATE / 2) { chat("Вопрос слишком короткий."); return; }
        chat("Распознаю вопрос...");
        WhisperRecognition.transcribeAsync(pcm, text -> {
            if (text == null || text.isBlank()) { chat("Не удалось разобрать вопрос, попробуй ещё раз."); return; }
            ask(text);
        });
    }

    /** sends a question (typed or recognised) to the AI service and shows the answer */
    static void ask(String question) {
        Config cfg = Config.get();
        chat("Вопрос: " + question);
        Thread t = new Thread(() -> {
            try {
                String answer = null;
                countdown(nextAllowed);
                for (int attempt = 0; attempt < 3; attempt++) {
                    try {
                        answer = request(cfg, question);
                        break;
                    } catch (RateLimit rl) {                    // free service: one reply per ~45 s, wait and ask again
                        if (attempt == 2) throw new IllegalStateException(rl.getMessage());
                        countdown(System.currentTimeMillis() + rl.seconds * 1000L);
                    }
                }
                if (cfg.aiKey == null || cfg.aiKey.isBlank()) nextAllowed = System.currentTimeMillis() + 46000L;
                if (answer == null || answer.isBlank()) { chat("ИИ вернул пустой ответ."); return; }
                answer = answer.replaceAll("[*_`#]", "").replaceAll("\\s+", " ").trim();
                if (answer.length() > 260) answer = answer.substring(0, 257) + "...";
                final String a = answer;
                Minecraft.getInstance().execute(() -> SubtitleManager.sayAi("ИИ: " + a));
            } catch (Throwable e) {
                chat("Ошибка ИИ: " + e.getMessage());
            }
        }, "voicetext-ai");
        t.setDaemon(true);
        t.start();
    }

    private static String request(Config cfg, String question) throws Exception {
        JsonObject body = new JsonObject();
        body.addProperty("model", cfg.aiModel);
        body.addProperty("max_tokens", 700);
        body.addProperty("temperature", 0.6);
        JsonArray msgs = new JsonArray();
        JsonObject sys = new JsonObject();
        sys.addProperty("role", "system");
        sys.addProperty("content", "Ты помощник внутри игры Minecraft. Отвечай на языке вопроса, очень коротко: "
                + "одно-два предложения, не больше 200 символов, без markdown и списков.");
        JsonObject user = new JsonObject();
        user.addProperty("role", "user");
        user.addProperty("content", question);
        msgs.add(sys);
        msgs.add(user);
        body.add("messages", msgs);

        HttpURLConnection c = (HttpURLConnection) URI.create(cfg.aiEndpoint).toURL().openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(45000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        if (!cfg.aiKey.isBlank()) c.setRequestProperty("Authorization", "Bearer " + cfg.aiKey.trim());   // the free default needs no key
        c.setRequestProperty("User-Agent", "voicetext-mod");
        try (OutputStream out = c.getOutputStream()) {
            out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int code = c.getResponseCode();
        InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        String resp = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        if (code == 402 || code == 429) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("[Rr]etry after (\\d+)").matcher(resp);
            int sec = m.find() ? Integer.parseInt(m.group(1)) + 2 : 20;
            throw new RateLimit(Math.min(sec, 70), resp);
        }
        if (code < 200 || code >= 300) {
            String snip = resp.length() > 200 ? resp.substring(0, 200) : resp;
            throw new IllegalStateException("сервис ответил " + code + ": " + snip);
        }
        JsonObject o = JsonParser.parseString(resp).getAsJsonObject();
        return o.getAsJsonArray("choices").get(0).getAsJsonObject()
                .getAsJsonObject("message").get("content").getAsString();
    }
}
