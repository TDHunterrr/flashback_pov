package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Screen.class)
abstract class ScreenMixin {
    @WrapMethod(method = "renderBlurredBackground")
    private void pov$blur(float partialTick, Operation<Void> original) {
        PovRenderer.blurMenu(() -> original.call(partialTick));
    }
}
