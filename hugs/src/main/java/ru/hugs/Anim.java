package ru.hugs;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** One running animation for one player. */
public final class Anim {
    public static final int PAT = 0, HUG = 1, HIGHFIVE = 2;
    private static final Map<UUID, Anim> ACTIVE = new ConcurrentHashMap<>();

    public final int action;
    public final boolean actor;
    public final long start = System.currentTimeMillis();
    public final long lengthMs;

    private Anim(int action, boolean actor, int ticks) {
        this.action = action;
        this.actor = actor;
        this.lengthMs = ticks * 50L;
    }

    public static void start(PlayPayload p) {
        ACTIVE.put(p.target(), new Anim(p.action(), false, p.ticks()));
        ACTIVE.put(p.actor(), new Anim(p.action(), true, p.ticks()));   // if both are the same player, the actor part wins
    }

    /** the running animation of this player, or null */
    public static Anim of(UUID id) {
        Anim a = ACTIVE.get(id);
        if (a == null) return null;
        if (System.currentTimeMillis() - a.start > a.lengthMs) { ACTIVE.remove(id, a); return null; }
        return a;
    }

    public static void clear() { ACTIVE.clear(); }

    /** seconds since the start */
    public float seconds() { return (System.currentTimeMillis() - start) / 1000f; }

    /** 0..1 over the whole animation */
    public float progress() { return Math.min(1f, (System.currentTimeMillis() - start) / (float) lengthMs); }
}
