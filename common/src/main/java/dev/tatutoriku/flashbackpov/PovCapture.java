package dev.tatutoriku.flashbackpov;

import com.mojang.blaze3d.systems.RenderSystem;
import com.moulberry.flashback.Flashback;
import com.moulberry.flashback.record.Recorder;
import dev.tatutoriku.flashbackpov.track.Motion;
import dev.tatutoriku.flashbackpov.track.Track;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import org.joml.Matrix4fc;

/**
 * Live recording side. Owns the {@link Capture} of Flashback's current recorder and redirects the HUD
 * and menus into its transparent layer on frames that take a UI sample. Render thread only.
 */
public final class PovCapture {
    private static Capture capture;
    private static Track.Crosshair crosshair;
    /** True while vanilla HUD and menu draws are redirected into the capture layer. */
    public static boolean capturing;
    private static int worldPass;

    // Values vanilla used for the current world frame, sampled once the HUD begins.
    private static Motion.View view;
    private static float fov;
    private static Motion.Hand mainHand, offHand;

    private PovCapture() {}

    private static Motion.Outline outline = Motion.Outline.NONE;

    public static void recordOutline(net.minecraft.core.BlockPos pos) {
        if (view != null) outline = new Motion.Outline(true, pos.asLong());
    }

    private static float portal, phase;
    private static boolean fire;

    public static float portal(float intensity) {
        var effects = PovRenderer.effects();
        if (effects != null) return effects.portal();
        portal = Math.clamp(intensity, 0f, 1f);
        return intensity;
    }

    public static void phase(float value) { phase = value; }
    public static void fire(boolean value) { fire = value; }

    static Motion.Effects effects(boolean transition) {
        return new Motion.Effects(fire, portal, portal > 0 ? phase : 0, transition);
    }

    static void beginWorld() {
        HudCommands.begin(null);
        portal = phase = 0;
        fire = false;
        outline = Motion.Outline.NONE;
        crosshair = null;
        view = null;
        mainHand = offHand = null;
    }

    static void recordFov(double value) { fov = (float)value; }

    public static boolean wantsCamera() {
        var recorder = Flashback.RECORDER;
        return FlashbackPov.settings.camera && PovRecording.active(recorder)
                && (capture == null || capture.recorder != recorder || capture.needsMotion(Minecraft.getInstance()));
    }

    public static void recordView(Matrix4fc transform) {
        var mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.getMainCamera();
        if (camera.getEntity() != mc.player || !mc.options.getCameraType().isFirstPerson()) return;
        var p = camera.getPosition();
        view = Motion.View.capture(p.x, p.y, p.z, camera.getYRot(), camera.getXRot(), fov, transform);
    }

    static void recordHand(AbstractClientPlayer player, boolean main, float swing, float equip) {
        if (!PovRecording.active(Flashback.RECORDER)) return;
        var mc = Minecraft.getInstance();
        if (player != mc.player || !mc.options.getCameraType().isFirstPerson()
                || mc.gameRenderer.getMainCamera().getEntity() != player) return;
        if (main) mainHand = Motion.Hand.of(swing, equip);
        else offHand = Motion.Hand.of(swing, equip);
    }

    public static void endTick(Recorder recorder, boolean close) {
        if (capture != null && capture.recorder == recorder) capture.endTick(close);
    }

    static void stopSegment(Recorder recorder) {
        if (capture != null && capture.recorder == recorder) capture.stopSegment();
    }

    public static void release(Recorder recorder) {
        if (capture != null && capture.recorder == recorder) close();
    }

    /** Before vanilla draws the HUD. Paused and unpaused menus take the same path. */
    static void beginHud(Minecraft mc, GuiGraphics graphics) {
        var recorder = Flashback.RECORDER;
        if (capture != null && capture.recorder != recorder) close();
        boolean pausedMenu = PovRecording.pausedScreen(mc, recorder);
        if (!PovRecording.active(recorder) || !recorder.readyToWrite() || recorder.isPaused()
                || mc.player == null || (mc.isPaused() && !pausedMenu)
                || mc.getOverlay() != null || mc.screen instanceof ReceivingLevelScreen)
            return;

        var main = mc.getMainRenderTarget();
        if (main.width <= 0 || main.height <= 0) return;
        if (capture == null) capture = new Capture(recorder, main.width, main.height);
        capture.sampleMotion(mc, view, mainHand, offHand, outline, main.width, main.height);
        boolean stableMenu = mc.screen != null && FlashbackPov.settings.screens
                && (pausedMenu || mc.options.getMenuBackgroundBlurriness() > 0);
        if (capture.prepareUi(stableMenu)) {
            graphics.flush();
            capture.begin(main.width, main.height);
            capturing = true;
            if (capture.useCommands()) HudCommands.begin(graphics);
            RenderSystem.defaultBlendFunc();
        }
    }

    public static void restoreUi() {
        if (worldPass == 0) bindLayer();
    }

    /** Draw into the game image, not the capture layer: effects that belong to the world. */
    public static void worldPass(Runnable draw) {
        if (!capturing) { draw.run(); return; }
        worldPass++;
        try {
            Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
            HudCommands.world(draw);
        } finally {
            if (--worldPass == 0) bindLayer();
        }
    }

    private static void bindLayer() {
        if (capturing) capture.activeLayer().bindWrite(false);
    }

    public static void crosshair(int x, int y, int w, int h, Runnable draw) {
        if (!capturing) {
            draw.run();
            return;
        }
        var window = Minecraft.getInstance().getWindow();
        float scale = (float)window.getGuiScale();
        crosshair = Track.Crosshair.at(x, y, w, h, window.getWidth() / scale, window.getHeight() / scale);
        worldPass(draw);
    }

    public static void blurMenu(Runnable blur) {
        int radius = Minecraft.getInstance().options.getMenuBackgroundBlurriness();
        if (!capturing || radius < 1) {
            blur.run();
            return;
        }
        HudCommands.blur(Math.min(Track.MAX_BLUR, (float)radius / Minecraft.getInstance().getMainRenderTarget().height));
        // Vanilla alternates between its scratch and main targets. Redirecting a blur
        // pass into the HUD would clear the hotbar and capture the world as UI.
        // Only the replay world is blurred on playback, so record the radius, not the result.
        worldPass(() -> {
            UiBlit.composite(capture.activeLayer().getColorTextureId());
            capture.mergeMenu();
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
            blur.run();
            capture.beginMenu(radius);
        });
    }

    public static void afterHud(GuiGraphics graphics) {
        if (capturing) HudCommands.layer(true, 0);
        if (capturing && !FlashbackPov.settings.screens) {
            graphics.flush();
            finish();
        }
    }

    public static void finish() {
        if (!capturing) return;
        capturing = false;
        Minecraft mc = Minecraft.getInstance();
        boolean shown = false;
        try {
            var snapshot = HudCommands.finish(crosshair);
            if (snapshot != null && snapshot.atlas() == null && capture.commands(snapshot)) return;
            if (snapshot != null && snapshot.atlas() != null) {
                mc.getMainRenderTarget().bindWrite(true);
                UiBlit.composite(capture.activeLayer().getColorTextureId());
                shown = true;
                capture.samplePatches(snapshot);
            } else capture.sample(crosshair);
        } catch (RuntimeException e) {
            capture.failed = true;
            FlashbackPov.LOG.error("Failed to read the UI layer", e);
        } finally {
            mc.getMainRenderTarget().bindWrite(true);
            // With blur, the live HUD was already composited before the menu opened.
            if (!shown) UiBlit.composite(capture.activeLayer().getColorTextureId());
        }
    }

    /** Flashback can keep one recorder across server transfers. Preserve its writer and cursor IDs. */
    static void disconnect() {
        if (capture != null && capture.recorder == Flashback.RECORDER) capture.stopSegment();
        else close();
    }

    static void close() {
        capturing = false;
        worldPass = 0;
        if (capture != null) capture.close();
        capture = null;
        beginWorld();
    }
}
