package ru.itemlook;

import net.minecraft.client.Minecraft;

/** Client-only look of the world: brightness, time of day and weather. The server is not told. */
public final class World {
    private static final long[] TIMES = {0, 6000, 12500, 18000};
    private static float rain, thunder;
    private static boolean weatherChanged;

    private World() {}

    /** brightness given to the light map instead of the video setting, or null to leave it alone */
    public static Double gamma() {
        if (ItemLook.get("world.absurd", 0) == 1) return 1000.0;
        int slider = ItemLook.get("world.brightness", 0);    // 0 = as in the game
        return slider <= 0 ? null : 1 + slider * 0.07;
    }

    static void tick(Minecraft mc) {
        var level = mc.level;
        if (mc.player == null || level == null) { weatherChanged = false; return; }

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
