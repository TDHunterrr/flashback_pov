package dev.tatutoriku.flashbackpov;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.moulberry.flashback.Flashback;
import com.moulberry.flashback.record.Recorder;
import com.moulberry.flashback.state.EditorStateManager;
import dev.tatutoriku.flashbackpov.track.Motion;
import net.minecraft.client.Camera;
import org.joml.Matrix4fc;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.player.AbstractClientPlayer;

/** All framebuffer work is confined to the render thread. */
public final class PovRenderer {
    private static Capture capture;
    private static Playback playback;
    private static Motion.View view, recordedView;
    private static float recordedFov;
    private static Motion.Hand recordedMain, recordedOff;
    public static boolean capturing;
    private static boolean pausedFrame;

    private static AbstractClientPlayer target;
    private static boolean renderingWorld, replayLayer;

    public static AbstractClientPlayer cameraTarget() {
        return renderingWorld && target != null && RenderSystem.isOnRenderThread() ? target : null;
    }

    public static AbstractClientPlayer handTarget() {
        return target != null && !target.isRemoved() && target.level() == Minecraft.getInstance().level ? target : null;
    }

    public static void beginWorld() {
        WorldClock.update();
        var mc = Minecraft.getInstance();
        var previous = target;
        target = null;
        view = recordedView = null;
        recordedMain = recordedOff = null;
        renderingWorld = true;
        replayLayer = false;
        var server = Flashback.getReplayServer();
        if (playback != null && playback.server != server) {
            playback.close();
            playback = null;
        }
        if (server == null || !FlashbackPov.settings.playback || mc.level == null) return;
        double time = Flashback.isExporting()
                ? Flashback.EXPORT_JOB.getSettings().startTick() + Flashback.EXPORT_JOB.getCurrentTickDouble()
                : server.getPartialReplayTick();
        var id = PovTimeline.select(EditorStateManager.getCurrent(), time);
        if (id == null) return;
        boolean self=PovKeyframe.SELF.equals(id);
        for (var player : mc.level.players()) {
            if (player != mc.player && !player.isRemoved() && (self ? player.getId()==server.getLocalPlayerId() : id.equals(player.getUUID()))) {
                target = player;
                break;
            }
        }
        // The recorder entity can arrive after frame zero. Camera samples are already in the archive.
        boolean local=self || target!=null && target.getId()==server.getLocalPlayerId();
        if (!local && target==null) return;
        if (playback == null || !playback.owner.equals(id)) {
            if (playback != null) playback.close();
            playback = new Playback(server, id, local);
        }
        view = playback.prepare(time);
        if (playback.inGap()) target = null;
        replayLayer = target!=null || local;
        if (target != null && target != previous) mc.gameRenderer.itemInHandRenderer.tick();
    }

    public static void endWorld() { renderingWorld = false; }

    public static boolean firstPerson() { return renderingWorld && (target!=null || view!=null); }

    public static Motion.View view() { return view; }

    public static double fov(double value) {
        recordedFov = (float)value;
        if (view == null) return value;
        var editor = EditorStateManager.getCurrent();
        return editor != null && editor.replayVisuals.overrideFov ? value : view.fov();
    }

    public static boolean wantsCamera() {
        var recorder=Flashback.RECORDER;
        return FlashbackPov.settings.camera && PovRecording.active(recorder)
                && (capture==null || capture.recorder!=recorder || capture.needsMotion(Minecraft.getInstance()));
    }

    public static Motion.Hand handProgress(AbstractClientPlayer player, boolean main, float swing, float equip) {
        if (!renderingWorld) return null;
        if (player == target && playback != null) return playback.hand(main);
        if (PovRecording.active(Flashback.RECORDER)) {
            var mc = Minecraft.getInstance();
            if (player == mc.player && mc.options.getCameraType().isFirstPerson()
                    && mc.gameRenderer.getMainCamera().getEntity() == player) {
                if (main) recordedMain = Motion.Hand.of(swing, equip);
                else recordedOff = Motion.Hand.of(swing, equip);
            }
        }
        return null;
    }

    public static void recordView(Matrix4fc transform) {
        var mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.getMainCamera();
        if (camera.getEntity() != mc.player || !mc.options.getCameraType().isFirstPerson()) return;
        var p = camera.getPosition();
        recordedView = Motion.View.capture(p.x, p.y, p.z, camera.getYRot(), camera.getXRot(), recordedFov, transform);
    }

    public static void endTick(Recorder recorder, boolean close) {
        if (capture != null && capture.recorder == recorder) capture.endTick(close);
    }

    static void stopSegment(Recorder recorder) {
        if (capture != null && capture.recorder == recorder) capture.stopSegment();
    }

    public static void release(Recorder recorder) {
        if (capture != null && capture.recorder == recorder) {
            capture.close();
            capture = null;
        }
    }

    public static boolean begin(GuiGraphics graphics) {
        Minecraft mc = Minecraft.getInstance();
        var recorder = Flashback.RECORDER;
        var server = Flashback.getReplayServer();
        if (capture != null && capture.recorder != recorder) {
            capture.close();
            capture = null;
        }
        if (server != null && replayLayer && FlashbackPov.settings.playback && playback != null && playback.server == server) {
            return playback.draw(mc, graphics);
        }
        boolean pausedMenu = PovRecording.pausedScreen(mc, recorder);
        if (capture != null && (!pausedMenu || !recorder.readyToWrite())) capture.resumeWorld();
        if (!PovRecording.active(recorder) || !recorder.readyToWrite() || recorder.isPaused()
                || mc.player == null || (mc.isPaused() && !pausedMenu)
                || mc.getOverlay() != null || mc.screen instanceof ReceivingLevelScreen)
            return false;

        var main = mc.getMainRenderTarget();
        if (main.width <= 0 || main.height <= 0) return false;
        if (capture == null) capture = new Capture(recorder, main.width, main.height);
        capture.sampleMotion(mc, recordedView, recordedMain, recordedOff, main.width, main.height);
        boolean stableMenu = mc.screen != null && FlashbackPov.settings.screens
                && (pausedMenu || mc.options.getMenuBackgroundBlurriness() > 0);
        if (capture.prepareUi(stableMenu)) {
            graphics.flush();
            if (pausedMenu) {
                // Vanilla renders the HUD, blur and menu normally on the frozen world.
                capture.pauseWorld(main);
                pausedFrame = true;
                return false;
            }
            capture.begin(main.width, main.height);
            capturing = true;
            RenderSystem.defaultBlendFunc();
        }
        return false;
    }

    private static int worldPass;
    public static void restoreUi() {
        if (worldPass == 0) {
            bindLayer();
        }
    }

    public static void worldPass(Runnable draw) {
        if (!capturing) { draw.run(); return; }
        worldPass++;
        try {
            Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
            draw.run();
        } finally {
            if (--worldPass == 0) bindLayer();
        }
    }

    public static void bindLayer() {
        if (capturing) capture.activeLayer().bindWrite(false);
    }

    public static void blurMenu(Runnable blur) {
        if (!capturing || Minecraft.getInstance().options.getMenuBackgroundBlurriness() < 1) {
            blur.run();
            return;
        }
        // Vanilla alternates between its scratch and main targets. Redirecting a blur
        // pass into the HUD would clear the hotbar and capture the world as UI.
        worldPass(() -> {
            composite(capture.activeLayer().getColorTextureId());
            capture.mergeMenu();
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
            blur.run();
            capture.beginMenu();
        });
    }

    public static void afterHud(GuiGraphics graphics) {
        if (capturing && !FlashbackPov.settings.screens) {
            graphics.flush();
            finish();
        }
    }

    public static void finish() {
        if (!capturing && !pausedFrame) return;
        boolean paused = pausedFrame;
        capturing = pausedFrame = false;
        Minecraft mc = Minecraft.getInstance();
        try {
            capture.sample(paused ? mc.getMainRenderTarget() : capture.layer, paused);
        } catch (RuntimeException e) {
            capture.failed = true;
            FlashbackPov.LOG.error("Failed to read the UI layer", e);
        } finally {
            mc.getMainRenderTarget().bindWrite(true);
            // With blur, the live HUD was already composited before the menu opened.
            if (!paused) composite(capture.activeLayer().getColorTextureId());
        }
    }

    // Both live and replay textures are bottom-up, premultiplied RGBA.
    static void composite(int texture) {
        var window = Minecraft.getInstance().getWindow();
        float w = (float)(window.getWidth() / window.getGuiScale());
        float h = (float)(window.getHeight() / window.getGuiScale());
        blit(texture, 0, 0, w, h, false);
    }

    static void blit(int texture, float x, float y, float w, float h, boolean topDown) {
        blit(texture, x, y, w, h, topDown, false);
    }

    static void blitLayer(int texture, UiRect r, byte[] pixels, int stride) {
        boolean extend = (r.x() > 0 || r.y() > 0) && UiRect.hasBackdrop(pixels, stride);
        blit(texture, r.x(), r.y(), r.width(), r.height(), false, extend);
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

    private static void shade(BufferBuilder quad, float x, float y, float right, float bottom, float v) {
        quad.addVertex(x, y, 0).setUv(0, v);
        quad.addVertex(x, bottom, 0).setUv(0, v);
        quad.addVertex(right, bottom, 0).setUv(0, v);
        quad.addVertex(right, y, 0).setUv(0, v);
    }

    static void disconnect() {
        WorldClock.reset();
        // Flashback can keep one recorder across server transfers. Preserve its writer and cursor IDs.
        if (capture != null && capture.recorder == Flashback.RECORDER) {
            capture.stopSegment();
            return;
        }
        close();
    }

    public static void close() {
        capturing = pausedFrame = false;
        if (capture != null) capture.close();
        if (playback != null) playback.close();
        capture = null;
        playback = null;
        target = null;
        renderingWorld = false;
        view = recordedView = null;
        recordedMain = recordedOff = null;
    }
}
