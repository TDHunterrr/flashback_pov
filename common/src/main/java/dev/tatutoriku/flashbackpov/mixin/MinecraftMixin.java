package dev.tatutoriku.flashbackpov.mixin;

import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    // Override only the rendered view. The editor camera and server spectate state stay intact.
    @Inject(method = "getCameraEntity", at = @At("HEAD"), cancellable = true)
    private void pov$camera(CallbackInfoReturnable<Entity> cir) {
        var target = PovRenderer.cameraTarget();
        if (target != null) cir.setReturnValue(target);
    }
}
