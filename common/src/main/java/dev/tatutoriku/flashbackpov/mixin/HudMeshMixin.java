package dev.tatutoriku.flashbackpov.mixin;

import com.mojang.blaze3d.vertex.BufferUploader;
import dev.tatutoriku.flashbackpov.HudCommands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BufferUploader.class)
abstract class HudMeshMixin {
    @Inject(method = {"drawWithShader", "draw"}, at = @At("HEAD"))
    private static void pov$mesh(CallbackInfo ci) {
        HudCommands.mesh();
    }
}
