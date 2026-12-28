package ru.akvrec;

import net.fabricmc.loader.api.FabricLoader;
import java.io.*;
import java.nio.file.*;
import java.util.Properties;

final class Config {
    private Config() { }
    static final String[] KEY_NAMES = {"Микрофон", "Скриншот", "Запись", "Меню"};
    static int[] keys = {77, 296, 298, 72};   // M, F7, F9, H
    static int theme, fps = 60;
    static int res = 1080;
    static float menuScale = 1, miniScale = 1, menuX = 0.5f, menuY = 0.5f, miniX = 1, miniY = 0;
    static boolean cpu;
    static boolean after = true;      // compress when the recording is over
    static boolean later = true;      // light file while playing, compress after the recording
    static boolean mic = true, mini = true, collapsed;

    static Path dir() { return FabricLoader.getInstance().getConfigDir().resolve("akvrec"); }
    static Path videos() { return FabricLoader.getInstance().getGameDir().resolve("akvrec"); }

    static void load() {
        try {
            Files.createDirectories(dir());
            Files.createDirectories(videos());
            Properties p = new Properties();
            try (Reader r = Files.newBufferedReader(dir().resolve("config.properties"))) { p.load(r); }
            for (int i = 0; i < 4; i++) keys[i] = Integer.parseInt(p.getProperty("key" + i, "" + keys[i]));
            theme = Integer.parseInt(p.getProperty("theme", "0"));
            fps = Integer.parseInt(p.getProperty("fps", "60"));
            mic = Boolean.parseBoolean(p.getProperty("mic", "true"));
            mini = Boolean.parseBoolean(p.getProperty("mini", "true"));
            cpu = Boolean.parseBoolean(p.getProperty("cpu", "false"));
            after = Boolean.parseBoolean(p.getProperty("after", "true"));
            later = Boolean.parseBoolean(p.getProperty("later", "true"));
            res = Integer.parseInt(p.getProperty("res", "1080"));
            menuScale = Float.parseFloat(p.getProperty("menuScale", "1"));
            miniScale = Float.parseFloat(p.getProperty("miniScale", "1"));
            menuX = Float.parseFloat(p.getProperty("menuX", "0.5"));
            menuY = Float.parseFloat(p.getProperty("menuY", "0.5"));
            miniX = Float.parseFloat(p.getProperty("miniX", "1"));
            miniY = Float.parseFloat(p.getProperty("miniY", "0"));
        } catch (IOException | NumberFormatException e) { /* defaults on first start */ }
    }

    static void save() {
        Properties p = new Properties();
        for (int i = 0; i < 4; i++) p.setProperty("key" + i, "" + keys[i]);
        p.setProperty("theme", "" + theme);
        p.setProperty("fps", "" + fps);
        p.setProperty("mic", "" + mic);
        p.setProperty("mini", "" + mini);
        p.setProperty("res", "" + res);
        p.setProperty("cpu", "" + cpu);
        p.setProperty("after", "" + after);
        p.setProperty("later", "" + later);
        p.setProperty("menuScale", "" + menuScale);
        p.setProperty("miniScale", "" + miniScale);
        p.setProperty("menuX", "" + menuX);
        p.setProperty("menuY", "" + menuY);
        p.setProperty("miniX", "" + miniX);
        p.setProperty("miniY", "" + miniY);
        try (Writer w = Files.newBufferedWriter(dir().resolve("config.properties"))) { p.store(w, null); }
        catch (IOException e) { AkvRec.LOG.warn("config", e); }
    }
}
