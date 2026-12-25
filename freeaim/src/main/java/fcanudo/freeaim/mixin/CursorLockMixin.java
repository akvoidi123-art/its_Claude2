package fcanudo.freeaim.mixin;

import fcanudo.freeaim.FreeAim;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import org.lwjgl.glfw.GLFW;

@Mixin(InputConstants.class)
public class CursorLockMixin {
    @Inject(method = "grabOrReleaseMouse", at = @At("HEAD"), cancellable = true)
    private static void freeaim$lock(Window window, int mode, double x, double y, CallbackInfo ci) {
        if (!FreeAim.useCustomCursorLocking) return;
        int actual = mode == GLFW.GLFW_CURSOR_DISABLED ? GLFW.GLFW_CURSOR_HIDDEN : mode;
        GLFW.glfwSetInputMode(window.handle(), GLFW.GLFW_CURSOR, actual);
        ci.cancel();
    }
}
