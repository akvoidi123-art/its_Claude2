package ru.itemlook;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.client.gui.screens.DeathScreen;
public final class Effects {
 private static final Identifier MAIN_ID=Identifier.fromNamespaceAndPath("itemlook","health_main"), RARE_ID=Identifier.fromNamespaceAndPath("itemlook","health_rare"), DEATH_ID=Identifier.fromNamespaceAndPath("itemlook","death_aggressive");
 private static DynamicTexture mainTexture,rareTexture,deathTexture;
 private static long alertAt=-1,nextAlertAt,deathAt;
 private static boolean critical,wasDead,rareAlert;
 private static String deathLine;
 private static final String[] AGGRESSIVE={"позорник...","ezz...","тебя удалили?","лёгкая прогулка","даже не вспотел","без шансов","спасибо за фраг","какой ужас...","нищеброд..."};
 private static final String[] CALM={"тренируйся!","в следующий раз повезёт","не сдавайся!","бывает и такое","почти получилось","попробуй ещё раз","ты справишься!"};
 private Effects(){}
 static void resetHealth(){alertAt=-1;nextAlertAt=0;critical=false;rareAlert=false;}
 static void tick(Minecraft mc){
  var p=mc.player;
  if(p==null||mc.level==null){resetHealth();wasDead=false;deathLine=null;return;}
  boolean dead=mc.screen instanceof DeathScreen;
  if(dead&&!wasDead){int mode=ItemLook.get("effect.death",0);if(mode==1)deathLine=AGGRESSIVE[ThreadLocalRandom.current().nextInt(AGGRESSIVE.length)];else if(mode==2)deathLine=CALM[ThreadLocalRandom.current().nextInt(CALM.length)];else deathLine=null;deathAt=System.currentTimeMillis();}
  if(!dead)deathLine=null;wasDead=dead;
  if(ItemLook.get("effect.health",1)==0||mc.screen!=null||p.isDeadOrDying()){resetHealth();return;}
  float hp=p.getHealth();if(hp>7f){resetHealth();return;}
  boolean crit=hp<=3f;long now=System.currentTimeMillis();
  if(alertAt<0||crit!=critical){critical=crit;showAlert(now);}else if(now>=nextAlertAt)showAlert(now);
 }
 private static void showAlert(long now){alertAt=now;nextAlertAt=now+(critical?1000L:5000L);rareAlert=ThreadLocalRandom.current().nextInt(25)==0;playBell();}
 private static void playBell(){var ev=SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("itemlook","health_alert"));Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(ev,1f,1f));}
 private static DynamicTexture texture(String file,String name){try(var in=ItemLook.res(file)){if(in==null)return null;var image=NativeImage.read(in);var t=new DynamicTexture(()->name,image);Minecraft.getInstance().getTextureManager().register(Identifier.fromNamespaceAndPath("itemlook",name),t);return t;}catch(IOException e){e.printStackTrace();return null;}}
 private static DynamicTexture main(){if(mainTexture==null)mainTexture=texture("health_main.png","health_main");return mainTexture;}
 private static DynamicTexture rare(){if(rareTexture==null)rareTexture=texture("health_rare.png","health_rare");return rareTexture;}
 private static DynamicTexture death(){if(deathTexture==null)deathTexture=texture("death_aggressive.png","death_aggressive");return deathTexture;}
 static void renderHud(GuiGraphics g,net.minecraft.client.DeltaTracker delta){
  var mc=Minecraft.getInstance();if(mc.player==null||mc.screen!=null||alertAt<0)return;
  long elapsed=System.currentTimeMillis()-alertAt;if(elapsed>=500){rareAlert=false;return;}
  float a=elapsed<120?elapsed/120f:(500-elapsed)/380f;int tint=(Math.max(0,Math.min(255,(int)(a*185)))<<24)|0xFFFFFF;
  DynamicTexture t=rareAlert?rare():main();if(t==null)return;int w=mc.getWindow().getGuiScaledWidth(),h=mc.getWindow().getGuiScaledHeight();
  g.blit(RenderPipelines.GUI_TEXTURED,rareAlert?RARE_ID:MAIN_ID,0,0,0f,0f,w,h,t.getPixels().getWidth(),t.getPixels().getHeight(),t.getPixels().getWidth(),t.getPixels().getHeight(),tint);
 }
 public static void renderDeath(GuiGraphics g){
  var mc=Minecraft.getInstance();
  if(!(mc.screen instanceof DeathScreen))return;
  int sw=mc.getWindow().getGuiScaledWidth(),sh=mc.getWindow().getGuiScaledHeight();
  // Cover the complete vanilla death screen, including its text and buttons.
  g.fill(0,0,sw,sh,0xFF000000);
  if(deathLine==null)return;
  long age=System.currentTimeMillis()-deathAt;
  if(age<500L)return;
  float progress=Math.min(1f,(age-500L)/900f);
  float eased=1f-(1f-progress)*(1f-progress);
  int alpha=Math.max(0,Math.min(255,(int)(eased*255f)));
  int cx=sw/2,cy=sh/2;
  if(ItemLook.get("effect.death",0)==1){
   DynamicTexture t=death();
   if(t!=null){
    int targetW=Math.min(220,sw/3),targetH=Math.min(150,sh/3);
    int w=Math.max(1,(int)(targetW*eased)),h=Math.max(1,(int)(targetH*eased));
    int imageAlpha=(int)(alpha*0.67f);
    g.blit(RenderPipelines.GUI_TEXTURED,DEATH_ID,cx-w/2,cy-targetH/2-h/2,0f,0f,w,h,t.getPixels().getWidth(),t.getPixels().getHeight(),t.getPixels().getWidth(),t.getPixels().getHeight(),(imageAlpha<<24)|0xFFFFFF);
   }
  }
  int textY=cy+Math.min(90,mc.font.lineHeight+8);
  g.drawString(mc.font,deathLine,cx-mc.font.width(deathLine)/2,textY,(alpha<<24)|0xFFFFFF);
 }
}
