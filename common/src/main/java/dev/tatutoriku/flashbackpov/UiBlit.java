package dev.tatutoriku.flashbackpov;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import dev.tatutoriku.flashbackpov.mixin.GameRendererAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;

/** Screen-space drawing shared by capture and playback. Render thread only. */
final class UiBlit {
    private UiBlit() {}

    // Both live and replay textures are bottom-up, premultiplied RGBA.
    static void composite(int texture) {
        var window = Minecraft.getInstance().getWindow();
        float w = (float)(window.getWidth() / window.getGuiScale());
        float h = (float)(window.getHeight() / window.getGuiScale());
        blit(texture, 0, 0, w, h, false, false);
    }

    static void blit(int texture, float x, float y, float w, float h, boolean topDown) {
        blit(texture, x, y, w, h, topDown, false);
    }

    static void blitLayer(int texture, UiRect r, byte[] pixels, int stride) {
        boolean extend = (r.x() > 0 || r.y() > 0) && UiRect.hasBackdrop(pixels, stride);
        blit(texture, r.x(), r.y(), r.width(), r.height(), false, extend);
    }

    /**
     * Blur the replay world behind a recorded menu with the vanilla menu blur.
     * @param fraction radius as a fraction of the frame height, so exports at any size match the recording
     */
    static void blurWorld(float fraction) {
        var mc = Minecraft.getInstance();
        var effect = ((GameRendererAccess)mc.gameRenderer).pov$blurEffect();
        var main = mc.getMainRenderTarget();
        float radius = fraction * main.height;
        if (effect == null || radius < 1) return;
        effect.setUniform("Radius", radius);
        effect.process(mc.getTimer().getGameTimeDeltaTicks());
        main.bindWrite(false);
    }

    private static void blit(int texture, float x, float y, float w, float h, boolean topDown, boolean extend) {
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        var quad = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        float top = topDown ? 0 : 1;
        quad.addVertex(x, y, 0).setUv(0, top);
        quad.addVertex(x, y+h, 0).setUv(0, 1-top);
        quad.addVertex(x+w, y+h, 0).setUv(1, 1-top);
        quad.addVertex(x+w, y, 0).setUv(1, top);
        // Extend just the menu shade, never the hotbar, inventory slots or cursor.
        if (extend && y > 0) {
            shade(quad, 0, 0, w, y, 1);
            shade(quad, 0, y+h, w, y+h+y, 0);
        }
        if (extend && x > 0) {
            shade(quad, 0, 0, x, h, 1);
            shade(quad, x+w, 0, x+w+x, h, 1);
        }
        BufferUploader.drawWithShader(quad.buildOrThrow());
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableDepthTest();
    }

    static void patch(int texture, org.joml.Matrix4f pose, int x, int y,
                      dev.tatutoriku.flashbackpov.track.HudTrack.Region r) {
        float u = (float)r.u()/r.width(), v = 1f-(float)r.v()/r.height();
        float u2 = u+16f/r.width(), v2 = v-16f/r.height();
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        try {
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            var quad = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            quad.addVertex(pose,x,y,0).setUv(u,v);
            quad.addVertex(pose,x,y+16,0).setUv(u,v2);
            quad.addVertex(pose,x+16,y+16,0).setUv(u2,v2);
            quad.addVertex(pose,x+16,y,0).setUv(u2,v);
            BufferUploader.drawWithShader(quad.buildOrThrow());
        } finally {
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
        }
    }

    private static void shade(BufferBuilder quad, float x, float y, float right, float bottom, float v) {
        quad.addVertex(x, y, 0).setUv(0, v);
        quad.addVertex(x, bottom, 0).setUv(0, v);
        quad.addVertex(right, bottom, 0).setUv(0, v);
        quad.addVertex(right, y, 0).setUv(0, v);
    }
}
