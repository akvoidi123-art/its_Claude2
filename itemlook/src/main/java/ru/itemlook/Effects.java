package ru.itemlook;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

public final class Effects {
 private static final Identifier MAIN_ID=Identifier.fromNamespaceAndPath("itemlook","health_main");
 private static final Identifier RARE_ID=Identifier.fromNamespaceAndPath("itemlook","health_rare");
 private static final Identifier DEATH_ID=Identifier.fromNamespaceAndPath("itemlook","death_aggressive");
 private static DynamicTexture mainTexture,rareTexture,deathTexture;
 private static long alertAt=-1,nextAlertAt,deathAt;
 private static boolean critical,wasDeathScreen,rareAlert;
 private static String deathLine;
 private static final String[] AGGRESSIVE={"ezz...","нищеброд...","лох...","нуб...","лошара...","бомж...","нищук...","голодранец...","слабак...","дно...","позор...","отброс..."};
 private static final String[] CALM={"ты сможешь!","не унывай!","бывает!","ещё одна попытка!","всё впереди!","держись!","не сдавайся!","почти получилось!","удачи в следующий раз!","верь в себя!"};
 private static final long DEATH_SCREEN_MS=3000L;
 private Effects(){}

 static void resetHealth(){alertAt=-1;nextAlertAt=0;critical=false;rareAlert=false;}
 static void resetDeath(){deathLine=null;deathAt=0;wasDeathScreen=false;}
 private static boolean deathFeatureEnabled(){ return ItemLook.get("effect.death",0)!=0; }

 static void tick(Minecraft mc){
  var p=mc.player;
  // auto respawn: after the death phrase has been shown, or after one second without a phrase
  if(p!=null&&mc.screen instanceof DeathScreen&&wasDeathScreen&&ItemLook.get("effect.autorespawn",0)!=0
          &&!Vstavai.dying()&&System.currentTimeMillis()-deathAt>=(deathFeatureEnabled()?DEATH_SCREEN_MS:1000L)){
   p.respawn();
   mc.setScreen(null);
   resetDeath();
   return;
  }
  if(p==null){resetHealth();resetDeath();return;}
  if(mc.level==null){resetHealth();resetDeath();return;}

  long now=System.currentTimeMillis();
  boolean deathScreen=mc.screen instanceof DeathScreen;
  if(deathScreen&&!wasDeathScreen){
   int mode=ItemLook.get("effect.death",0);
   deathLine=mode==1?AGGRESSIVE[ThreadLocalRandom.current().nextInt(AGGRESSIVE.length)]
           :mode==2?CALM[ThreadLocalRandom.current().nextInt(CALM.length)]:null;
   deathAt=now+(Vstavai.on()?5000L:0L);
  }

  wasDeathScreen=deathScreen;
  if(deathLine!=null&&now-deathAt>=DEATH_SCREEN_MS)deathLine=null;

  if(Vstavai.on()||ItemLook.get("effect.health",1)==0||mc.screen!=null||p.isDeadOrDying()){resetHealth();return;}
  float hp=p.getHealth();
  if(hp>7f){resetHealth();return;}
  boolean crit=hp<=3f;
  if(alertAt<0||crit!=critical){critical=crit;showAlert(now);}
  else if(now>=nextAlertAt)showAlert(now);
 }

 private static void showAlert(long now){
  alertAt=now;
  nextAlertAt=now+(critical?1000L:3000L);
  rareAlert=ThreadLocalRandom.current().nextInt(25)==0;
  playBell();
 }
 private static void playBell(){
  var ev=SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("itemlook","health_alert"));
  Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(ev,1f,1f));
 }
 private static DynamicTexture texture(String file,String name){
  try(var in=ItemLook.res(file)){
   if(in==null)return null;
   var image=NativeImage.read(in);
   var t=new DynamicTexture(()->name,image);
   Minecraft.getInstance().getTextureManager().register(Identifier.fromNamespaceAndPath("itemlook",name),t);
   return t;
  }catch(IOException e){e.printStackTrace();return null;}
 }
 private static DynamicTexture main(){if(mainTexture==null)mainTexture=texture("health_main.png","health_main");return mainTexture;}
 private static DynamicTexture rare(){if(rareTexture==null)rareTexture=texture("health_rare.png","health_rare");return rareTexture;}
 private static DynamicTexture death(){if(deathTexture==null)deathTexture=texture("death_aggressive.png","death_aggressive");return deathTexture;}

 static void renderHud(GuiGraphics g,net.minecraft.client.DeltaTracker delta){
  Vstavai.renderHearts(g);
  Hud.render(g);
  if(Minecraft.getInstance().screen==null)Vstavai.renderDeath(g);
  // "Абсурд": the light map is already at its limit, a white veil washes the picture out further
  if(Minecraft.getInstance().level!=null&&ItemLook.get("world.absurd",0)==1) g.fill(0,0,g.guiWidth(),g.guiHeight(),0x50FFFFFF);
  var mc=Minecraft.getInstance();
  if(mc.player==null)return;
  if(mc.screen!=null||alertAt<0)return;
  long elapsed=System.currentTimeMillis()-alertAt;
  if(elapsed>=500){rareAlert=false;return;}
  float a=elapsed<120?elapsed/120f:(500-elapsed)/380f;
  int tint=(Math.max(0,Math.min(255,(int)(a*185)))<<24)|0xFFFFFF;
  DynamicTexture t=rareAlert?rare():main();
  if(t==null)return;
  int w=mc.getWindow().getGuiScaledWidth(),h=mc.getWindow().getGuiScaledHeight();
  g.blit(RenderPipelines.GUI_TEXTURED,rareAlert?RARE_ID:MAIN_ID,0,0,0f,0f,w,h,
          t.getPixels().getWidth(),t.getPixels().getHeight(),t.getPixels().getWidth(),t.getPixels().getHeight(),tint);
 }

 public static void renderDeath(GuiGraphics g){
  if(!(Minecraft.getInstance().screen instanceof DeathScreen))return;
  renderDeathOverlay(g);
  Vstavai.renderDeath(g);
 }

 private static void renderDeathOverlay(GuiGraphics g){
  var mc=Minecraft.getInstance();
  if(!deathFeatureEnabled()||deathLine==null)return;
  long age=System.currentTimeMillis()-deathAt;
  if(age<0||age>=DEATH_SCREEN_MS)return;
  int sw=mc.getWindow().getGuiScaledWidth(),sh=mc.getWindow().getGuiScaledHeight();
  // Only cover the game while an actual death message is active.
  g.fill(0,0,sw,sh,0xFF000000);
  if(age<500L)return;

  float fadeIn=Math.max(0f,Math.min(1f,(age-500L)/450f));
  fadeIn=fadeIn*fadeIn*(3f-2f*fadeIn);
  float fadeOut=age>2600L?Math.max(0f,Math.min(1f,(DEATH_SCREEN_MS-age)/400f)):1f;
  int alpha=Math.max(0,Math.min(255,(int)(255f*fadeIn*fadeOut)));
  int cx=sw/2,cy=sh/2;

  if(ItemLook.get("effect.death",0)==1){
   DynamicTexture t=death();
   if(t!=null){
    int maxW=Math.min(360,sw*3/5),maxH=Math.min(260,sh/2);
    float fit=Math.min(maxW/(float)t.getPixels().getWidth(),maxH/(float)t.getPixels().getHeight());
    int targetW=Math.max(1,(int)(t.getPixels().getWidth()*fit));
    int targetH=Math.max(1,(int)(t.getPixels().getHeight()*fit));
    int w=Math.max(1,(int)(targetW*fadeIn)),h=Math.max(1,(int)(targetH*fadeIn));
    int imageAlpha=(int)(alpha*0.40f);
    g.blit(RenderPipelines.GUI_TEXTURED,DEATH_ID,cx-w/2,cy-h/2,0f,0f,w,h,
            t.getPixels().getWidth(),t.getPixels().getHeight(),t.getPixels().getWidth(),t.getPixels().getHeight(),
            (imageAlpha<<24)|0xFFFFFF);
   }
  }

  g.pose().pushMatrix();
  g.pose().translate(cx,cy);
  g.pose().scale(2.2f,2.2f);
  g.drawString(mc.font,deathLine,-mc.font.width(deathLine)/2,-mc.font.lineHeight/2,(alpha<<24)|0xFFFFFF);
  g.pose().popMatrix();
 }
}
