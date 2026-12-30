package ru.itemlook;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import javax.imageio.ImageIO;
import javax.imageio.stream.ImageInputStream;

/** Picture helpers: reading PNG/JPG/GIF, scaling, masks and tinting. */
final class Art {
    private Art() { }

    static BufferedImage res(String name) {
        try (InputStream in = ItemLook.res(name)) { return ImageIO.read(in); }
        catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static org.w3c.dom.Node gifNode(org.w3c.dom.Node root, String name) {
        if (root == null) return null;
        if (name.equals(root.getNodeName())) return root;
        for (org.w3c.dom.Node child = root.getFirstChild(); child != null; child = child.getNextSibling()) {
            org.w3c.dom.Node found = gifNode(child, name);
            if (found != null) return found;
        }
        return null;
    }

    private static int gifInt(org.w3c.dom.Node root, String nodeName, String attribute, int fallback) {
        org.w3c.dom.Node node = gifNode(root, nodeName);
        if (node == null || node.getAttributes() == null || node.getAttributes().getNamedItem(attribute) == null)
            return fallback;
        try { return Integer.parseInt(node.getAttributes().getNamedItem(attribute).getNodeValue()); }
        catch (NumberFormatException ignored) { return fallback; }
    }

    /** Decode GIF sub-frames using their offsets and disposal rules before exporting full frames. */
    static java.util.List<BufferedImage> readFrames(Path f) throws IOException {
        var out = new ArrayList<BufferedImage>();
        try (ImageInputStream in = ImageIO.createImageInputStream(f.toFile())) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw new IOException("not an image");
            var reader = readers.next();
            try {
                reader.setInput(in, false, false);
                boolean gif = reader.getFormatName().equalsIgnoreCase("gif");
                if (!gif) {
                    BufferedImage image = reader.read(0);
                    if (image != null) out.add(scale(image, 128, false));
                    return out;
                }

                javax.imageio.metadata.IIOMetadata streamMetadata = reader.getStreamMetadata();
                org.w3c.dom.Node streamRoot = streamMetadata == null ? null
                        : streamMetadata.getAsTree("javax_imageio_gif_stream_1.0");
                int width = gifInt(streamRoot, "LogicalScreenDescriptor", "logicalScreenWidth", -1);
                int height = gifInt(streamRoot, "LogicalScreenDescriptor", "logicalScreenHeight", -1);
                int count = Math.min(60, reader.getNumImages(true));
                if (width <= 0 || height <= 0) {
                    BufferedImage first = reader.read(0);
                    width = first.getWidth(); height = first.getHeight();
                }
                BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                java.awt.Rectangle previousRect = null;
                String previousDisposal = "none";
                BufferedImage previousCanvas = null;

                for (int i = 0; i < count; i++) {
                    if (i > 0 && previousRect != null) {
                        if ("restoreToBackgroundColor".equals(previousDisposal)) {
                            Graphics2D clear = canvas.createGraphics();
                            clear.setComposite(java.awt.AlphaComposite.Clear);
                            clear.fillRect(previousRect.x, previousRect.y, previousRect.width, previousRect.height);
                            clear.dispose();
                        } else if ("restoreToPrevious".equals(previousDisposal) && previousCanvas != null) {
                            canvas = previousCanvas;
                        }
                    }

                    javax.imageio.metadata.IIOMetadata metadata = reader.getImageMetadata(i);
                    org.w3c.dom.Node root = metadata.getAsTree("javax_imageio_gif_image_1.0");
                    int left = gifInt(root, "ImageDescriptor", "imageLeftPosition", 0);
                    int top = gifInt(root, "ImageDescriptor", "imageTopPosition", 0);
                    BufferedImage frame = reader.read(i);
                    java.awt.Rectangle rect = new java.awt.Rectangle(left, top, frame.getWidth(), frame.getHeight());
                    String disposal = "none";
                    org.w3c.dom.Node control = gifNode(root, "GraphicControlExtension");
                    if (control != null && control.getAttributes() != null
                            && control.getAttributes().getNamedItem("disposalMethod") != null)
                        disposal = control.getAttributes().getNamedItem("disposalMethod").getNodeValue();

                    previousCanvas = "restoreToPrevious".equals(disposal) ? copyImage(canvas) : null;
                    Graphics2D draw = canvas.createGraphics();
                    draw.setComposite(java.awt.AlphaComposite.SrcOver);
                    draw.drawImage(frame, left, top, null);
                    draw.dispose();
                    out.add(scale(copyImage(canvas), 128, false));
                    previousRect = rect;
                    previousDisposal = disposal;
                }
            } finally {
                reader.dispose();
            }
        }
        return out;
    }

    private static BufferedImage copyImage(BufferedImage source) {
        BufferedImage copy = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = copy.createGraphics();
        graphics.drawImage(source, 0, 0, null);
        graphics.dispose();
        return copy;
    }

    static BufferedImage scale(BufferedImage src, int size, boolean fill) {
        var out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        float a = size / (float) src.getWidth(), b = size / (float) src.getHeight();
        float k = fill ? Math.max(a, b) : Math.min(a, b);
        int w = Math.max(1, Math.round(src.getWidth() * k)), h = Math.max(1, Math.round(src.getHeight() * k));
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, (size - w) / 2, (size - h) / 2, w, h, null);
        g.dispose();
        return out;
    }

    private static boolean solid(BufferedImage m, int x, int y) {
        return x >= 0 && y >= 0 && x < m.getWidth() && y < m.getHeight() && (m.getRGB(x, y) >>> 24) >= 128;
    }

    private static boolean edge(BufferedImage m, int x, int y) {
        for (int dx = -3; dx <= 3; dx += 3) for (int dy = -3; dy <= 3; dy += 3)
            if (!solid(m, x + dx, y + dy)) return true;
        return false;
    }

    static int mix(int a, int b, double k) {
        int r = 0;
        for (int sh = 0; sh <= 16; sh += 8) r |= (int) (((a >> sh) & 255) * (1 - k) + ((b >> sh) & 255) * k) << sh;
        return r | (a & 0xFF000000);
    }

    /**
     * Builds a vertical strip of square frames. mask is a res picture name or null,
     * gold puts a golden background behind it, glass adds the totem shine and rim.
     */
    static BufferedImage strip(java.util.List<BufferedImage> frames, int size, String mask, boolean fill, boolean gold, boolean glass) {
        BufferedImage out = new BufferedImage(size, size * frames.size(), BufferedImage.TYPE_INT_ARGB);
        BufferedImage m = mask == null ? null : scale(res(mask + ".png"), size, false);
        for (int i = 0; i < frames.size(); i++) {
            BufferedImage f = scale(frames.get(i), size, fill);
            for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
                int c = f.getRGB(x, y);
                if (m != null) {
                    if (!solid(m, x, y)) c = 0;
                    else if (gold) c = mix(0xFFFFCD3C, c, (c >>> 24) / 255.0) | 0xFF000000;
                    else if (glass) {
                        if (Math.hypot(x - size / 2.0, y + size * .45) < size * .8) c = mix(c, 0xFFFFFFFF, .22);
                        if (edge(m, x, y)) c = 0xFFE1F2FF;
                    }
                }
                out.setRGB(x, i * size + y, c);
            }
        }
        return out;
    }

    private static double light(int p) {
        return (.2126 * ((p >> 16) & 255) + .7152 * ((p >> 8) & 255) + .0722 * (p & 255)) / 255;
    }

    /**
     * Recolour keeping the texture: every pixel takes the chosen colour with its own brightness,
     * measured against the average of the picture, so dark and light materials both keep their detail.
     */
    static BufferedImage tint(BufferedImage source, int tint) {
        if ((tint & 0xFFFFFF) == 0xFFFFFF) return source;
        double sum = 0;
        int count = 0;
        for (int y = 0; y < source.getHeight(); y++) for (int x = 0; x < source.getWidth(); x++) {
            int p = source.getRGB(x, y);
            if ((p >>> 24) > 20) { sum += light(p); count++; }
        }
        double mean = count == 0 ? .5 : sum / count;
        BufferedImage out = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < source.getHeight(); y++) for (int x = 0; x < source.getWidth(); x++) {
            int p = source.getRGB(x, y);
            double d = (light(p) - mean) * 1.5;          // detail around the average
            int color = 0;
            for (int sh = 16; sh >= 0; sh -= 8) {
                double c = (tint >> sh) & 255;
                double v = d < 0 ? c * Math.max(.12, .82 + d * 1.4) : c * .82 + (255 - c * .82) * Math.min(.85, d * 1.3);
                color |= (int) Math.max(0, Math.min(255, v)) << sh;
            }
            out.setRGB(x, y, (p & 0xFF000000) | color);
        }
        return out;
    }

    static BufferedImage purple(BufferedImage in) {
        BufferedImage out = new BufferedImage(in.getWidth(), in.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < in.getHeight(); y++) for (int x = 0; x < in.getWidth(); x++) {
            int c = in.getRGB(x, y);
            double l = (((c >> 16) & 255) * .3 + ((c >> 8) & 255) * .59 + (c & 255) * .11) / 255;
            int p = l < .5 ? mix(0xFF280046, 0xFFA03CE6, l * 2) : mix(0xFFA03CE6, 0xFFF5D7FF, l * 2 - 1);
            out.setRGB(x, y, (p & 0xFFFFFF) | (c & 0xFF000000));
        }
        return out;
    }
}
