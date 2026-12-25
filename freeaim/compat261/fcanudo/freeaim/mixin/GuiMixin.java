package fcanudo.freeaim.mixin;

import fcanudo.freeaim.FreeAim;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Draws the crosshair, the attack indicator and the spyglass at the cursor. */
@Mixin(Gui.class)
public class GuiMixin {
    @Inject(method = "extractCrosshair", at = @At("HEAD"))
    private void freeaim$push(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
        graphics.pose().pushMatrix();
        graphics.pose().translate((float) FreeAim.cursorX, (float) FreeAim.cursorY);
    }

    @Inject(method = "extractCrosshair", at = @At("RETURN"))
    private void freeaim$pop(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
        graphics.pose().popMatrix();
    }

    @Shadow @Final private static net.minecraft.resources.Identifier SPYGLASS_SCOPE_LOCATION;

    @Inject(method = "extractSpyglassOverlay", at = @At("HEAD"), cancellable = true)
    private void freeaim$spyglass(GuiGraphicsExtractor graphics, float scale, CallbackInfo ci) {
        int w = graphics.guiWidth(), h = graphics.guiHeight();
        float min = Math.min(w, h);
        int size = (int) (min * Math.min(w / min, h / min) * scale);
        int x = (w - size) / 2 + (int) FreeAim.cursorX;
        int y = (h - size) / 2 + (int) FreeAim.cursorY;
        int r = x + size, b = y + size;
        graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, SPYGLASS_SCOPE_LOCATION, x, y, 0f, 0f, size, size, size, size);
        graphics.fill(0, b, w, h, 0xFF000000);
        graphics.fill(0, 0, w, y, 0xFF000000);
        graphics.fill(0, y, x, b, 0xFF000000);
        graphics.fill(r, y, w, b, 0xFF000000);
        ci.cancel();
    }
}
