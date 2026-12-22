package ru.liquidmusic;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;

import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Streams an MP3 file frame by frame as interleaved 16-bit PCM (pure java, no javax.sound). */
final class Mp3Reader implements Closeable {
    private final Path path;
    private Bitstream bs;
    private Decoder dec;
    int sampleRate = 44100;
    int channels = 2;
    boolean eof;
    private int errors;

    Mp3Reader(Path path) throws IOException {
        this.path = path;
        open();
    }

    private void open() throws IOException {
        close();
        bs = new Bitstream(new BufferedInputStream(Files.newInputStream(path), 1 << 16));
        dec = new Decoder();
        eof = false;
        errors = 0;
    }

    /** next decoded frame (interleaved samples) or null at the end of the file */
    short[] next() {
        while (!eof) {
            try {
                Header h = bs.readFrame();
                if (h == null) { eof = true; return null; }
                SampleBuffer out = (SampleBuffer) dec.decodeFrame(h, bs);
                sampleRate = h.frequency();
                channels = h.mode() == Header.SINGLE_CHANNEL ? 1 : 2;
                short[] pcm = Arrays.copyOf(out.getBuffer(), out.getBufferLength());
                bs.closeFrame();
                errors = 0;
                return pcm;
            } catch (Throwable t) {
                try { bs.closeFrame(); } catch (Throwable ignored) { }
                if (++errors > 40) eof = true;
            }
        }
        return null;
    }

    /** jump to a time in the file (frames before it are skipped without decoding) */
    void seek(long ms) throws IOException {
        open();
        double acc = 0;
        try {
            while (acc < ms) {
                Header h = bs.readFrame();
                if (h == null) { eof = true; break; }
                acc += h.ms_per_frame();
                bs.closeFrame();
            }
        } catch (Throwable t) {
            eof = true;
        }
    }

    /** length of the file in milliseconds (reads only frame headers) */
    static long duration(Path path) {
        try (java.io.InputStream in = new BufferedInputStream(Files.newInputStream(path), 1 << 16)) {
            Bitstream b = new Bitstream(in);
            double ms = 0;
            Header h;
            while ((h = b.readFrame()) != null) {
                ms += h.ms_per_frame();
                b.closeFrame();
            }
            return (long) ms;
        } catch (Throwable t) {
            return 0;
        }
    }

    @Override
    public void close() {
        if (bs != null) {
            try { bs.close(); } catch (Throwable ignored) { }
            bs = null;
        }
    }
}
