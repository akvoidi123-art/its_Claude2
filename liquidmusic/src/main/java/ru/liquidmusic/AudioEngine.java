package ru.liquidmusic;

import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;

import java.io.IOException;
import java.nio.ShortBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Decodes and mixes the music on its own thread. The mix (48 kHz) goes to two places at once:
 * the player's own speakers through OpenAL, and a queue of 20 ms mono frames for voice chat.
 */
public final class AudioEngine {
    public static final AudioEngine I = new AudioEngine();

    static final int RATE = 48000;
    static final int CHUNK = 960;                 // 20 ms

    private final Object lock = new Object();
    private final List<Stream> streams = new ArrayList<>();
    private Stream main;
    private volatile Track current;
    private volatile boolean playing;
    private volatile List<Track> context = List.of();
    private final ArrayDeque<Track> history = new ArrayDeque<>();
    private final Random rnd = new Random();
    private volatile boolean running;
    private Thread thread;

    private final ConcurrentLinkedQueue<short[]> voiceQ = new ConcurrentLinkedQueue<>();
    private final AtomicInteger voiceSize = new AtomicInteger();
    private volatile long lastVoicePoll;
    private final Local local = new Local();
    private final Spectrum spectrum = new Spectrum();
    private volatile long lastSpeech;         // when somebody was last heard talking
    private volatile float duck = 1f;         // 1 = full volume, lower while somebody talks
    private volatile short[] lastMixed;       // what we last added to the microphone
    private volatile String error;            // shown to the player once
    private volatile long decoded, voicePolls, voiceSent;
    private volatile long lastVoiceSent;
    private boolean reported;

    /** the last problem, or null; reading clears it */
    String takeError() {
        String e = error;
        error = null;
        return e;
    }

    /** one line describing where the sound goes, for the settings page and the log */
    String diagnostics() {
        return "mp3=" + decoded + " speakers=" + (local.tried ? (local.ok ? "ok:" + local.pushed : "FAIL") : "-")
                + " voicechat=" + voicePolls + " sent=" + voiceSent;
    }

    /** says why a file cannot be an MP3, or null if it looks fine */
    private static String wrongFormat(java.nio.file.Path p) {
        try (java.io.InputStream in = java.nio.file.Files.newInputStream(p)) {
            byte[] h = in.readNBytes(12);
            if (h.length < 12) return "empty file";
            String a = new String(h, 0, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
            String b = new String(h, 4, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
            if (b.equals("ftyp")) return "M4A/MP4";
            if (a.equals("OggS")) return "OGG";
            if (a.equals("RIFF")) return "WAV";
            if (a.equals("fLaC")) return "FLAC";
            return null;
        } catch (IOException e) {
            return e.getMessage();
        }
    }

    private AudioEngine() { }

    // ------------------------------------------------------------------ public control

    public Track current() { return current; }
    public boolean isPlaying() { return playing; }
    int localBuffers() { return local.pushed; }
    public List<Track> context() { return context; }

    public long positionMs() {
        Stream m = main;
        return m == null ? 0 : m.baseMs + m.consumed * 1000L / RATE;
    }

    public long durationMs() {
        Track t = current;
        return t == null ? 0 : t.durationMs;
    }

    public void start() {
        if (running) return;
        running = true;
        thread = new Thread(this::loop, "liquid_music-audio");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        running = false;
        synchronized (lock) {
            for (Stream s : streams) s.rd.close();
            streams.clear();
            main = null;
        }
    }

    /** plays a track; ctx is the list that next/previous walk through */
    public boolean play(Track t, List<Track> ctx) {
        return play(t, ctx, 0, true);
    }

    private boolean play(Track t, List<Track> ctx, long startMs, boolean remember) {
        if (t == null) return false;
        String bad = wrongFormat(t.path);
        if (bad != null) {
            error = "Это не MP3 / not an MP3 (" + bad + "): " + t.name;
            LiquidMusic.LOG.warn("{}: {}", t.id, error);
            return false;
        }
        LiquidMusic.LOG.info("Playing {}", t.id);
        reported = false;
        Config cfg = Config.get();
        synchronized (lock) {
            boolean audible = false;
            for (Stream s : streams) if (s.gain > 0.05f) audible = true;
            Stream s;
            try {
                s = new Stream(t, startMs);
            } catch (IOException | RuntimeException e) {
                LiquidMusic.LOG.warn("Cannot open {}", t.path, e);
                error = "Cannot open " + t.name + ": " + e;
                return false;
            }
            float fade = audible ? Math.max(0.05f, cfg.crossfade) : 0.3f;
            for (Stream o : streams) o.fade(0, Math.max(0.05f, cfg.crossfade));
            s.gain = 0;
            s.fade(1, fade);
            streams.add(s);
            if (remember && current != null && current != t) {
                history.push(current);
                while (history.size() > 50) history.removeLast();
            }
            main = s;
            current = t;
            if (ctx != null && !ctx.isEmpty()) context = List.copyOf(ctx);
            playing = true;
        }
        return true;
    }

    public void toggle() {
        synchronized (lock) {
            if (current == null) {
                List<Track> all = Library.tracks();
                if (!all.isEmpty()) play(all.get(0), all);
                return;
            }
            if (playing) {
                playing = false;
                for (Stream s : streams) s.fade(0, 0.18f);
            } else if (main == null || main.finished()) {
                play(current, context, 0, false);
            } else {
                playing = true;
                main.fade(1, 0.18f);
            }
        }
    }

    public void next() {
        Track n = pickNext(false);
        if (n != null) play(n, null);
    }

    public void prev() {
        if (positionMs() > 3000) { seek(0); return; }
        Track p = history.isEmpty() ? null : history.pop();
        if (p == null) {
            List<Track> ctx = context.isEmpty() ? Library.tracks() : context;
            int i = ctx.indexOf(current);
            if (!ctx.isEmpty()) p = ctx.get(i <= 0 ? ctx.size() - 1 : i - 1);
        }
        if (p != null) play(p, null, 0, false);
    }

    public void seek(long ms) {
        synchronized (lock) {
            if (main == null) return;
            try {
                main.seekTo(Math.max(0, ms));
            } catch (IOException e) {
                LiquidMusic.LOG.warn("Seek failed", e);
            }
        }
    }

    private Track pickNext(boolean auto) {
        List<Track> ctx = context.isEmpty() ? Library.tracks() : context;
        if (ctx.isEmpty()) return null;
        Config cfg = Config.get();
        if (auto && cfg.repeat == 2) return current;
        if (cfg.shuffle && ctx.size() > 1) {
            Track n;
            do { n = ctx.get(rnd.nextInt(ctx.size())); } while (n == current);
            return n;
        }
        int ni = ctx.indexOf(current) + 1;
        if (ni >= ctx.size()) {
            if (cfg.repeat == 1 || !auto) ni = 0; else return null;
        }
        return ctx.get(ni);
    }

    // ------------------------------------------------------------------ voice chat side

    /** next 20 ms mono frame (960 samples, 48 kHz) for voice chat, or null if there is none */
    public short[] pollVoice() {
        lastVoicePoll = System.nanoTime();
        voicePolls++;
        short[] f = voiceQ.poll();
        if (f != null) {
            voiceSize.decrementAndGet();
            float d = duck;
            if (d < 0.999f) for (int i = 0; i < f.length; i++) f[i] = (short) (f[i] * d);
            voiceSent++;
            lastVoiceSent = System.nanoTime();
        }
        lastMixed = f;
        return f;
    }

    /** somebody else is talking in voice chat */
    void heard(short[] audio) {
        if (loud(audio, null)) lastSpeech = System.nanoTime();
    }

    /** the outgoing frame: microphone plus our music; what is left without the music is the player */
    void sending(short[] audio) {
        if (loud(audio, lastMixed)) lastSpeech = System.nanoTime();
        lastMixed = null;
    }

    private static boolean loud(short[] audio, short[] without) {
        if (audio == null || audio.length == 0) return false;
        double sum = 0;
        for (int i = 0; i < audio.length; i++) {
            double v = audio[i] - (without != null && i < without.length ? without[i] : 0);
            sum += v * v;
        }
        return Math.sqrt(sum / audio.length) > 500;
    }

    float duckLevel() { return duck; }

    float[] spectrum() { return spectrum.levels(); }

    private boolean voiceAlive() {
        return System.nanoTime() - lastVoicePoll < 1_000_000_000L;
    }

    /** translation key that says whether the music is reaching voice chat right now */
    String voiceStatus() {
        if (!Config.get().voice) return "vc_off";
        if (!voiceAlive()) return "vc_no_mic";
        return System.nanoTime() - lastVoiceSent < 1_000_000_000L ? "vc_sending" : "vc_ready";
    }

    /** how many times the speaker output had to be rebuilt, for tests */
    int localRebuilds() { return local.rebuilds; }

    // ------------------------------------------------------------------ mixer thread

    private boolean active() {
        synchronized (lock) {
            if (playing) return true;
            for (Stream s : streams) if (s.gain > 0) return true;
            return false;
        }
    }

    private void loop() {
        float[] mix = new float[CHUNK * 2];
        final long chunkNs = 20_000_000L, leadNs = 140_000_000L;
        long due = System.nanoTime();             // when the next chunk is meant to be heard
        while (running) {
            try {
                if (!active()) {
                    Thread.sleep(25);
                    due = System.nanoTime();
                    continue;
                }
                long now = System.nanoTime();
                if (due < now - 250_000_000L) due = now;       // we stalled: do not rush to catch up
                if (due > now + leadNs) { Thread.sleep(4); continue; }
                due += chunkNs;                                // the clock, not the device, sets the pace
                Config c = Config.get();
                boolean localOn = c.local && local.usable();
                boolean voiceOn = c.voice && voiceAlive();

                Track ended = produce(mix);
                Stream m = main;
                if (!reported && m != null && m.consumed > RATE * 3L) {
                    reported = true;
                    LiquidMusic.LOG.info("Sound check: {} volume={} master={}", diagnostics(), c.localVolume, masterVolume());
                }
                if (ended != null && m != null && m.consumed == 0) error = "MP3 не читается / cannot decode: " + ended.name;

                if (c.hud || c.beat) spectrum.add(mix, CHUNK, due - 20_000_000L);
                boolean talking = c.duck && now - lastSpeech < 700_000_000L;
                duck += ((talking ? 0.25f : 1f) - duck) * (talking ? 0.25f : 0.05f);
                if (localOn) local.push(mix, c.localVolume * masterVolume() * duck);
                if (voiceOn) offerVoice(mix, c.voiceVolume);
                if (ended != null) {
                    Track n = pickNext(true);
                    if (n == null || !play(n, null)) { playing = false; synchronized (lock) { if (main != null) main.fade(0, 0.1f); } }
                }
            } catch (InterruptedException e) {
                return;
            } catch (Throwable t) {
                LiquidMusic.LOG.warn("Audio loop error", t);
                error = "Audio: " + t;
                try { Thread.sleep(200); } catch (InterruptedException e) { return; }
            }
        }
    }

    /** mixes one chunk of all streams into out; returns the track that just finished, if any */
    private Track produce(float[] out) {
        Arrays.fill(out, 0f);
        Track ended = null;
        synchronized (lock) {
            for (Iterator<Stream> it = streams.iterator(); it.hasNext(); ) {
                Stream s = it.next();
                s.mix(out, CHUNK);
                if (s != main && s.target == 0 && s.gain <= 0) {
                    s.rd.close();
                    it.remove();
                } else if (s == main && s.finished() && playing) {
                    ended = s.track;
                }
            }
        }
        return ended;
    }

    private void offerVoice(float[] mix, float vol) {
        short[] f = new short[CHUNK];
        for (int i = 0; i < CHUNK; i++) {
            float v = (mix[i * 2] + mix[i * 2 + 1]) * 0.5f * vol;
            f[i] = (short) Math.max(-32768, Math.min(32767, Math.round(v * 32767f)));
        }
        voiceQ.add(f);
        if (voiceSize.incrementAndGet() > 12) {
            if (voiceQ.poll() != null) voiceSize.decrementAndGet();
        }
    }

    private static float masterVolume() {
        try {
            Minecraft mc = Minecraft.getInstance();
            return mc.options == null ? 1f : mc.options.getSoundSourceVolume(SoundSource.MASTER);
        } catch (Throwable t) {
            return 1f;
        }
    }

    // ------------------------------------------------------------------ one playing track

    private static final class Stream {
        final Track track;
        final Mp3Reader rd;
        float[] in = new float[8192];     // interleaved stereo input frames at the file's own rate
        int inFrames;
        double ph;                        // read position inside `in`, in input frames
        int srcRate = 44100;
        boolean decodeDone;
        long consumed;                    // output frames produced since baseMs
        long baseMs;
        float gain, target = 1, step = 1f / (0.3f * RATE);

        Stream(Track t, long startMs) throws IOException {
            this.track = t;
            this.rd = new Mp3Reader(t.path);
            if (startMs > 0) { rd.seek(startMs); baseMs = startMs; }
        }

        void fade(float to, float sec) {
            target = to;
            step = 1f / (Math.max(0.02f, sec) * RATE);
        }

        void seekTo(long ms) throws IOException {
            rd.seek(ms);
            inFrames = 0;
            ph = 0;
            decodeDone = false;
            baseMs = ms;
            consumed = 0;
        }

        boolean finished() { return decodeDone && inFrames - ph < 2; }

        private void fill(int needFrames) {
            while (!decodeDone && inFrames - ph < needFrames) {
                short[] pcm = rd.next();
                if (pcm == null) { decodeDone = true; break; }
                srcRate = rd.sampleRate;
                int ch = rd.channels;
                int n = pcm.length / ch;
                if ((inFrames + n) * 2 > in.length) in = Arrays.copyOf(in, Math.max(in.length * 2, (inFrames + n) * 2));
                for (int i = 0; i < n; i++) {
                    float l = pcm[i * ch] / 32768f;
                    float r = ch > 1 ? pcm[i * ch + 1] / 32768f : l;
                    in[(inFrames + i) * 2] = l;
                    in[(inFrames + i) * 2 + 1] = r;
                }
                inFrames += n;
                I.decoded++;
            }
        }

        void mix(float[] out, int frames) {
            if (gain <= 0 && target <= 0) return;      // silent: the file position stays where it is
            double ratio = srcRate / (double) RATE;
            fill((int) (frames * ratio) + 4);
            ratio = srcRate / (double) RATE;
            int i = 0;
            for (; i < frames; i++) {
                int p = (int) ph;
                if (p + 1 >= inFrames) break;
                float fr = (float) (ph - p);
                float l = in[p * 2] * (1 - fr) + in[(p + 1) * 2] * fr;
                float r = in[p * 2 + 1] * (1 - fr) + in[(p + 1) * 2 + 1] * fr;
                if (gain < target) gain = Math.min(target, gain + step);
                else if (gain > target) gain = Math.max(target, gain - step);
                float g = gain * gain * (3 - 2 * gain);
                out[i * 2] += l * g;
                out[i * 2 + 1] += r * g;
                ph += ratio;
            }
            consumed += i;
            int drop = (int) ph;
            if (drop > 0) {
                int keep = Math.max(0, inFrames - drop);
                System.arraycopy(in, drop * 2, in, 0, keep * 2);
                inFrames = keep;
                ph -= drop;
            }
        }
    }

    // ------------------------------------------------------------------ speakers (OpenAL)

    private static final class Local {
        private int source;
        private final ArrayDeque<Integer> free = new ArrayDeque<>();
        private int queued;
        private boolean tried, ok;
        private ShortBuffer sb;
        private final java.util.List<Integer> owned = new ArrayList<>();

        volatile int pushed;              // buffers sent to the speakers, for tests
        volatile int rebuilds;

        // written into our source: after the game restarts its sound system the same id may belong
        // to one of the game's sources, and this is how we tell them apart
        private static final float MARK = 12345.25f;
        private long context;
        private long retryAt, lastPush, lastProgress;

        private boolean stillOurs() {
            return ALC10.alcGetCurrentContext() == context && AL10.alIsSource(source)
                    && AL10.alGetSourcef(source, AL10.AL_MAX_DISTANCE) == MARK;
        }

        /** forgets the source; it is rebuilt on the next chunk */
        private void reset(boolean delete) {
            if (delete) {
                AL10.alSourceStop(source);
                AL10.alSourcei(source, AL10.AL_BUFFER, 0);
                AL10.alDeleteSources(source);
                for (int b : owned) AL10.alDeleteBuffers(b);
                AL10.alGetError();
            }
            tried = false;
            free.clear();
            owned.clear();
            queued = 0;
            rebuilds++;
        }

        boolean usable() {
            // the game recreates its sound system when the output device changes (headphones off, etc.)
            if (tried && ok && !stillOurs()) reset(false);
            if (tried && !ok && System.nanoTime() > retryAt) tried = false;
            if (!tried) {
                tried = true;
                try {
                    context = ALC10.alcGetCurrentContext();
                    if (context == 0) throw new IllegalStateException("no sound device");
                    AL10.alGetError();          // forget errors left by the game, they are not ours
                    source = AL10.alGenSources();
                    AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
                    AL10.alSource3f(source, AL10.AL_POSITION, 0, 0, 0);
                    AL10.alSourcef(source, AL10.AL_ROLLOFF_FACTOR, 0);
                    AL10.alSourcef(source, AL10.AL_MAX_DISTANCE, MARK);
                    lastPush = 0;
                    owned.clear();
                    for (int i = 0; i < 12; i++) owned.add(AL10.alGenBuffers());
                    free.addAll(owned);
                    sb = BufferUtils.createShortBuffer(CHUNK * 2);
                    ok = AL10.alGetError() == AL10.AL_NO_ERROR;
                } catch (Throwable t) {
                    LiquidMusic.LOG.warn("Local playback through OpenAL is not available", t);
                    ok = false;
                }
                if (!ok) retryAt = System.nanoTime() + 2_000_000_000L;
            }
            return ok;
        }

        int queued() {
            reclaim();
            return queued;
        }

        private void reclaim() {
            int done = AL10.alGetSourcei(source, AL10.AL_BUFFERS_PROCESSED);
            if (done > 0) lastProgress = System.nanoTime();
            while (done-- > 0) {
                free.add(AL10.alSourceUnqueueBuffers(source));
                queued--;
            }
        }

        void push(float[] mix, float gain) {
            try {
                long now = System.nanoTime();
                if (now - lastPush > 500_000_000L) lastProgress = now;   // first chunk, or after a pause
                lastPush = now;
                reclaim();
                // the device can die without the game noticing: nothing gets played any more
                if (queued >= 3 && now - lastProgress > 1_500_000_000L) {
                    reset(true);
                    return;
                }
                // a source that ran dry is STOPPED and reports every queued buffer as already played,
                // so it has to be rewound before new buffers can pile up and playback can start again
                if (AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) == AL10.AL_STOPPED) {
                    AL10.alSourceRewind(source);
                    AL10.alSourcei(source, AL10.AL_BUFFER, 0);
                    free.clear();
                    free.addAll(owned);
                    queued = 0;
                }
                if (free.isEmpty()) return;
                int b = free.poll();
                sb.clear();
                for (int i = 0; i < CHUNK * 2; i++) {
                    sb.put((short) Math.max(-32768, Math.min(32767, Math.round(mix[i] * 32767f))));
                }
                sb.flip();
                AL10.alBufferData(b, AL10.AL_FORMAT_STEREO16, sb, RATE);
                AL10.alSourceQueueBuffers(source, b);
                queued++;
                pushed++;
                AL10.alSourcef(source, AL10.AL_GAIN, gain);
                if (queued >= 3 && AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING) {
                    AL10.alSourcePlay(source);
                }
            } catch (Throwable t) {
                LiquidMusic.LOG.warn("OpenAL error, retrying local playback", t);
                ok = false;
                retryAt = System.nanoTime() + 2_000_000_000L;
            }
        }
    }
}
