package dev.tatutoriku.flashbackpov.mixin;

import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
abstract class ScreenMixin {
    // The vanilla menu blur ends by rebinding the main target.
    @Inject(method = "renderBlurredBackground", at = @At("RETURN"))
    private void pov$resume(CallbackInfo ci) { PovRenderer.bindLayer(); }
}
