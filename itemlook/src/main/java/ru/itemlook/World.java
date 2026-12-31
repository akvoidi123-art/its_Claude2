package ru.itemlook;

import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/** Client-only look of the world: brightness, time of day and weather. The server is not told. */
final class World {
    private static final long[] TIMES = {0, 6000, 12500, 18000};
    private static float rain, thunder;
    private static boolean weatherChanged;

    private World() {}

    static void tick(Minecraft mc) {
        var player = mc.player;
        var level = mc.level;
        if (player == null || level == null) { weatherChanged = false; return; }

        var vision = player.getEffect(MobEffects.NIGHT_VISION);
        boolean ours = vision != null && vision.isInfiniteDuration() && !vision.isVisible();
        if (ItemLook.get("world.bright", 0) == 1) {
            if (vision == null) player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION, 0, false, false, false));
        } else if (ours) player.removeEffect(MobEffects.NIGHT_VISION);

        int time = ItemLook.get("world.time", 0);
        if (time > 0 && time < TIMES.length) level.setTimeFromServer(level.getGameTime(), TIMES[time], false);

        int weather = ItemLook.get("world.weather", 0);
        if (weather > 0) {
            if (!weatherChanged) { rain = level.getRainLevel(1); thunder = level.getThunderLevel(1); weatherChanged = true; }
            level.setRainLevel(weather >= 2 ? 1 : 0);
            level.setThunderLevel(weather == 3 ? 1 : 0);
        } else if (weatherChanged) {
            level.setRainLevel(rain);
            level.setThunderLevel(thunder);
            weatherChanged = false;
        }
    }
}
