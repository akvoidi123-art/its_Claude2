package ru.akvrec;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import javax.sound.sampled.*;
import java.io.*;
import java.nio.*;
import java.nio.file.*;

/** shows a screenshot, or plays a recording through ffmpeg */
public class ViewScreen extends Screen {
    private static final int VW = 854, VH = 480;
    private static final Identifier ID = Identifier.fromNamespaceAndPath("akvrec", "gen/view");

    private final Screen parent;
    private final Path file;
    private final boolean video;
    private final int length;
    private DynamicTexture tex;
    private int tw = VW, th = VH;
    private volatile int[] frame;
    private volatile int run;
    private volatile Process vp, ap;
    private double position;
    private long startedAt;
    private boolean playing;

    ViewScreen(Screen parent, Path file) {
        super(Component.literal("Просмотр"));
        this.parent = parent;
        this.file = file;
        video = file.toString().endsWith(".mp4");
        length = video ? MenuScreen.length(file) : 0;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        if (tex != null) return;
        try {
            NativeImage img;
            if (video) img = new NativeImage(VW, VH, true);
            else try (InputStream in = Files.newInputStream(file)) { img = NativeImage.read(in); }
            tw = img.getWidth();
            th = img.getHeight();
            tex = new DynamicTexture(() -> "akvrec view", img);
            minecraft.getTextureManager().register(ID, tex);
            if (video) play(0);
        } catch (IOException e) { AkvRec.LOG.error("view", e); }
    }

    private double now() { return playing ? position + (System.nanoTime() - startedAt) / 1e9 : position; }

    private void stop() {
        position = now();
        playing = false;
        run++;
        if (vp != null) vp.destroy();
        if (ap != null) ap.destroy();
    }

    private void play(double from) {
        stop();
        if (Ff.path() == null) return;
        position = from;
        startedAt = System.nanoTime();
        playing = true;
        int me = run;
        String at = String.valueOf(from);
        Thread v = new Thread(() -> {
            try {
                Process p = new ProcessBuilder(Ff.path(), "-loglevel", "quiet", "-ss", at, "-i", file.toString(), "-an", "-vf",
                        "fps=30,scale=854:480:force_original_aspect_ratio=decrease,pad=854:480:(ow-iw)/2:(oh-ih)/2",
                        "-f", "rawvideo", "-pix_fmt", "rgba", "-").redirectError(ProcessBuilder.Redirect.DISCARD).start();
                vp = p;
                byte[] raw = new byte[VW * VH * 4];
                long t0 = System.nanoTime(), n = 0;
                InputStream in = p.getInputStream();
                while (run == me && in.readNBytes(raw, 0, raw.length) == raw.length) {
                    long wait = t0 + n++ * 1_000_000_000L / 30 - System.nanoTime();
                    if (wait > 0) Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000));
                    int[] px = new int[VW * VH];
                    ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(px);
                    frame = px;                                 // ABGR
                }
                p.destroy();
            } catch (Exception e) { AkvRec.LOG.warn("video", e); }
        }, "akvrec-play-video");
        Thread a = new Thread(() -> {
            try {
                Process p = new ProcessBuilder(Ff.path(), "-loglevel", "quiet", "-ss", at, "-i", file.toString(), "-vn",
                        "-f", "s16le", "-ar", "48000", "-ac", "2", "-").redirectError(ProcessBuilder.Redirect.DISCARD).start();
                ap = p;
                AudioFormat f = new AudioFormat(48000, 16, 2, true, false);
                try (SourceDataLine line = AudioSystem.getSourceDataLine(f)) {
                    line.open(f, 19200);
                    line.start();
                    byte[] b = new byte[3840];
                    for (int n; run == me && (n = p.getInputStream().readNBytes(b, 0, b.length)) > 0; ) line.write(b, 0, n & ~3);
                    if (run == me) line.drain();
                }
                p.destroy();
            } catch (Exception e) { AkvRec.LOG.warn("sound", e); }
        }, "akvrec-play-audio");
        v.setDaemon(true);
        a.setDaemon(true);
        v.start();
        a.start();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0xC0000000);
        int[] px = frame;
        if (px != null && tex != null) {
            frame = null;
            NativeImage img = tex.getPixels();
            for (int i = 0; i < px.length; i++) img.setPixelABGR(i % VW, i / VW, px[i] | 0xFF000000);
            tex.upload();
        }
        float s = Math.min((width - 20f) / tw, (height - 60f) / th);
        int w = Math.round(tw * s), h = Math.round(th * s), x = (width - w) / 2, y = 8;
        Ui.glass(g, x - 4, y - 4, w + 8, h + 8, 8, 1);
        if (tex != null) g.blit(RenderPipelines.GUI_TEXTURED, ID, x, y, 0f, 0f, w, h, tw, th, tw, th);

        if (video) {
            double t = Math.min(now(), length);
            if (playing && length > 0 && now() > length + 1) { stop(); position = 0; }
            g.fill(20, height - 40, width - 20, height - 36, 0x80FFFFFF);
            g.fill(20, height - 40, 20 + (int) ((width - 40) * (length == 0 ? 0 : t / length)), height - 36, Ui.argb(Ui.ACCENTS[Ui.theme()], 1));
            Ui.text(g, Ui.time((int) t) + " / " + Ui.time(length), 20, height - 30, Ui.WHITE);
        }
        String[] names = {"Назад", video ? (playing ? "Пауза" : "Смотреть") : "Папка", "Удалить"};
        for (int i = 0; i < 3; i++) {
            int bx = width / 2 - 110 + i * 76;
            Ui.rr(g, bx, height - 26, 68, 20, 7, i == 2 ? Ui.argb(Ui.RED, 0.7f) : 0x50FFFFFF);
            Ui.center(g, names[i], bx + 34, height - 20, Ui.WHITE);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
        double x = e.x(), y = e.y();
        if (video && y >= height - 45 && y < height - 31 && length > 0) play(Math.max(0, Math.min(1, (x - 20) / (width - 40))) * length);
        if (y >= height - 26 && y < height - 6) {
            int i = (int) Math.floor((x - (width / 2 - 110)) / 76);
            if (i == 0) minecraft.setScreen(parent);
            else if (i == 1) {
                if (!video) net.minecraft.util.Util.getPlatform().openPath(Config.videos());
                else if (playing) stop();
                else play(position);
            } else if (i == 2) delete();
        }
        return true;
    }

    private void delete() {
        stop();
        String n = file.getFileName().toString(), base = n.substring(0, n.lastIndexOf('.'));
        try {
            Files.deleteIfExists(file);
            Files.deleteIfExists(file.resolveSibling(base + ".len"));
            Files.deleteIfExists(file.resolveSibling(base + ".thumb.png"));
        } catch (IOException e) { AkvRec.toast("Файл занят, попробуй ещё раз"); }
        minecraft.setScreen(parent);
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (e.key() == 256) minecraft.setScreen(parent);
        return true;
    }

    @Override
    public void removed() {
        stop();
        minecraft.getTextureManager().release(ID);
        tex = null;
    }
}
