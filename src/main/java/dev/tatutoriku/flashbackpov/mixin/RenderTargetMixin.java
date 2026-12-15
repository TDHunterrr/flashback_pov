package dev.tatutoriku.flashbackpov.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderTarget.class)
abstract class RenderTargetMixin {
    @Inject(method = "bindWrite", at = @At("RETURN"))
    private void pov$restore(boolean viewport, CallbackInfo ci) {
        if (PovRenderer.capturing && (Object)this == Minecraft.getInstance().getMainRenderTarget()) {
            PovRenderer.restoreUi();
        }
    }
}
