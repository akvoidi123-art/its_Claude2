package fcanudo.freeaim.mixin;

import fcanudo.freeaim.FreeAim;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

@Mixin(MouseHandler.class)
public class MouseMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;
    @Unique private LocalPlayer freeaim$player;

    /** Mouse movement moves the crosshair; the camera turns only near the screen edges. */
    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void freeaim$move(double seconds, CallbackInfo ci) {
        ci.cancel();
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        if (player != freeaim$player) {
            freeaim$player = player;
            FreeAim.cursorX = FreeAim.cursorY = 0;
        }
        var window = mc.getWindow();
        double halfW = window.getGuiScaledWidth() / 2.0;
        double halfH = window.getGuiScaledHeight() / 2.0;

        if (FreeAim.useOSMouse) {
            double[] x = new double[1], y = new double[1];
            GLFW.glfwGetCursorPos(window.handle(), x, y);
            FreeAim.cursorX = (x[0] / window.getScreenWidth()) * 2 * halfW - halfW;
            FreeAim.cursorY = (y[0] / window.getScreenHeight()) * 2 * halfH - halfH;
        } else {
            double s = mc.options.sensitivity().get() * 0.6000000238418579 + 0.20000000298023224;
            double scale = s * s * s * 8.0 / window.getGuiScale();
            FreeAim.cursorX += accumulatedDX * scale;
            FreeAim.cursorY += accumulatedDY * scale;
        }
        FreeAim.cursorX = Mth.clamp(FreeAim.cursorX, -halfW, halfW);
        FreeAim.cursorY = Mth.clamp(FreeAim.cursorY, -halfH, halfH);

        double speed = FreeAim.baseCameraSpeed * Math.min(seconds, 0.1);
        if (player.isScoping()) speed /= 32;
        double edgeX = FreeAim.horizontalPercentage / 50.0 - 1;
        double edgeY = FreeAim.verticalPercentage / 50.0 - 1;
        double nx = FreeAim.cursorX / halfW, ny = FreeAim.cursorY / halfH;
        double yaw = Math.abs(nx) > Math.abs(edgeX) ? Math.signum(nx) * speed : 0;
        double pitch = Math.abs(ny) > Math.abs(edgeY) ? Math.signum(ny) * speed : 0;
        // turn() multiplies its input by 0.15
        if (yaw != 0 || pitch != 0) player.turn(yaw / 0.15, pitch / 0.15);
    }
}
