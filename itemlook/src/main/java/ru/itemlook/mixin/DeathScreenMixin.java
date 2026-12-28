package ru.itemlook.mixin;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.itemlook.Effects;
@Mixin(DeathScreen.class)
public class DeathScreenMixin {
 @Inject(method="render",at=@At("TAIL"))
 private void itemlook$renderDeathText(GuiGraphics graphics,int mouseX,int mouseY,float partialTick,CallbackInfo ci){Effects.renderDeath(graphics);}
}
