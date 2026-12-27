package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    // Flashback's editor cancels grabMouse() (leaving the mouseGrabbed field false)
    // and overrides isMouseGrabbed(). In MC 26.3's SDL3 path, onMove() reads the raw
    // field instead, so it falls back to window-clamped x/y deltas and stops at edges.
    @ModifyExpressionValue(method = "onMove", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/MouseHandler;mouseGrabbed:Z"))
    private boolean pov$relativeMove(boolean grabbed) {
        return grabbed || ((MouseHandler) (Object) this).isMouseGrabbed();
    }
}
