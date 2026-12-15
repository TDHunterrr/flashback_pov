package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.moulberry.flashback.record.Recorder;
import dev.tatutoriku.flashbackpov.PovRenderer;
import dev.tatutoriku.flashbackpov.PovRecording;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.nio.file.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Recorder.class, remap = false)
abstract class RecorderMixin implements PovRecording {
    @Unique private boolean pov$enabled = PovRecording.autoStart();

    @Override public boolean pov$enabled() { return pov$enabled; }
    @Override public void pov$setEnabled(boolean enabled) { pov$enabled = enabled; }

    // Only advance Flashback's timeline. Vanilla still pauses the integrated server.
    @ModifyExpressionValue(method = "endTick", at = @At(
            value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;isPaused()Z", remap = true))
    private boolean pov$includeMenus(boolean paused) {
        return paused && !PovRecording.includePause((Recorder)(Object)this);
    }

    @Inject(method = "endTick", at = @At("HEAD"))
    private void pov$flush(boolean close, CallbackInfo ci) {
        PovRenderer.endTick((Recorder)(Object)this, close);
        if (close) pov$enabled = false;
    }

    @Inject(method = "finish", at = @At("HEAD"))
    private void pov$release(CallbackInfoReturnable<Path> cir) {
        pov$enabled = false;
        PovRenderer.release((Recorder)(Object)this);
    }
}
