package ru.itemlook;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** Seasonal themes of the menu: two drifting lantern lights, falling particles, a border decoration and toys. */
final class Theme {
    private Theme() { }

    static final String[] NAMES = {"Обычная", "Зима", "Лето", "Осень", "Весна"};
    static final String[] PARTICLES = {"Искорки", "Снег", "Светлячки", "Листья", "Лепестки"};
    static final String[] DECOR = {"Звёздочки", "Гирлянда", "Флажки", "Гирлянда из тыкв", "Цветы"};
    static final String[] TOYS = {"Апельсин", "Помидор", "Звёздочка", "Алмазный меч", "Плюшка", "Мячик"};
    private static final int[][] LIGHTS = {{0xA85CFF, 0xFF4FCB}, {0x6FC8FF, 0xC9E8FF}, {0xFFC83D, 0x35D6A0},
            {0xFF8A2A, 0xFFD04A}, {0xFF9EC4, 0x9CE37D}};

    static int current() { return Math.floorMod(ItemLook.get("visuals.theme", 0), NAMES.length); }
    static boolean particlesOn(int t) { return ItemLook.get("visuals.fx." + t, 1) != 0; }
    static boolean decorOn(int t) { return ItemLook.get("visuals.deco." + t, t == 0 ? 0 : 1) != 0; }
    static boolean lightsOn() { return ItemLook.get("visuals.lights", 1) != 0; }
    static boolean toyOn(int i) { return ItemLook.get("visuals.toy." + i, i == 0 ? 1 : 0) != 0; }

    // ---------- background ----------
    /** two "lanterns" that wander and breathe behind the menu */
    static void lights(GuiGraphics g, float time) {
        if (!lightsOn()) return;
        int[] colors = LIGHTS[current()];
        float t = Anim.on() ? time : 0;
        for (int i = 0; i < 2; i++) {
            double a = t * (i == 0 ? .42 : .31) + i * Math.PI;
            int x = (int) (320 + Math.cos(a) * 250), y = (int) (180 + Math.sin(a * 1.7 + i) * 130);
            float breathe = .5f + .5f * (float) Math.sin(t * 1.3 + i * 2);
            Ui.glow(g, x, y, 190 + (int) (breathe * 40), Ui.argb(colors[i], .30f + .15f * breathe));
            Ui.glow(g, x, y, 60, Ui.argb(colors[i], .30f));
        }
    }

    // ---------- particles ----------
    private static final class Flake {
        float x, y, vx, vy, size, phase, angle, spin;
        int color;
    }

    private static final List<Flake> FLAKES = new ArrayList<>();
    private static final Random RANDOM = new Random();
    private static int flakesFor = -1;

    private static Flake spawn(int theme, boolean anywhere) {
        Flake f = new Flake();
        f.x = RANDOM.nextFloat() * 640;
        f.y = anywhere || theme == 2 || theme == 0 ? RANDOM.nextFloat() * 360 : -12;
        f.vx = RANDOM.nextFloat() * 20 - 10;
        f.phase = RANDOM.nextFloat() * 6.28f;
        f.angle = RANDOM.nextFloat() * 6.28f;
        f.spin = RANDOM.nextFloat() * 2 - 1;
        switch (theme) {
            case 1 -> { f.vy = 18 + RANDOM.nextFloat() * 28; f.size = 3 + RANDOM.nextFloat() * 5; f.color = 0xFFFFFF; }
            case 3 -> { f.vy = 22 + RANDOM.nextFloat() * 26; f.size = 9 + RANDOM.nextFloat() * 7;
                f.color = new int[]{0xFFC928, 0xFF8A1F, 0xE2531D, 0xB5651D}[RANDOM.nextInt(4)]; }
            case 4 -> { f.vy = 16 + RANDOM.nextFloat() * 22; f.size = 6 + RANDOM.nextFloat() * 5;
                f.color = RANDOM.nextBoolean() ? 0xFFB7D5 : 0xFFE3EF; }
            case 2 -> { f.vy = RANDOM.nextFloat() * 12 - 6; f.size = 3 + RANDOM.nextFloat() * 3; f.color = 0xFFF27A; }
            default -> { f.vy = -(4 + RANDOM.nextFloat() * 9); f.size = 2 + RANDOM.nextFloat() * 3; f.color = 0xE6D4FF; }
        }
        return f;
    }

    private static Identifier leaf() {
        return Ui.texture("leaf", () -> draw(48, g -> {
            Path2D p = new Path2D.Double();
            p.moveTo(24, 2);
            p.curveTo(46, 12, 42, 34, 24, 42);
            p.curveTo(6, 34, 2, 12, 24, 2);
            g.setColor(Color.WHITE);
            g.fill(p);
            g.setColor(new Color(0, 0, 0, 80));
            g.setStroke(new BasicStroke(2));
            g.drawLine(24, 8, 24, 47);
            g.drawLine(24, 22, 33, 15);
            g.drawLine(24, 30, 15, 23);
        }));
    }

    private static void sprite(GuiGraphics g, Identifier id, float cx, float cy, float size, float angle, int src, int color) {
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().rotate(angle);
        g.pose().scale(size / src, size / src);
        g.blit(RenderPipelines.GUI_TEXTURED, id, -src / 2, -src / 2, 0f, 0f, src, src, src, src, color);
        g.pose().popMatrix();
    }

    static void particles(GuiGraphics g, float time) {
        int theme = current();
        if (!particlesOn(theme) || !Anim.on()) { flakesFor = -1; return; }
        if (flakesFor != theme) {
            FLAKES.clear();
            int count = new int[]{36, 80, 34, 34, 40}[theme];
            for (int i = 0; i < count; i++) FLAKES.add(spawn(theme, true));
            flakesFor = theme;
        }
        float dt = Anim.delta();
        for (int i = 0; i < FLAKES.size(); i++) {
            Flake f = FLAKES.get(i);
            f.x += (f.vx + (float) Math.sin(time * 1.6f + f.phase) * 14) * dt;
            f.y += f.vy * dt;
            f.angle += f.spin * dt * 2;
            if (f.y > 374 || f.y < -14 || f.x < -14 || f.x > 654) { FLAKES.set(i, spawn(theme, false)); if (theme == 0) FLAKES.get(i).y = 366; continue; }
            float twinkle = .55f + .45f * (float) Math.sin(time * 3 + f.phase);
            if (theme == 3 || theme == 4) sprite(g, leaf(), f.x, f.y, f.size, f.angle, 48, Ui.argb(f.color, .92f));
            else {
                if (theme != 1) Ui.glow(g, (int) f.x, (int) f.y, (int) (f.size * 3), Ui.argb(f.color, .35f * twinkle));
                Ui.glow(g, (int) f.x, (int) f.y, (int) f.size, Ui.argb(f.color, theme == 1 ? .95f : twinkle));
                if (theme == 1) Ui.round(g, (int) f.x - 1, (int) f.y - 1, 2, 2, 1, 0xDDFFFFFF);
            }
        }
    }

    // ---------- border decoration ----------
    static void decor(GuiGraphics g, float time) {
        int theme = current();
        if (!decorOn(theme)) return;
        float t = Anim.on() ? time : 0;
        // walk around the window: top, right, bottom, left
        int[][] sides = {{0, 0, 640, 0}, {640, 0, 640, 360}, {640, 360, 0, 360}, {0, 360, 0, 0}};
        int index = 0;
        for (int[] s : sides) {
            boolean horizontal = s[1] == s[3];
            int length = horizontal ? 640 : 360, spans = horizontal ? 8 : 5;
            for (int i = 0; i < length; i += 4) {
                float k = i / (float) length;
                float sag = 2 + (float) Math.abs(Math.sin(k * spans * Math.PI)) * 7;
                float x = s[0] + (s[2] - s[0]) * k, y = s[1] + (s[3] - s[1]) * k;
                if (horizontal) y += y < 180 ? sag : -sag; else x += x < 320 ? sag : -sag;
                int wire = theme == 0 ? 0 : theme == 1 ? 0x2F5B3A : theme == 4 ? 0x4F8A3C : 0x6B4B2A;
                if (theme != 0) g.fill((int) x - 1, (int) y - 1, (int) x + 2, (int) y + 1, Ui.argb(wire, .95f));
                if (i % 24 != 12) continue;
                index++;
                float blink = .55f + .45f * (float) Math.sin(t * 3 + index * 1.7f);
                int bx = (int) x, by = (int) y + 3;
                switch (theme) {
                    case 1 -> {
                        int c = new int[]{0xFF3B3B, 0xFFD23B, 0x3BD16F, 0x3B9BFF, 0xE45BFF}[index % 5];
                        Ui.glow(g, bx, by + 3, 16, Ui.argb(c, .55f * blink));
                        g.fill(bx - 2, by - 3, bx + 2, by, 0xFF9A9AA5);
                        Ui.round(g, bx - 3, by - 1, 7, 10, 3, Ui.argb(Art.mix(0xFF000000 | c, 0xFFFFFFFF, .3 * blink), 1));
                    }
                    case 2 -> {
                        int c = new int[]{0xFF5B5B, 0xFFD23B, 0x35D6A0, 0x45A8FF}[index % 4];
                        float sway = (float) Math.sin(t * 2 + index) * .2f;
                        g.pose().pushMatrix();
                        g.pose().translate(bx, by - 3);
                        g.pose().rotate(sway);
                        for (int r = 0; r < 12; r++) g.fill(-6 + r / 2, r, 6 - r / 2, r + 1, Ui.argb(c, 1));
                        g.pose().popMatrix();
                    }
                    case 3 -> {
                        Ui.glow(g, bx, by + 4, 14, Ui.argb(0xFF9A2A, .45f * blink));
                        Ui.round(g, bx - 6, by, 12, 10, 5, 0xFFF07A1E);
                        g.fill(bx - 1, by - 3, bx + 1, by + 1, 0xFF4E7D32);
                        g.fill(bx - 3, by + 3, bx - 1, by + 5, 0xFF3A1D05);
                        g.fill(bx + 1, by + 3, bx + 3, by + 5, 0xFF3A1D05);
                        g.fill(bx - 3, by + 7, bx + 3, by + 8, 0xFF3A1D05);
                    }
                    case 4 -> {
                        int c = index % 2 == 0 ? 0xFF9EC4 : 0xFFF1A8;
                        for (int p = 0; p < 5; p++) {
                            double a = p * 1.2566 + t * .4;
                            Ui.round(g, bx - 3 + (int) Math.round(Math.cos(a) * 4), by - 1 + (int) Math.round(Math.sin(a) * 4), 6, 6, 3, Ui.argb(c, 1));
                        }
                        Ui.round(g, bx - 2, by, 4, 4, 2, 0xFFFFB02E);
                    }
                    default -> Ui.glow(g, bx, by, 9, Ui.argb(LIGHTS[0][index % 2], blink));
                }
            }
        }
    }

    // ---------- toys ----------
    private static final class Toy {
        float x, y, vx, vy, angle, spin;
    }

    private static final int R = 17;
    private static final Toy[] ALL = new Toy[TOYS.length];
    private static Toy held;
    private static float grabX, grabY;

    private static BufferedImage draw(int size, java.util.function.Consumer<Graphics2D> painter) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        painter.accept(g);
        g.dispose();
        return img;
    }

    private static void ball(Graphics2D g, Color light, Color dark) {
        g.setPaint(new GradientPaint(30, 25, light, 100, 115, dark));
        g.fillOval(8, 14, 112, 108);
        g.setColor(new Color(255, 255, 255, 110));
        g.fillOval(30, 30, 34, 24);
    }

    private static BufferedImage toyImage(int i) {
        if (i == 3) {
            try (var in = net.minecraft.client.Minecraft.getInstance().getVanillaPackResources()
                    .getResource(net.minecraft.server.packs.PackType.CLIENT_RESOURCES,
                            Identifier.fromNamespaceAndPath("minecraft", "textures/item/diamond_sword.png")).get()) {
                return Art.scale(javax.imageio.ImageIO.read(in), 128, false);
            } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        }
        return draw(128, g -> {
            switch (i) {
                case 0 -> {
                    ball(g, new Color(0xFFC04A), new Color(0xE8650A));
                    g.setColor(new Color(190, 85, 0, 90));
                    Random dots = new Random(7);
                    for (int n = 0; n < 60; n++) g.fillOval(22 + dots.nextInt(80), 30 + dots.nextInt(76), 3, 3);
                    g.setColor(new Color(0x3E9B35));
                    g.fillOval(62, 4, 40, 20);
                    g.setColor(new Color(0x6B4B1F));
                    g.fillRoundRect(59, 8, 8, 16, 4, 4);
                }
                case 1 -> {
                    ball(g, new Color(0xFF6A5C), new Color(0xB81414));
                    g.setColor(new Color(0x3E9B35));
                    for (int n = 0; n < 5; n++) {
                        double a = n * 1.2566 - 1.57;
                        g.fillPolygon(new int[]{56, 72, 64 + (int) (34 * Math.cos(a))},
                                new int[]{22, 22, 22 + (int) (20 * Math.sin(a))}, 3);
                    }
                    g.fillRoundRect(60, 6, 8, 18, 4, 4);
                }
                case 2 -> {
                    Polygon star = new Polygon();
                    for (int n = 0; n < 10; n++) {
                        double a = n * Math.PI / 5 - Math.PI / 2, r = n % 2 == 0 ? 62 : 28;
                        star.addPoint(64 + (int) (r * Math.cos(a)), 66 + (int) (r * Math.sin(a)));
                    }
                    g.setPaint(new GradientPaint(40, 20, new Color(0xFFF59A), 90, 120, new Color(0xFFAE00)));
                    g.fill(star);
                    g.setColor(new Color(0x5A3A00));
                    g.fillOval(48, 58, 9, 12);
                    g.fillOval(72, 58, 9, 12);
                    g.setStroke(new BasicStroke(4));
                    g.drawArc(52, 66, 24, 16, 200, 140);
                }
                case 4 -> {
                    ball(g, new Color(0xF2C27B), new Color(0xA5672A));
                    g.setColor(new Color(0x7A3E12));
                    g.setStroke(new BasicStroke(7, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    Path2D spiral = new Path2D.Double();
                    spiral.moveTo(64, 68);
                    for (double a = 0; a < 15; a += .2) spiral.lineTo(64 + a * 3.1 * Math.cos(a), 68 + a * 3 * Math.sin(a));
                    g.draw(spiral);
                    g.setColor(new Color(255, 255, 255, 220));
                    g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.drawPolyline(new int[]{24, 44, 58, 80, 102}, new int[]{52, 34, 48, 30, 46}, 5);
                }
                default -> {
                    int[] colors = {0xFF4D4D, 0xFFFFFF, 0x3B9BFF, 0xFFFFFF, 0xFFD23B, 0xFFFFFF};
                    for (int n = 0; n < 6; n++) {
                        g.setColor(new Color(colors[n]));
                        g.fillArc(8, 8, 112, 112, n * 60, 60);
                    }
                    g.setColor(new Color(0xEEEEEE));
                    g.fillOval(52, 52, 24, 24);
                    g.setColor(new Color(255, 255, 255, 110));
                    g.fillOval(30, 24, 34, 22);
                }
            }
        });
    }

    static boolean grab(double x, double y) {
        for (int i = TOYS.length - 1; i >= 0; i--) {
            Toy toy = ALL[i];
            if (toy != null && toyOn(i) && Math.hypot(x - toy.x, y - toy.y) <= R) {
                held = toy;
                grabX = (float) x;
                grabY = (float) y;
                toy.vx = toy.vy = 0;
                return true;
            }
        }
        return false;
    }

    static void move(double x, double y) {
        if (held != null) { grabX = (float) x; grabY = (float) y; }
    }

    static boolean release() {
        boolean was = held != null;
        held = null;
        return was;
    }

    static void toys(GuiGraphics g) {
        float dt = Math.min(.033f, Anim.delta());
        for (int i = 0; i < TOYS.length; i++) {
            if (!toyOn(i)) { ALL[i] = null; continue; }
            Toy toy = ALL[i];
            if (toy == null) {
                toy = ALL[i] = new Toy();
                toy.x = 30 + (i % 2) * 580;
                toy.y = 60 + i * 30;
                toy.vx = i % 2 == 0 ? 40 : -40;
            }
            if (toy == held) {
                if (dt > 0) {
                    toy.vx = toy.vx * .6f + (grabX - toy.x) / dt * .4f;
                    toy.vy = toy.vy * .6f + (grabY - toy.y) / dt * .4f;
                }
                toy.x = grabX;
                toy.y = grabY;
            } else {
                toy.vy += 620 * dt;
                toy.x += toy.vx * dt;
                toy.y += toy.vy * dt;
                if (toy.x < R) { toy.x = R; toy.vx = Math.abs(toy.vx) * .78f; }
                if (toy.x > 640 - R) { toy.x = 640 - R; toy.vx = -Math.abs(toy.vx) * .78f; }
                if (toy.y < R) { toy.y = R; toy.vy = Math.abs(toy.vy) * .78f; }
                if (toy.y > 360 - R) {
                    toy.y = 360 - R;
                    toy.vy = Math.abs(toy.vy) < 40 ? 0 : -Math.abs(toy.vy) * .72f;
                    toy.vx *= (float) Math.pow(.25, dt);
                }
                toy.angle += toy.vx / R * dt;
            }
            final int n = i;
            sprite(g, Ui.texture("toy" + i, () -> toyImage(n)), toy.x, toy.y, R * 2, toy.angle, 128, 0xFFFFFFFF);
        }
    }
}
