package ru.liquidmusic;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** Minimal ID3v2 reader: only extracts the embedded cover picture (APIC / PIC frame). */
final class Id3 {
    private Id3() { }

    static byte[] cover(Path file) {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            byte[] h = in.readNBytes(10);
            if (h.length < 10 || h[0] != 'I' || h[1] != 'D' || h[2] != '3') return null;
            int ver = h[3] & 0xff;
            int flags = h[5] & 0xff;
            int size = synch(h, 6);
            if (size <= 0 || size > 48 * 1024 * 1024) return null;
            byte[] tag = in.readNBytes(size);
            if ((flags & 0x80) != 0) tag = deUnsync(tag);
            int pos = 0;
            if ((flags & 0x40) != 0 && ver >= 3) {
                pos = ver == 4 ? synch(tag, 0) : be32(tag, 0) + 4;
            }
            int idLen = ver == 2 ? 3 : 4;
            int hdr = ver == 2 ? 6 : 10;
            while (pos + hdr <= tag.length) {
                if (tag[pos] == 0) break;               // padding
                String id = new String(tag, pos, idLen, java.nio.charset.StandardCharsets.ISO_8859_1);
                int fsize;
                if (ver == 2) fsize = ((tag[pos + 3] & 0xff) << 16) | ((tag[pos + 4] & 0xff) << 8) | (tag[pos + 5] & 0xff);
                else if (ver == 4) fsize = synch(tag, pos + 4);
                else fsize = be32(tag, pos + 4);
                int start = pos + hdr;
                if (fsize < 0 || start + fsize > tag.length) break;
                if (id.equals("APIC") || id.equals("PIC")) {
                    byte[] img = pictureData(tag, start, fsize);
                    if (img != null) return img;
                }
                pos = start + fsize;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** the image starts at the first JPEG or PNG signature inside the frame */
    private static byte[] pictureData(byte[] t, int start, int len) {
        int end = start + len;
        int limit = Math.min(end - 4, start + 600);
        for (int i = start; i < limit; i++) {
            boolean jpg = (t[i] & 0xff) == 0xFF && (t[i + 1] & 0xff) == 0xD8 && (t[i + 2] & 0xff) == 0xFF;
            boolean png = (t[i] & 0xff) == 0x89 && t[i + 1] == 'P' && t[i + 2] == 'N' && t[i + 3] == 'G';
            if (jpg || png) {
                byte[] out = new byte[end - i];
                System.arraycopy(t, i, out, 0, out.length);
                return out;
            }
        }
        return null;
    }

    private static int synch(byte[] b, int o) {
        return ((b[o] & 0x7f) << 21) | ((b[o + 1] & 0x7f) << 14) | ((b[o + 2] & 0x7f) << 7) | (b[o + 3] & 0x7f);
    }

    private static int be32(byte[] b, int o) {
        return ((b[o] & 0xff) << 24) | ((b[o + 1] & 0xff) << 16) | ((b[o + 2] & 0xff) << 8) | (b[o + 3] & 0xff);
    }

    private static byte[] deUnsync(byte[] b) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(b.length);
        for (int i = 0; i < b.length; i++) {
            out.write(b[i]);
            if ((b[i] & 0xff) == 0xFF && i + 1 < b.length && b[i + 1] == 0) i++;
        }
        return out.toByteArray();
    }
}
