package ru.liquidmusic;

import com.mojang.blaze3d.platform.NativeImage;

/** Turns a raw cover picture into a small square texture with rounded corners. */
final class Covers {
    static final int SIZE = 192;

    private Covers() { }

    static NativeImage prepare(byte[] data) {
        NativeImage src = null;
        try {
            try {
                src = NativeImage.read(data);
            } catch (Throwable notPng) {                // the game reads only PNG, JPEG goes through Java
                src = viaJava(data);
            }
            int w = src.getWidth(), h = src.getHeight();
            int side = Math.min(w, h);
            int ox = (w - side) / 2, oy = (h - side) / 2;
            NativeImage out = new NativeImage(SIZE, SIZE, false);
            double rad = SIZE * 0.18;
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    double cov = coverage(x + 0.5, y + 0.5, rad);
                    if (cov <= 0) { out.setPixel(x, y, 0); continue; }
                    // average of four source samples for a smoother downscale
                    int a = 0, r = 0, g = 0, b = 0;
                    for (int k = 0; k < 4; k++) {
                        double fx = (x + (k & 1) * 0.5 + 0.25) / SIZE, fy = (y + (k >> 1) * 0.5 + 0.25) / SIZE;
                        int sx = Math.min(w - 1, ox + (int) (fx * side)), sy = Math.min(h - 1, oy + (int) (fy * side));
                        int p = src.getPixel(sx, sy);
                        a += (p >>> 24) & 255; r += (p >> 16) & 255; g += (p >> 8) & 255; b += p & 255;
                    }
                    int alpha = (int) ((a / 4) * cov);
                    out.setPixel(x, y, (alpha << 24) | ((r / 4) << 16) | ((g / 4) << 8) | (b / 4));
                }
            }
            return out;
        } catch (Throwable t) {
            return null;
        } finally {
            if (src != null) src.close();
        }
    }

    private static NativeImage viaJava(byte[] data) throws java.io.IOException {
        javax.imageio.ImageIO.setUseCache(false);
        java.awt.image.BufferedImage b = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(data));
        if (b == null || (long) b.getWidth() * b.getHeight() > 40_000_000L) throw new java.io.IOException("unreadable picture");
        NativeImage out = new NativeImage(b.getWidth(), b.getHeight(), false);
        for (int y = 0; y < b.getHeight(); y++)
            for (int x = 0; x < b.getWidth(); x++) out.setPixel(x, y, b.getRGB(x, y));
        return out;
    }

    /** 0..1 coverage of a pixel centre by a rounded square of the given radius */
    private static double coverage(double x, double y, double r) {
        double s = SIZE;
        double dx = Math.max(Math.max(r - x, x - (s - r)), 0);
        double dy = Math.max(Math.max(r - y, y - (s - r)), 0);
        double d = Math.sqrt(dx * dx + dy * dy) - r;
        return Math.max(0, Math.min(1, 0.5 - d));
    }
}
