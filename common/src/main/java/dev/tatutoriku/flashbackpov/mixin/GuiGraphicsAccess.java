package dev.tatutoriku.flashbackpov.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiGraphicsExtractor.class)
public interface GuiGraphicsAccess {
    @Accessor("mouseX") int pov$mouseX();
    @Accessor("mouseY") int pov$mouseY();
}
