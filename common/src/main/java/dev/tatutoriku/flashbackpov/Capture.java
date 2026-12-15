package dev.tatutoriku.flashbackpov;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.moulberry.flashback.record.Recorder;
import dev.tatutoriku.flashbackpov.mixin.RecorderAccess;
import dev.tatutoriku.flashbackpov.mixin.SaverAccess;
import dev.tatutoriku.flashbackpov.mixin.TimerAccess;
import dev.tatutoriku.flashbackpov.track.Track;
import dev.tatutoriku.flashbackpov.track.ScreenSizes;
import dev.tatutoriku.flashbackpov.track.Motion;
import dev.tatutoriku.flashbackpov.track.CursorShape;
import dev.tatutoriku.flashbackpov.track.RecordingRanges;
import com.sun.jna.Platform;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import org.lwjgl.glfw.GLFW;

import static org.lwjgl.opengl.GL30.*;

final class Capture {
    final Recorder recorder;
    final TextureTarget layer;
    private final Track.Writer writer;
    private final Readback readback = new Readback(this);
    private final Path folder;
    private final Map<Long, Integer> shapes = new HashMap<>();
    private final List<Motion.Frame> samples = new ArrayList<>();
    private boolean nativeCursor = Platform.isWindows();
    private volatile boolean motionFailed;
    private TextureTarget reduced, menu;
    private boolean drawingMenu, saveUi, frozen;
    private ScreenSizes.Size screen;
    private double time, nextUi = -1, nextMotion = -1;
    private boolean inSegment;
    private double previousEnd = -1;
    volatile boolean failed;

    Capture(Recorder recorder, int w, int h) {
        this.recorder = recorder;
        var saver = ((RecorderAccess) recorder).pov$saver();
        folder = ((SaverAccess) saver).pov$folder();
        writer = new Track.Writer(folder);
        layer = new TextureTarget(w, h, true, Minecraft.ON_OSX);
        layer.setClearColor(0, 0, 0, 0);
    }

    // Before vanilla draws the HUD, keep a single copy of the paused world on the GPU.
    // Reusing the idle HUD target also stops render-time animations such as dropped items.
    void pauseWorld(RenderTarget main) {
        if (layer.width != main.width || layer.height != main.height) {
            layer.resize(main.width, main.height, Minecraft.ON_OSX);
            frozen = false;
        }
        drawingMenu = false;
        try {
            copyColor(frozen ? layer : main, frozen ? main : layer, GL_NEAREST);
            frozen = true;
        } finally {
            main.bindWrite(true);
        }
    }

    void resumeWorld() { frozen = false; }

    private static void copyColor(RenderTarget src, RenderTarget dest, int filter) {
        boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
        if (scissor) glDisable(GL_SCISSOR_TEST);
        try {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, src.frameBufferId);
            glReadBuffer(GL_COLOR_ATTACHMENT0);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, dest.frameBufferId);
            glDrawBuffer(GL_COLOR_ATTACHMENT0);
            glBlitFramebuffer(0, 0, src.width, src.height, 0, 0, dest.width, dest.height, GL_COLOR_BUFFER_BIT, filter);
        } finally {
            if (scissor) glEnable(GL_SCISSOR_TEST);
        }
    }

    void begin(int w, int h) {
        drawingMenu = false;
        if (layer.width != w || layer.height != h) layer.resize(w, h, Minecraft.ON_OSX);
        layer.clear(Minecraft.ON_OSX);
        layer.bindWrite(true);
    }

    // Keep the HUD intact for the replay while the game blurs a copy on the main target.
    TextureTarget activeLayer() { return drawingMenu ? menu : layer; }

    void beginMenu() {
        if (menu == null) {
            menu = new TextureTarget(layer.width, layer.height, true, Minecraft.ON_OSX);
            menu.setClearColor(0, 0, 0, 0);
        } else if (menu.width != layer.width || menu.height != layer.height) {
            menu.resize(layer.width, layer.height, Minecraft.ON_OSX);
        }
        menu.clear(Minecraft.ON_OSX);
        drawingMenu = true;
    }

    void mergeMenu() {
        if (!drawingMenu) return;
        layer.bindWrite(true);
        PovRenderer.composite(menu.getColorTextureId());
    }

    private int shapeId(Minecraft mc) {
        if (!nativeCursor) return 0;
        try {
            boolean overGame = mc.isWindowActive() && GLFW.glfwGetWindowAttrib(
                    mc.getWindow().getWindow(), GLFW.GLFW_HOVERED) == GLFW.GLFW_TRUE;
            long handle = WindowsCursor.current(overGame);
            Integer known = shapes.get(handle);
            if (known != null) return known;
            if (shapes.size() >= 32) return 0;
            CursorShape shape = WindowsCursor.read(handle);
            if (shape == null) return 0;
            int id = shapes.size() + 1;
            shapes.put(handle, id);
            recorder.submitCustomTask(ignored -> {
                try { shape.save(folder, id); }
                catch (IOException | RuntimeException e) { FlashbackPov.LOG.warn("Could not save cursor", e); }
            });
            return id;
        } catch (LinkageError | RuntimeException e) {
            nativeCursor = false;
            FlashbackPov.LOG.warn("System cursor unavailable", e);
            return 0;
        }
    }

    private double now(Minecraft mc) {
        int tick = ((RecorderAccess)recorder).pov$tick();
        var timer = mc.getTimer();
        float partial = timer instanceof TimerAccess clock
                ? clock.pov$uiPartialTick() : timer.getGameTimeDeltaPartialTick(true);
        // Vanilla can restore an older residual on the frame that closes a paused menu.
        return Math.max(time, tick + Math.clamp(partial, 0, 0.999999));
    }

    private void mark(double boundary, boolean start) {
        ((RecorderAccess)recorder).pov$saver().submit(ignored -> {
            if (start) writer.beginRange();
            try { RecordingRanges.mark(folder, boundary); }
            catch (IOException | RuntimeException e) {
                FlashbackPov.LOG.error("Could not save POV recording boundary", e);
            }
        });
    }

    void stopSegment() {
        resumeWorld();
        if (!inSegment) return;
        endTick(true); // Drain GPU reads and motion samples before writing the stop marker.
        previousEnd = Math.max(Math.nextUp(time), now(Minecraft.getInstance()));
        mark(previousEnd, false);
        inSegment = false;
        nextUi = nextMotion = -1;
    }

    boolean needsMotion(Minecraft mc) {
        return !motionFailed && now(mc)>=nextMotion;
    }

    void sampleMotion(Minecraft mc, Motion.View view, Motion.Hand mainHand, Motion.Hand offHand,
                      int width, int height) {
        time = Math.max(previousEnd, now(mc));
        if (!inSegment) {
            mark(previousEnd < 0 && time <= 2 ? 0 : time, true);
            inSegment = true;
        }
        if (screen==null || screen.width()!=width || screen.height()!=height) {
            var size=new ScreenSizes.Size(width,height);
            screen=size;
            double tick=time;
            recorder.submitCustomTask(ignored -> {
                try { ScreenSizes.append(folder,tick,size); }
                catch (IOException e) { FlashbackPov.LOG.warn("Cannot save screen dimensions",e); }
            });
        }
        if (motionFailed || time < nextMotion) return;
        nextMotion = deadline(time, nextMotion, 20.0 / FlashbackPov.settings.motionFps);
        Motion.Pointer pointer = null;
        if (FlashbackPov.settings.cursor && FlashbackPov.settings.screens && mc.screen != null && !mc.mouseHandler.isMouseGrabbed()) {
            var window = mc.getWindow();
            var pos = Track.Cursor.at(mc.mouseHandler.xpos(), mc.mouseHandler.ypos(),
                    window.getScreenWidth(), window.getScreenHeight());
            if (pos != null) pointer = new Motion.Pointer(pos, shapeId(mc), window.getScreenWidth(), window.getScreenHeight());
        }
        samples.add(new Motion.Frame(time, view, pointer, mainHand, offHand));
    }

    void endTick(boolean close) {
        if (!RenderSystem.isOnRenderThread() || !recorder.readyToWrite()) return;
        if (!samples.isEmpty()) {
            var batch = List.copyOf(samples);
            samples.clear();
            recorder.submitCustomTask(ignored -> {
                try { Motion.append(folder, batch); }
                catch (IOException | RuntimeException e) {
                    motionFailed = true;
                    FlashbackPov.LOG.error("POV motion capture stopped", e);
                }
            });
        }
        if (!failed && (close || recorder.isPaused())) {
            try { readback.drain(true); }
            catch (RuntimeException e) {
                failed = true;
                FlashbackPov.LOG.warn("Could not flush pending UI samples", e);
            }
        }
    }

    // Keep fractional slack across frames. After a stall skip missed deadlines instead of bursting.
    private static double deadline(double time, double next, double step) {
        return next < 0 || time - next >= step ? time + step : next + step;
    }

    boolean prepareUi(boolean stableMenu) {
        if (failed) return false;
        saveUi = needsUi();
        // Keep the same blend and blur path between samples without reading more pixels.
        return saveUi || (stableMenu && !failed);
    }

    private boolean needsUi() {
        if (time < nextUi) return false;
        try { readback.drain(false); }
        catch (RuntimeException e) {
            failed=true;
            FlashbackPov.LOG.warn("Could not drain POV buffer",e);
            return false;
        }
        return !readback.full();
    }

    void sample(RenderTarget source, boolean opaque) {
        if (!saveUi) return;
        if (!opaque) mergeMenu();
        nextUi = deadline(time, nextUi, 20.0 / FlashbackPov.settings.uiFps);

        int w = source.width, h = source.height;
        double ratio = FlashbackPov.settings.quality.scale(w,h);
        if (ratio < 1) {
            w = Math.max(1, (int)Math.round(w * ratio));
            h = Math.max(1, (int)Math.round(h * ratio));
            if ((long)w*h>Track.MAX_PIXELS) w=Track.MAX_PIXELS/h;
            if (reduced == null) reduced = new TextureTarget(w, h, false, Minecraft.ON_OSX);
            else if (reduced.width != w || reduced.height != h) reduced.resize(w, h, Minecraft.ON_OSX);
            copyColor(source, reduced, GL_LINEAR);
            source = reduced;
        }
        glBindFramebuffer(GL_READ_FRAMEBUFFER, source.frameBufferId);
        glReadBuffer(GL_COLOR_ATTACHMENT0);
        readback.issue(time, w, h, opaque);
    }

    void submit(double time, int width, int height, byte[] pixels, boolean opaque, Runnable recycle) {
        // Flashback drains this queue before exporting or discarding a recording.
        recorder.submitCustomTask(ignored -> {
            try {
                // The game framebuffer's alpha is undefined for compositing. A paused
                // frame must cover the independently animated replay world completely.
                if (opaque) for (int i = 3; i < pixels.length; i += 4) pixels[i] = (byte)255;
                if (!failed) writer.append(time, width, height, pixels, null);
            } catch (IOException | RuntimeException e) {
                failed = true;
                FlashbackPov.LOG.error("Stopping POV capture for this recording", e);
            } finally {
                recycle.run();
            }
        });
    }

    void close() {
        readback.close();
        RenderSystem.setShaderTexture(0, 0);
        layer.destroyBuffers();
        if (menu != null) menu.destroyBuffers();
        if (reduced != null) reduced.destroyBuffers();
    }
}
