package ru.liquidmusic;

import java.util.ArrayDeque;

/** Loudness of a few frequency bands of the music, for the equalizer on screen. */
final class Spectrum {
    static final int BARS = 9;
    private static final double[] EDGES = {60, 130, 250, 420, 700, 1200, 2200, 4000, 7000, 12000};

    private record Frame(long heardAt, float[] level) { }

    private final ArrayDeque<Frame> queue = new ArrayDeque<>();
    private float[] now = new float[BARS];
    private long nowAt;

    /** analyses one stereo chunk that will be heard at the given System.nanoTime() */
    synchronized void add(float[] mix, int frames, long heardAt) {
        float[] out = new float[BARS];
        for (int b = 0; b < BARS; b++) {
            double sum = 0;
            for (int s = 0; s < 3; s++) {
                double f = EDGES[b] * Math.pow(EDGES[b + 1] / EDGES[b], (s + 0.5) / 3);
                double c = 2 * Math.cos(2 * Math.PI * f / AudioEngine.RATE), q1 = 0, q2 = 0;
                for (int i = 0; i < frames; i++) {
                    double q = c * q1 - q2 + (mix[i * 2] + mix[i * 2 + 1]) * 0.5;
                    q2 = q1;
                    q1 = q;
                }
                double mag = Math.sqrt(Math.max(0, q1 * q1 + q2 * q2 - c * q1 * q2)) * 2 / frames;
                sum = Math.max(sum, mag);
            }
            // decibels, with the quieter high bands lifted so they move too
            double db = 20 * Math.log10(sum + 1e-6) + b * 2.2;
            out[b] = (float) Math.max(0, Math.min(1, (db + 48) / 40));
        }
        queue.add(new Frame(heardAt, out));
        while (queue.size() > 32) queue.removeFirst();
    }

    /** the levels (0..1) of what is audible right now */
    synchronized float[] levels() {
        long t = System.nanoTime();
        while (!queue.isEmpty() && queue.peekFirst().heardAt <= t) {
            now = queue.removeFirst().level;
            nowAt = t;
        }
        return t - nowAt > 200_000_000L ? new float[BARS] : now;
    }
}
