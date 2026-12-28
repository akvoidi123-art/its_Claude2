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
import net.minecraft.util.Util;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

public class MenuScreen extends Screen {
    private static final int W = 300, H = 288, ROW = 54;
    private record Hit(int x, int y, int w, int h, Runnable run) { }
    private record Tex(Identifier id, int w, int h) { }

    private final List<Hit> hits = new ArrayList<>();
    private final Map<Path, Tex> textures = new HashMap<>();
    private List<Path> files = new ArrayList<>();
    private final boolean fromMini = Config.collapsed;
    private long opened = System.currentTimeMillis(), closing, refreshed;
    private boolean settings, moving;
    private int drag;          // 1 = menu, 2 = mini
    private float grabX, grabY;
    private int waiting = -1, scroll, mx, my;
    private float u = 1, ox, oy;

    public MenuScreen() { super(Component.literal("Akv Recorder")); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int x, int y, float pt) { }

    private static float ease(float t) { t = 1 - Math.max(0, Math.min(1, t)); return 1 - t * t * t; }

    private void refresh() {
        if (System.currentTimeMillis() - refreshed < 1000) return;
        refreshed = System.currentTimeMillis();
        try (var s = Files.list(Config.videos())) {
            files = new ArrayList<>(s.filter(p -> {
                String n = p.toString();
                return n.endsWith(".mp4") || n.endsWith(".png") && !n.endsWith(".thumb.png");
            }).sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed()).toList());
        } catch (IOException e) { AkvRec.LOG.warn("list", e); }
    }

    private static Path sibling(Path p, String ext) {
        String n = p.getFileName().toString();
        return p.resolveSibling(n.substring(0, n.lastIndexOf('.')) + ext);
    }

    private Tex texture(Path p) {
        if (textures.containsKey(p)) return textures.get(p);
        if (!Files.exists(p)) return null;
        Tex t = null;
        try (InputStream in = Files.newInputStream(p)) {
            NativeImage img = NativeImage.read(in);
            Identifier id = Identifier.fromNamespaceAndPath("akvrec", "gen/t" + Integer.toHexString(p.hashCode()));
            minecraft.getTextureManager().register(id, new DynamicTexture(() -> "akvrec thumb", img));
            t = new Tex(id, img.getWidth(), img.getHeight());
        } catch (IOException e) { AkvRec.LOG.warn("image", e); }
        textures.put(p, t);
        return t;
    }

    private boolean button(GuiGraphics g, int x, int y, int w, int h, int color, Runnable run) {
        boolean over = mx >= x && mx < x + w && my >= y && my < y + h;
        if (over) Ui.rr(g, x - 1, y - 1, w + 2, h + 2, 9, Ui.argb(Ui.ACCENTS[Ui.theme()], 0.8f));
        Ui.rr(g, x, y, w, h, 8, color);
        hits.add(new Hit(x, y, w, h, run));
        return over;
    }

    private static int soft() { return Ui.argb(0xFFFFFF, 0.14f); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        long now = System.currentTimeMillis();
        hits.clear();
        refresh();
        u = Math.min(width / (W + 30f), height / (H + 30f)) * Config.menuScale;
        ox = Math.max(0, width - W * u) * Config.menuX;
        oy = Math.max(0, height - H * u) * Config.menuY;
        if (moving) {
            Ui.miniAt(g, Ui.miniLeft(width), Ui.miniTop(height), Config.miniScale);
            Ui.center(g, "Перетащи мини-меню мышкой. Esc: готово", width / 2, height / 2, Ui.WHITE);
            return;
        }
        mx = (int) ((mouseX - ox) / u);
        my = (int) ((mouseY - oy) / u);

        // collapse (or expand from the corner): 0 = in the corner, 1 = full menu
        float k = 1;
        if (closing != 0) k = 1 - ease((now - closing) / 450f);
        else if (fromMini) k = ease((now - opened) / 450f);
        if (closing != 0 && now - closing >= 450) { Config.collapsed = true; minecraft.setScreen(null); return; }

        float intro = fromMini ? 1 : Math.min(1, (now - opened) / 1100f);
        float s = u * (0.25f + 0.75f * k);
        float mcx = Ui.miniLeft(width) + Ui.MINI_W * Config.miniScale / 2, mcy = Ui.miniTop(height) + Ui.MINI_H * Config.miniScale / 2;
        float cx = mcx + (ox + W * u / 2 - mcx) * k, cy = mcy + (oy + H * u / 2 - mcy) * k;
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().scale(s, s);
        g.pose().translate(-W / 2f, -H / 2f);
        if (intro < 1) {
            // a circle comes from the centre, grows closer, then spreads into the menu
            float grow = ease(intro / 0.55f), open = ease((intro - 0.55f) / 0.45f);
            float d = 12 + 170 * grow;
            int w = Math.round(d + (W - d) * open), h = Math.round(d + (H - d) * open);
            int r = Math.round(Math.min(w, h) / 2f * (1 - open) + 16 * open);
            Ui.glass(g, (W - w) / 2, (H - h) / 2, w, h, r, 1);
        } else {
            Ui.glass(g, 0, 0, W, H, 16, 0.3f + 0.7f * k);
            if (k > 0.5f) { if (settings) settings(g); else main(g); }
        }
        g.pose().popMatrix();
    }

    private void main(GuiGraphics g) {
        button(g, 10, 9, 22, 20, soft(), () -> { settings = true; });
        Ui.icon(g, 3, 13, 11, 16);
        button(g, W - 32, 9, 22, 20, soft(), () -> closing = System.currentTimeMillis());
        Ui.icon(g, 4, W - 29, 11, 16);
        Ui.center(g, Rec.on() ? "Идёт запись " + Ui.time(Rec.seconds()) : Rec.compressing() ? "Сжимаю видео..." : "Запись выключена", W / 2, 15, Ui.WHITE);

        String[] labels = {Config.mic ? "Микрофон вкл" : "Микрофон выкл", "Скриншот", Rec.on() ? "Стоп" : "Запись"};
        for (int i = 0; i < 3; i++) {
            int x = 10 + i * 96, n = i;
            int color = i == 2 && Rec.on() || i == 0 && !Config.mic ? Ui.argb(Ui.RED, 0.55f) : soft();
            button(g, x, 36, 88, 52, color, () -> {
                if (n == 1) { AkvRec.action(1); Config.collapsed = true; minecraft.setScreen(null); }
                else AkvRec.action(n);
            });
            Ui.icon(g, i, x + 31, 40, 26);
            Ui.center(g, labels[i], x + 44, 73, Ui.WHITE);
        }
        g.fill(10, 96, W - 10, 98, Ui.argb(0xFFFFFF, 0.6f));

        Ui.rr(g, 10, 101, W - 20, 17, 8, soft());
        Ui.center(g, Rec.space(), W / 2, 106, Ui.WHITE);

        int max = Math.max(0, files.size() * ROW - (H - 130));
        scroll = Math.max(0, Math.min(scroll, max));
        if (files.isEmpty()) Ui.center(g, "Записей пока нет", W / 2, 190, Ui.WHITE);
        g.enableScissor(8, 122, W - 8, H - 6);
        for (int i = 0; i < files.size(); i++) {
            int y = 124 + i * ROW - scroll;
            if (y + ROW < 122 || y > H) continue;
            Path f = files.get(i);
            boolean video = f.toString().endsWith(".mp4");
            if (my >= 122 && my < H - 6) button(g, 10, y, W - 20, ROW - 6, soft(), () -> minecraft.setScreen(new ViewScreen(this, f)));
            else Ui.rr(g, 10, y, W - 20, ROW - 6, 8, soft());
            Ui.rr(g, 14, y + 3, 74, 42, 4, 0xFF101828);
            Tex t = texture(sibling(f, ".thumb.png"));
            if (t != null) g.blit(RenderPipelines.GUI_TEXTURED, t.id, 14, y + 3, 0f, 0f, 74, 42, t.w, t.h, t.w, t.h);
            String name = f.getFileName().toString();
            Ui.text(g, video ? "Запись" : "Скриншот", 96, y + 8, Ui.WHITE);
            Ui.text(g, name.substring(0, Math.min(19, name.length())).replace('_', ' '), 96, y + 20, 0xFFCCD6F0);
            if (video) Ui.text(g, Ui.time(length(f)), 96, y + 32, Ui.argb(Ui.ACCENTS[Ui.theme()], 1));
        }
        g.disableScissor();
    }

    static int length(Path video) {
        try { return Integer.parseInt(Files.readString(sibling(video, ".len")).trim()); }
        catch (IOException | NumberFormatException e) { return 0; }
    }

    private void settings(GuiGraphics g) {
        Ui.center(g, "Настройки", W / 2, 14, Ui.WHITE);
        Ui.text(g, "Цвет меню", 16, 32, Ui.WHITE);
        for (int i = 0; i < Ui.THEMES.length; i++) {
            int n = i, x = 100 + i * 32;
            if (Ui.theme() == i) Ui.rr(g, x - 3, 27, 26, 26, 13, Ui.WHITE);
            button(g, x, 30, 20, 20, 0xFF000000 | Ui.ACCENTS[i], () -> { Config.theme = n; Config.save(); });
        }
        for (int i = 0; i < 4; i++) {
            int n = i, y = 50 + i * 17;
            Ui.text(g, Config.KEY_NAMES[i], 16, y + 4, Ui.WHITE);
            button(g, 180, y, 104, 16, soft(), () -> waiting = n);
            Ui.center(g, waiting == i ? "Нажми клавишу..." : Ui.key(Config.keys[i]), 232, y + 4, Ui.WHITE);
        }
        option(g, 119, "Кадров в секунду", "" + Config.fps, () -> Config.fps = Config.fps == 60 ? 30 : Config.fps == 30 ? 20 : 60);
        option(g, 135, "Качество видео", Config.res == 0 ? "Как окно" : Config.res + "p",
                () -> Config.res = Config.res == 1080 ? 720 : Config.res == 720 ? 480 : Config.res == 480 ? 0 : 1080);
        option(g, 151, "Кодировать на", Config.cpu ? "Процессоре" : "Авто", () -> Config.cpu = !Config.cpu);
        option(g, 167, "Сжимать видео", Config.later ? "После записи" : "Сразу", () -> Config.later = !Config.later);
        option(g, 183, "Мини-меню в углу", Config.mini ? "Вкл" : "Выкл", () -> Config.mini = !Config.mini);
        size(g, 199, "Размер меню", Config.menuScale, v -> Config.menuScale = v);
        size(g, 215, "Размер мини-меню", Config.miniScale, v -> Config.miniScale = v);
        option(g, 231, "Позиция мини-меню", "Передвинуть", () -> moving = true);
        button(g, 16, 266, 110, 17, soft(), () -> Util.getPlatform().openPath(Config.videos()));
        Ui.center(g, "Открыть папку", 71, 271, Ui.WHITE);
        button(g, 180, 266, 104, 17, soft(), () -> settings = false);
        Ui.center(g, "Назад", 232, 271, Ui.WHITE);
    }

    private void option(GuiGraphics g, int y, String label, String value, Runnable run) {
        Ui.text(g, label, 16, y + 4, Ui.WHITE);
        button(g, 180, y, 104, 15, soft(), () -> { run.run(); Config.save(); });
        Ui.center(g, value, 232, y + 4, Ui.WHITE);
    }

    private void size(GuiGraphics g, int y, String label, float value, Consumer<Float> set) {
        Ui.text(g, label, 16, y + 4, Ui.WHITE);
        for (int i = 0; i < 2; i++) {
            float step = i == 0 ? -0.1f : 0.1f;
            int x = i == 0 ? 180 : 260;
            button(g, x, y, 24, 16, soft(), () -> {
                set.accept(Math.max(0.5f, Math.min(1.5f, Math.round((value + step) * 10) / 10f)));
                Config.save();
            });
            Ui.center(g, i == 0 ? "-" : "+", x + 12, y + 4, Ui.WHITE);
        }
        Ui.center(g, Math.round(value * 100) + "%", 232, y + 4, Ui.WHITE);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (drag == 1) {
            Config.menuX = part(e.x() - grabX, width - W * u);
            Config.menuY = part(e.y() - grabY, height - H * u);
        } else if (drag == 2) {
            Config.miniX = part(e.x() - grabX - 4, width - 8 - Ui.MINI_W * Config.miniScale);
            Config.miniY = part(e.y() - grabY - 4, height - 8 - Ui.MINI_H * Config.miniScale);
        }
        return true;
    }

    private static float part(double pos, float free) { return free <= 0 ? 0.5f : (float) Math.max(0, Math.min(1, pos / free)); }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        if (drag != 0) Config.save();
        drag = 0;
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
        if (e.button() != 0 || closing != 0) return true;
        if (moving) {
            float left = Ui.miniLeft(width), top = Ui.miniTop(height);
            if (e.x() >= left && e.x() < left + Ui.MINI_W * Config.miniScale && e.y() >= top && e.y() < top + Ui.MINI_H * Config.miniScale) {
                drag = 2;
                grabX = (float) e.x() - left;
                grabY = (float) e.y() - top;
            }
            return true;
        }
        int x = (int) ((e.x() - ox) / u), y = (int) ((e.y() - oy) / u);
        for (Hit h : hits) {
            if (x >= h.x && x < h.x + h.w && y >= h.y && y < h.y + h.h) { h.run.run(); return true; }
        }
        if (x >= 0 && x < W && y >= 0 && y < 32) {          // grab the header to move the menu
            drag = 1;
            grabX = (float) e.x() - ox;
            grabY = (float) e.y() - oy;
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        scroll -= (int) (sy * 24);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        int key = e.key();
        if (moving) { if (key == 256) moving = false; return true; }
        if (waiting >= 0) {
            if (key != 256) { Config.keys[waiting] = key; Config.save(); }
            waiting = -1;
        } else if (key == 256 || key == Config.keys[3]) {
            if (settings) settings = false; else if (closing == 0) closing = System.currentTimeMillis();
        } else {
            for (int i = 0; i < 3; i++) if (key == Config.keys[i]) {
                AkvRec.action(i);
                if (i == 1) { Config.collapsed = true; minecraft.setScreen(null); }
            }
        }
        return true;
    }

    @Override
    public void removed() {
        textures.values().forEach(t -> { if (t != null) minecraft.getTextureManager().release(t.id); });
        textures.clear();
    }
}
