package dev.tatutoriku.flashbackpov.mixin;

import dev.tatutoriku.flashbackpov.PovControls;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.InputWithModifiers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Button.class)
abstract class ButtonMixin {
    @Inject(method = "onPress", at = @At("HEAD"), cancellable = true)
    private void pov$keepPause(InputWithModifiers input, CallbackInfo ci) {
        if (PovControls.handleRecordingButton((Button)(Object)this)) ci.cancel();
    }
}
