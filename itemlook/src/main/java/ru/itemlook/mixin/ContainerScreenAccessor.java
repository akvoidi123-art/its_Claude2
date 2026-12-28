package ru.itemlook.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccessor {
    @Accessor("leftPos") int itemlook$getLeftPos();
    @Accessor("topPos") int itemlook$getTopPos();
    @Accessor("imageWidth") int itemlook$getImageWidth();
    @Accessor("imageHeight") int itemlook$getImageHeight();
}
