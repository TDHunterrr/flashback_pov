package dev.tatutoriku.flashbackpov.mixin;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GameRenderer.class)
public interface GameRendererAccess {
    // processBlurEffect always uses the viewer's option. Playback needs the recorded radius.
    @Accessor("blurEffect") PostChain pov$blurEffect();
}
