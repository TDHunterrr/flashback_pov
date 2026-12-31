package dev.tatutoriku.flashbackpov.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GuiGraphics.class)
public interface ExtractorAccess {
    @Invoker("innerBlit")
    void pov$blit(ResourceLocation id, int x, int x2, int y, int y2, int z, float u, float u2, float v, float v2);
}
