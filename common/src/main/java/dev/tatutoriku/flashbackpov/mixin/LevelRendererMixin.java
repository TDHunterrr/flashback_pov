package dev.tatutoriku.flashbackpov.mixin;

import dev.tatutoriku.flashbackpov.PovRenderer;
import dev.tatutoriku.flashbackpov.PovCapture;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.phys.HitResult;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {

    @ModifyExpressionValue(method = "renderLevel", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;hitResult:Lnet/minecraft/world/phys/HitResult;"))
    private HitResult pov$outline(HitResult editorHit) {
        return PovRenderer.outlineHit(editorHit);
    }

    @Inject(method = "renderHitOutline", at = @At("HEAD"))
    private void pov$recordOutline(PoseStack stack, VertexConsumer vertices, Entity entity,
                                   double x, double y, double z, BlockPos pos, BlockState state, CallbackInfo ci) {
        PovCapture.recordOutline(pos);
    }
}
