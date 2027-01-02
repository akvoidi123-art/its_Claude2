package ru.itemlook;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Effects around players. Drawn with depth, so nothing shows through walls, and only on this client. */
public final class Players {
    static final int[] COLORS = {0xFFFFFF, 0xFF6FB5, 0xA873FF, 0x5BB8FF, 0x5CF0A0, 0xFFE066, 0xFF5C5C};
    static final String[] COLOR_NAMES = {"Белый", "Розовый", "Сирень", "Голубой", "Мятный", "Жёлтый", "Красный"};
    private record Ring(Vec3 at, long born) {}
    private static final List<Ring> RINGS = new ArrayList<>();
    private static final Set<Integer> GROUNDED = new HashSet<>();
    private static final java.util.Map<Integer, java.util.ArrayDeque<Vec3>> PATHS = new java.util.HashMap<>();
    private record Bit(Vec3 from, Vec3 speed, double floor, long born) {}
    private static final List<Bit> BITS = new ArrayList<>();
    private static int tint = -1;
    static boolean testTargets;    // the game test has no second player: decorate mobs instead

    private Players() {}

    /** our hit was confirmed by the server */
    static void hit(LivingEntity victim) {
        if (ItemLook.get("hit.bits", 1) != 1) return;
        var r = java.util.concurrent.ThreadLocalRandom.current();
        Vec3 at = victim.position().add(0, victim.getBbHeight() * .65, 0);
        for (int i = ItemLook.get("hit.count", 14); i > 0 && BITS.size() < 200; i--)
            BITS.add(new Bit(at, new Vec3(r.nextDouble(-2, 2), r.nextDouble(.5, 3.5), r.nextDouble(-2, 2)),
                    victim.getY() + .03, System.currentTimeMillis()));
    }

    /** the red of a hurt creature lives in the game's small overlay picture: repaint it when settings change */
    private static void tintOverlay(Minecraft mc) {
        int alpha = 255 - Math.round(ItemLook.get("hit.red", 30) * 2.2f);
        int argb = alpha << 24 | COLORS[Math.floorMod(ItemLook.get("hit.color", 6), COLORS.length)];
        if (ItemLook.get("hit.color", 6) == 6) argb = alpha << 24 | 0xFF0000;
        if (argb == tint) return;
        tint = argb;
        var texture = ((ru.itemlook.mixin.OverlayAccessor) mc.gameRenderer.overlayTexture()).itemlook$texture();
        var pixels = texture.getPixels();
        for (int y = 0; y < 8; y++) for (int x = 0; x < 16; x++) pixels.setPixel(x, y, argb);
        texture.upload();
    }

    static void ring(Vec3 at) { RINGS.add(new Ring(at.add(0, .03, 0), System.currentTimeMillis())); }

    static Set<String> friends() {
        Set<String> names = new HashSet<>();
        for (String n : ItemLook.getString("friend.list", "").split(",")) if (!n.isEmpty()) names.add(n);
        return names;
    }

    static void tick(Minecraft mc) {
        tintOverlay(mc);
        if (mc.level == null || mc.player == null) { RINGS.clear(); GROUNDED.clear(); PATHS.clear(); return; }
        Set<Integer> present = new HashSet<>();
        for (Player p : mc.level.players()) {
            present.add(p.getId());
            var path = PATHS.computeIfAbsent(p.getId(), k -> new java.util.ArrayDeque<>());
            if (!path.isEmpty() && path.peekFirst().distanceToSqr(p.position()) > 64) path.clear();    // teleport
            path.addFirst(p.position());
            while (path.size() > 16) path.removeLast();
        }
        PATHS.keySet().retainAll(present);
        Set<Integer> now = new HashSet<>();
        for (Player p : mc.level.players()) {
            if (p.onGround()) { now.add(p.getId()); continue; }
            boolean jumped = GROUNDED.contains(p.getId()) && p.getY() > p.yOld;
            boolean wanted = ItemLook.get(p == mc.player ? "ring.self" : "ring.others", 0) == 1;
            if (jumped && wanted && !p.isInvisible()) ring(new Vec3(p.getX(), p.yOld, p.getZ()));
        }
        GROUNDED.clear();
        GROUNDED.addAll(now);
    }

    private static int argb(String key, int alpha) {
        return alpha << 24 | COLORS[Math.floorMod(ItemLook.get(key, 0), COLORS.length)];
    }

    /** called once a frame while the game's gizmo collector is open */
    public static void draw() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Vec3 camera = mc.gameRenderer.getMainCamera().position();
        long time = System.currentTimeMillis();
        double turn = (time % 100000) / 600.0;

        int shape = ItemLook.get("fx.shape", 0);
        Set<String> friends = friends();
        for (var entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity e) || e == mc.player || e.isInvisible()) continue;
            if (!(e instanceof Player) && !testTargets) continue;
            if (e.distanceToSqr(mc.player) > 48 * 48) continue;
            Vec3 feet = e.getPosition(partial);
            if (shape > 0 && e.distanceToSqr(mc.player) <= 8 * 8) {
                boolean tail = ItemLook.get("fx.tail", 1) == 1;
                int color = argb("fx.color", 255) & 0xFFFFFF;
                for (int i = 0; i < 6; i++) {
                    Vec3 at = orbit(e, feet, turn, i);
                    if (tail) {    // a thin line along the path just flown, fading out
                        Vec3 from = at;
                        for (int t = 1; t <= 18; t++) {
                            Vec3 to = orbit(e, feet, turn - t * .05, i);
                            float fade = 1f - (t - 1) / 18f;
                            Gizmos.line(from, to, (int) (255 * fade) << 24 | color, 1f + 2.5f * fade);
                            from = to;
                        }
                    }
                    // halo of soft discs, the figure itself and a white-hot middle
                    Vec3 near = camera.subtract(at).normalize().scale(.004);
                    spark(1, at, camera, .24, 30 << 24 | color);
                    spark(1, at.add(near), camera, .17, 55 << 24 | color);
                    spark(1, at.add(near.scale(2)), camera, .12, 110 << 24 | color);
                    spark(shape, at.add(near.scale(3)), camera, .08, 0xFF000000 | color);
                    spark(shape == 2 ? 2 : 1, at.add(near.scale(4)), camera, .042, 0xF0FFFFFF);
                }
            }
            if (e instanceof Player p && friends.contains(p.getGameProfile().name()) || testTargets && !friends.isEmpty()) {
                for (int i = 0; i < 2; i++) {
                    double a = turn * 2 + i * Math.PI;
                    Vec3 at = feet.add(Math.cos(a) * .25, e.getBbHeight() + .65, Math.sin(a) * .25);
                    spark(1, at, camera, .07, argb("friend.color", 255));
                    spark(1, at, camera, .13, argb("friend.color", 70));
                }
            }
        }

        if (ItemLook.get("fx.tail", 1) == 1) trails(mc, partial);
        if (ItemLook.get("hitbox.on", 0) == 1) {
            for (var entity : mc.level.entitiesForRendering())
                if (entity instanceof LivingEntity e && e != mc.player && !e.isInvisible() && e.distanceToSqr(mc.player) < 48 * 48)
                    Gizmos.cuboid(e.getBoundingBox().move(e.getPosition(partial).subtract(e.position())),
                            GizmoStyle.stroke(argb("hitbox.color", 255)));
        }
        bits(camera, time);
        if (ItemLook.get("comet.on", 0) == 1) comets(camera, time);

        if (ItemLook.get("hat.on", 0) == 1 && !mc.options.getCameraType().isFirstPerson() && !mc.player.isInvisible()) hat(mc.player, partial);

        RINGS.removeIf(r -> time - r.born > 900);
        for (Ring r : RINGS) ringShape(r, (time - r.born) / 900f);
    }

    private static void bits(Vec3 camera, long time) {
        BITS.removeIf(b -> time - b.born > 1600);
        int rgb = argb("hit.bitcolor", 255) & 0xFFFFFF;
        for (Bit b : BITS) {
            double t = (time - b.born) / 1000.0;
            Vec3 at = b.from.add(b.speed.x * t * .6, b.speed.y * t - 6 * t * t, b.speed.z * t * .6);
            if (at.y < b.floor) {    // landed: lies where it touched the ground
                double land = (b.speed.y + Math.sqrt(b.speed.y * b.speed.y + 24 * (b.from.y - b.floor))) / 12;
                at = new Vec3(b.from.x + b.speed.x * land * .6, b.floor, b.from.z + b.speed.z * land * .6);
            }
            int a = (int) (255 * Math.min(1, (1.6 - t) * 2));
            spark(1, at, camera, .07, a / 4 << 24 | rgb);
            spark(2, at, camera, .025, a << 24 | rgb);
        }
    }

    /** a few comets with a glowing head and a long tail, high above */
    private static void comets(Vec3 camera, long time) {
        int rgb = argb("comet.color", 255) & 0xFFFFFF;
        for (int i = 0; i < 5; i++) {
            long period = 9000 + i * 1700, shifted = time + i * 3100;
            float k = (shifted % period) / (float) period;
            double a = i * 2.4 + (shifted / period) * 1.9;
            Vec3 out = new Vec3(Math.cos(a), 0, Math.sin(a)), along = new Vec3(-out.z, -.25, out.x).normalize();
            Vec3 head = camera.add(out.scale(55)).add(0, 28 + i * 3, 0).add(along.scale((k - .5) * 60));
            float fade = Math.min(1, Math.min(k, 1 - k) * 6);
            spark(1, head, camera, 1.5, (int) (40 * fade) << 24 | rgb);
            spark(1, head, camera, .8, (int) (110 * fade) << 24 | rgb);
            spark(2, head, camera, .4, (int) (255 * fade) << 24 | 0xFFFFFF);
            for (int t = 0; t < 12; t++) {
                float f = fade * (1 - t / 12f);
                Gizmos.line(head.subtract(along.scale(t * 1.2)), head.subtract(along.scale((t + 1) * 1.2)),
                        (int) (220 * f) << 24 | rgb, 1f + 7f * f);
            }
        }
    }

    /** the tail behind every visible player, the local one too, along the way just walked */
    private static void trails(Minecraft mc, float partial) {
        int rgb = argb("fx.color", 255) & 0xFFFFFF;
        for (Player p : mc.level.players()) {
            var path = PATHS.get(p.getId());
            if (path == null || p.isInvisible() || p.distanceToSqr(mc.player) > 48 * 48) continue;
            Vec3 from = p.getPosition(partial).add(0, .7, 0);
            int i = 0;
            for (Vec3 point : path) {
                if (i++ == 0) continue;    // the newest point is ahead of the drawn body
                Vec3 to = point.add(0, .7, 0);
                float fade = 1f - (i - 2) / 15f;
                if (from.distanceToSqr(to) > .0004) {
                    Gizmos.line(from, to, (int) (70 * fade) << 24 | rgb, 3f + 9f * fade);
                    Gizmos.line(from, to, (int) (255 * fade) << 24 | rgb, 1f + 2f * fade);
                }
                from = to;
            }
        }
    }

    private static Vec3 orbit(LivingEntity e, Vec3 feet, double turn, int i) {
        double a = turn + i * Math.PI / 3;
        return feet.add(Math.cos(a) * .85, e.getBbHeight() * (.5 + .35 * Math.sin(a * 1.7 + i)), Math.sin(a) * .85);
    }

    private static void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {
        Gizmos.rect(a, b, c, d, GizmoStyle.fill(color));
    }

    /** a flat figure turned to the camera: 1 circle, 2 star, 3 lamp */
    private static void spark(int shape, Vec3 at, Vec3 camera, double size, int color) {
        Vec3 look = camera.subtract(at).normalize();
        Vec3 right = new Vec3(0, 1, 0).cross(look).normalize();
        Vec3 up = look.cross(right);
        int points = shape == 2 ? 10 : 12;
        Vec3[] edge = new Vec3[points + 1];
        for (int i = 0; i <= points; i++) {
            double a = Math.PI / 2 + i * Math.PI * 2 / points;
            double r = shape == 2 ? (i % 2 == 0 ? size * 1.6 : size * .65) : size;
            edge[i] = at.add(right.scale(Math.cos(a) * r)).add(up.scale(Math.sin(a) * r));
        }
        for (int i = 0; i < points; i += 2) quad(at, edge[i], edge[i + 1], edge[i + 2], color);
        if (shape == 3) {    // the lamp's base under the bulb
            Vec3 w = right.scale(size * .5), top = up.scale(-size * .9), bottom = up.scale(-size * 1.7);
            int grey = (color & 0xFF000000) | 0x9A9AA8;
            quad(at.add(top).subtract(w), at.add(bottom).subtract(w), at.add(bottom).add(w), at.add(top).add(w), grey);
        }
    }

    private static void hat(Player p, float partial) {
        double size = ItemLook.get("hat.size", 100) / 100.0;
        Vec3 base = p.getPosition(partial).add(0, p.getEyeHeight() + .22, 0);
        Vec3 top = base.add(0, .34 * size, 0);
        int rgb = argb("hat.color", 0) & 0xFFFFFF;
        for (int i = 0; i < 20; i++) {
            double a = i * Math.PI / 10, b = (i + 1) * Math.PI / 10;
            Vec3 p1 = base.add(Math.cos(a) * .55 * size, 0, Math.sin(a) * .55 * size);
            Vec3 p2 = base.add(Math.cos(b) * .55 * size, 0, Math.sin(b) * .55 * size);
            // every other slice a little darker, so the cone reads as round
            int shade = i % 2 == 0 ? rgb : (rgb >> 1 & 0x7F7F7F) + (rgb >> 2 & 0x3F3F3F);
            quad(top, p2, p1, p1, 0xF0000000 | shade);
            quad(top, p1, p2, p2, 0xF0000000 | shade);
        }
    }

    private static void ringShape(Ring ring, float age) {
        float radius = (.3f + 1.1f * age) * ItemLook.get("ring.size", 100) / 100f;
        int color = argb("ring.color", (int) (255 * (1 - age)));
        int shape = ItemLook.get("ring.shape", 0);
        int sides = shape == 1 ? 4 : shape == 2 ? 3 : 28;
        double start = shape == 1 ? Math.PI / 4 : Math.PI / 2;
        for (int i = 0; i < sides; i++) {
            double a = start + i * Math.PI * 2 / sides, b = start + (i + 1) * Math.PI * 2 / sides;
            Gizmos.line(ring.at.add(Math.cos(a) * radius, 0, Math.sin(a) * radius),
                    ring.at.add(Math.cos(b) * radius, 0, Math.sin(b) * radius), color, 4f);
        }
    }
}
