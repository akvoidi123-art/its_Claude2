package fcanudo.freeaim.config;

import dev.isxander.yacl3.api.*;
import dev.isxander.yacl3.api.controller.BooleanControllerBuilder;
import dev.isxander.yacl3.api.controller.FloatSliderControllerBuilder;
import fcanudo.freeaim.FreeAim;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class ConfigScreen {
    static Screen create(Screen parent) {
        return YetAnotherConfigLib.createBuilder()
                .title(Component.literal("FreeAim Settings"))
                .category(ConfigCategory.createBuilder()
                        .name(Component.literal("FreeAim settings"))
                        .option(toggle("Use operating system cursor", "Use the OS cursor position instead of mouse movement deltas. Works best together with custom cursor locking.",
                                () -> FreeAim.useOSMouse, v -> FreeAim.useOSMouse = v))
                        .option(toggle("Use custom cursor locking", "Hides the cursor instead of locking it to the Minecraft window.",
                                () -> FreeAim.useCustomCursorLocking, v -> FreeAim.useCustomCursorLocking = v))
                        .option(slider("Camera speed", "Camera movement speed while on edges.", 200f, 1000f, 1f,
                                () -> FreeAim.baseCameraSpeed, v -> FreeAim.baseCameraSpeed = v))
                        .option(slider("Vertical boundary screen percentage", "How close to the edge the cursor has to move until the camera rotates vertically.", 90f, 100f, 0.1f,
                                () -> FreeAim.verticalPercentage, v -> FreeAim.verticalPercentage = v))
                        .option(slider("Horizontal boundary screen percentage", "How close to the edge the cursor has to move until the camera rotates horizontally.", 90f, 100f, 0.1f,
                                () -> FreeAim.horizontalPercentage, v -> FreeAim.horizontalPercentage = v))
                        .build())
                .save(FreeAim::save)
                .build()
                .generateScreen(parent);
    }

    private static Option<Boolean> toggle(String name, String text, Supplier<Boolean> get, Consumer<Boolean> set) {
        return Option.<Boolean>createBuilder()
                .name(Component.literal(name))
                .description(OptionDescription.createBuilder().text(Component.literal(text)).build())
                .binding(false, get, set)
                .controller(BooleanControllerBuilder::create)
                .build();
    }

    private static Option<Float> slider(String name, String text, float def, float max, float step, Supplier<Float> get, Consumer<Float> set) {
        return Option.<Float>createBuilder()
                .name(Component.literal(name))
                .description(OptionDescription.createBuilder().text(Component.literal(text)).build())
                .binding(def, get, set)
                .controller(o -> FloatSliderControllerBuilder.create(o).range(0f, max).step(step))
                .build();
    }
}
