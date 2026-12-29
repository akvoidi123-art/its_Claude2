package ru.itemlook;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Animated Plushki Visuals launcher. Heavy artwork is deliberately avoided in the render loop. */
public final class VisualsMenu extends Screen {
    private static final int[] COLORS = {0xA85CFF, 0xFF4FCB, 0x477BFF, 0x22B8D6, 0x45C878, 0xFFB347, 0xF04D70};
    private static final String[] COLOR_NAMES = {"Фиолетовый","Розовый","Синий","Бирюзовый","Зелёный","Золотой","Красный"};
    private static final String[] STYLES = {"Версия 1.5.0","Glitch","Liquid Glass"};
    private record Hit(int x, int y, int w, int h, Runnable action) {}
    private final List<Hit> hits = new ArrayList<>();
    private String page = "home";
    private long opened = System.nanoTime();
    private long transition = opened;
    private long selfDestructAt;
    private long destructOpenedAt;
    private boolean animations = true;
    private int style, color, speed = 1, intensity = 1;

    public VisualsMenu() {
        super(Component.literal("Plushki Visuals"));
        style = clamp(ItemLook.get("visuals.style", 2), 0, 2);
        color = clamp(ItemLook.get("visuals.color", 0), 0, COLORS.length - 1);
        speed = clamp(ItemLook.get("visuals.speed", 1), 0, 2);
        intensity = clamp(ItemLook.get("visuals.intensity", 1), 0, 2);
        animations = ItemLook.get("visuals.animations", 1) != 0;
    }

    private static int clamp(int n, int min, int max) { return Math.max(min, Math.min(max, n)); }
    private float elapsed(long from) { return (System.nanoTime() - from) / 1_000_000_000f; }
    private float speedFactor() { return speed == 0 ? .65f : speed == 2 ? 1.5f : 1f; }
    private int accent() { return COLORS[color]; }
    private int alpha(int rgb, float a) { return (clamp(Math.round(a * 255), 0, 255) << 24) | (rgb & 0xFFFFFF); }
    private void hit(int x, int y, int w, int h, Runnable action) { hits.add(new Hit(x,y,w,h,action)); }
    private void changePage(String next) { page = next; transition = System.nanoTime(); }
    private void save(String key, int value) { ItemLook.set("visuals." + key, value); }

    private void panel(GuiGraphics g, int x, int y, int w, int h, int fill, int edge) {
        if (style == 0) {
            g.fill(x, y, x+w, y+h, 0xD02D2D35);
            g.fill(x, y, x+w, y+2, 0xFFB7B7C2);
            g.fill(x, y+h-2, x+w, y+h, 0xFF17171D);
            g.fill(x, y, x+2, y+h, 0xFFB7B7C2);
            g.fill(x+w-2, y, x+w, y+h, 0xFF17171D);
        } else if (style == 1) {
            g.fill(x, y, x+w, y+h, alpha(0x100C20, .92f));
            g.fill(x, y, x+w, y+1, alpha(edge, .95f));
            g.fill(x, y+h-1, x+w, y+h, alpha(edge, .75f));
            g.fill(x, y, x+1, y+h, alpha(0xFF4ACB, .75f));
            g.fill(x+w-1, y, x+w, y+h, alpha(0x42E9FF, .75f));
            if (((x + y) / 7) % 2 == 0) g.fill(x+5,y+2,x+Math.min(w-5, w/3),y+3,alpha(0xFF4ACB,.8f));
        } else {
            g.fill(x, y, x+w, y+h, alpha(fill, .58f));
            g.fill(x, y, x+w, y+1, alpha(0xFFFFFF, .7f));
            g.fill(x, y+h-1, x+w, y+h, alpha(edge, .8f));
            g.fill(x, y, x+1, y+h, alpha(0xFFFFFF, .42f));
            g.fill(x+w-1, y, x+w, y+h, alpha(edge, .7f));
            g.fill(x+3,y+3,x+w-3,y+4,alpha(0xFFFFFF,.13f));
        }
    }

    private void label(GuiGraphics g, String value, int cx, int cy, int color, float a) {
        int x = cx-font.width(value)/2, y = cy-font.lineHeight/2;
        if (style == 1) {
            g.drawString(font, value, x-1, y, alpha(0xFF4ACB,a*.55f));
            g.drawString(font, value, x+1, y, alpha(0x42E9FF,a*.55f));
        }
        g.drawString(font, value, x, y, alpha(color,a));
    }

    private void button(GuiGraphics g, String value, int x, int y, int w, int h, int tint, boolean danger, Runnable action) {
        int base = danger ? 0x741A28 : 0x17142B;
        boolean hover = false;
        panel(g,x,y,w,h,base,danger?0xFF526D:tint);
        g.fill(x+2,y+2,x+w-2,y+h-2,alpha(danger?0x5D1726:tint,.10f));
        label(g,value,x+w/2,y+h/2,0xFFFFFF,1);
        hit(x,y,w,h,action);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        hits.clear();
        float t = elapsed(opened) * speedFactor();
        float bob = animations ? (float)Math.sin(t*1.25f)*2.2f : 0;
        int a = accent();
        g.fill(0,0,width,height,0x99060413);
        // Subtle ambient particles: fixed count and no per-frame texture work.
        if (animations) {
            int count = intensity == 0 ? 4 : intensity == 1 ? 8 : 13;
            for (int i=0;i<count;i++) {
                float phase = t*.35f + i*2.399f;
                int x = (int)(width*(.12f + .76f*((i*37%97)/97f)) + Math.sin(phase+i)*9);
                int y = (int)(height*(.18f + .68f*((i*53%89)/89f)) + Math.cos(phase*.8f+i)*7);
                g.fill(x,y,x+2,y+2,alpha(a,.28f));
            }
        }

        if (selfDestructAt != 0) {
            float burst = elapsed(selfDestructAt);
            for (int i=0;i<28;i++) {
                double angle = i * 2.399;
                float distance = burst * (55 + (i%5)*13);
                int x = (int)(width/2.0 + Math.cos(angle)*distance);
                int y = (int)(height/2.0 + Math.sin(angle)*distance);
                int size = Math.max(1,4-(int)(burst*4));
                g.fill(x,y,x+size,y+size,alpha(i%3==0?0xFF475B:a,Math.max(0,1-burst)));
            }
            g.fill(0,0,width,height,alpha(0xFF182A,Math.min(.5f,burst*.55f)));
            if (burst > 1.05f) minecraft.setScreen(null);
            return;
        }

        float intro = animations ? Math.min(1, elapsed(opened)*speedFactor()/1.15f) : 1;
        float eased = intro*intro*(3-2*intro);
        int center = width/2;
        if (page.equals("home")) {
            int titleY = (int)(height*.27f - eased*height*.11f + bob);
            label(g,"Plushki",center,titleY,a,1);
            label(g,"Visuals",center,titleY+27,0xFFFFFF,1);
            label(g,"v1.6.0",center,titleY+51,0xD9C6FF,.95f);
            String[] names={"Открыть меню","Настройки","О моде","Закрыть"};
            int y0=(int)(height*.48f);
            for(int i=0;i<names.length;i++) {
                final int n=i;
                float appear=animations?Math.max(0,Math.min(1,(elapsed(opened)*speedFactor()-.35f-i*.13f)/.32f)):1;
                if(appear<=0) continue;
                int y=y0+i*43+(int)((1-appear)*13);
                int w=250,x=center-w/2;
                button(g,names[i],x,y,w,34,a,i==3,()->{
                    if(n==0) minecraft.setScreen(new Menu());
                    else if(n==1) changePage("settings");
                    else if(n==2) changePage("about");
                    else minecraft.setScreen(null);
                });
            }
        } else {
            label(g,page.equals("settings")?"Настройки":"Развитие Plushki",center,Math.max(35,(int)(height*.17f+bob)),a,1);
            if(page.equals("settings")) {
                int left=center-170, y=(int)(height*.30f);
                label(g,"Стиль интерфейса",center,y,0xFFFFFF,1);
                for(int i=0;i<3;i++) {
                    final int n=i; int x=left+i*116;
                    button(g,STYLES[i],x,y+20,108,32,i==style?a:0x77718A,false,()->{style=n;save("style",n);});
                }
                label(g,"Цвет меню",center,y+83,0xFFFFFF,1);
                for(int i=0;i<COLORS.length;i++) {
                    int x=center-(COLORS.length*30)/2+i*30;
                    g.fill(x,y+101,x+20,y+121,alpha(COLORS[i],1));
                    if(i==color) { g.fill(x-3,y+98,x+23,y+101,0xFFFFFFFF); g.fill(x-3,y+121,x+23,y+124,0xFFFFFFFF); }
                    final int n=i; hit(x-4,y+95,28,30,()->{color=n;save("color",n);});
                }
                label(g,"Скорость анимаций",center,y+148,0xFFFFFF,1);
                String[] speeds={"Медленно","Обычно","Быстро"};
                for(int i=0;i<3;i++){final int n=i;button(g,speeds[i],left+i*116,y+166,108,30,i==speed?a:0x77718A,false,()->{speed=n;save("speed",n);});}
                label(g,"Интенсивность эффектов",center,y+214,0xFFFFFF,1);
                String[] levels={"Слабая","Обычная","Насыщенная"};
                for(int i=0;i<3;i++){final int n=i;button(g,levels[i],left+i*116,y+232,108,30,i==intensity?a:0x77718A,false,()->{intensity=n;save("intensity",n);});}
                button(g,animations?"Анимации: включены":"Анимации: выключены",center-125,y+278,250,30,a,false,()->{animations=!animations;save("animations",animations?1:0);});
            } else {
                String[] history={"1.3.0 — стили оформления GUI","1.3.1 — исправления интерфейса","1.3.2 — выбор изображений GUI","1.4.0 — библиотека изображений","1.5.0 — расширение настроек и эффектов","1.6.0 — Plushki Visuals"};
                for(int i=0;i<history.length;i++) label(g,history[i],center,(int)(height*.29f)+i*25,0xFFFFFF,.95f);
            }
            button(g,"← Назад",center-90,height-58,180,34,a,false,()->changePage("home"));
        }

        // Two-stage emergency control: first lift the red safety lid, then trigger a harmless visual shutdown.
        int dcx = width - 25, dcy = 21;
        panel(g,dcx-16,dcy-10,32,22,0xFF5A101C,0xFFFF465B);
        g.fill(dcx-10,dcy-5,dcx+10,dcy+8,0xFFFF263F);
        g.fill(dcx-7,dcy-3,dcx+7,dcy+5,0xFFB80F2C);
        float lid = destructOpenedAt == 0 ? 0 : Math.min(1, elapsed(destructOpenedAt)/.42f);
        g.pose().pushMatrix();
        g.pose().translate(dcx+13,dcy-5);
        g.pose().rotate(-lid*1.35f);
        g.fill(-24,-5,0,1,0xCCF5FAFF);
        g.fill(-24,-8,-21,4,0xFFFFFFFF);
        g.pose().popMatrix();
        label(g,"!",dcx,dcy+1,0xFFFFFFFF,1);
        hit(dcx-19,dcy-15,38,34,()->{
            if (destructOpenedAt == 0 || elapsed(destructOpenedAt) > 4f) destructOpenedAt = System.nanoTime();
            else if (elapsed(destructOpenedAt) >= .35f) selfDestructAt = System.nanoTime();
        });
        if (animations && intensity==2 && page.equals("home")) {
            int x=center-12,y=(int)(height*.91f);
            label(g,"Новый стиль. Те же Plushki",center,y,a,.72f);
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        if(e.button()!=0) return super.mouseClicked(e,doubleClick);
        for(int i=hits.size()-1;i>=0;i--){Hit h=hits.get(i);if(e.x()>=h.x&&e.x()<h.x+h.w&&e.y()>=h.y&&e.y()<h.y+h.h){h.action.run();return true;}}
        return true;
    }
}
