package dev.tatutoriku.flashbackpov;

import com.moulberry.flashback.FlashbackSystemToasts;
import com.moulberry.flashback.FlashbackTextComponents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Moves quicksave ZIP exporting off the render thread so finishing a recording stays responsive.
 * Writes to a sibling {@code .part} file and moves it into place only after the ZIP closes cleanly.
 */
public final class PovExport {
    @FunctionalInterface
    public interface Exporter {
        void export(Path folder, Path output, String name);
    }

    private static final ThreadLocal<Boolean> SUPPRESS_SAVED = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final ThreadLocal<Boolean> ZIP_CLOSED = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static final Object LOCK = new Object();
    private static final Set<Path> IN_FLIGHT = new HashSet<>();
    private static ExecutorService executor;
    private static volatile boolean stopping;

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(PovExport::flush, "Flashback POV export shutdown"));
    }

    private PovExport() {}

    public static void markZipClosed() {
        ZIP_CLOSED.set(Boolean.TRUE);
    }

    public static boolean suppressSavedCallback() {
        return SUPPRESS_SAVED.get();
    }

    public static void submit(Path folder, Path output, String name, Exporter exporter) {
        submit(folder, output, name, exporter, PovExtension::onSaved, PovExport::toast);
    }

    static Path submit(Path folder, Path output, String name, Exporter exporter,
                       BiConsumer<Path, Path> onSaved, Consumer<Component> notify) {
        Path normalized = output.toAbsolutePath().normalize();
        Path target;
        ExecutorService targetExecutor;
        synchronized (LOCK) {
            if (stopping || executor == null || executor.isShutdown()) {
                stopping = false;
                executor = Executors.newSingleThreadExecutor(runnable -> {
                    Thread t = new Thread(runnable, "Flashback POV export");
                    t.setDaemon(false);
                    return t;
                });
            }
            target = reserveUnique(normalized);
            IN_FLIGHT.add(target);
            targetExecutor = executor;
        }
        Path part = target.resolveSibling(target.getFileName().toString() + ".part");
        notify.accept(Component.translatableWithFallback(
                "flashback_pov.toast.saving_background", "Saving replay in background..."));
        targetExecutor.execute(() -> {
            boolean saved = false;
            try {
                boolean closed = runExport(folder, part, name, exporter);
                if (closed && Files.isRegularFile(part)) {
                    moveIntoPlace(part, target);
                    saved = true;
                    onSaved.accept(folder, target);
                    notify.accept(Component.translatableWithFallback(
                            "flashback_pov.toast.saved", "Replay saved: %s", target.getFileName().toString()));
                } else {
                    notify.accept(Component.translatableWithFallback(
                            "flashback_pov.toast.save_failed", "Failed to save replay; temp folder kept"));
                }
            } catch (IOException | RuntimeException e) {
                FlashbackPov.LOG.error("Failed to finish background replay export to {}", target, e);
                notify.accept(Component.translatableWithFallback(
                        "flashback_pov.toast.save_failed", "Failed to save replay; temp folder kept"));
            } finally {
                if (!saved) {
                    try { Files.deleteIfExists(part); }
                    catch (IOException e) { FlashbackPov.LOG.debug("Could not delete partial replay {}", part, e); }
                }
                synchronized (LOCK) {
                    IN_FLIGHT.remove(target);
                }
            }
        });
        return target;
    }

    private static Path reserveUnique(Path output) {
        if (!IN_FLIGHT.contains(output) && Files.notExists(output)) return output;
        String fileName = output.getFileName().toString();
        String base = fileName.endsWith(".zip") ? fileName.substring(0, fileName.length() - 4) : fileName;
        String ext = fileName.endsWith(".zip") ? ".zip" : "";
        Path parent = output.getParent();
        for (int i = 1; i < 10_000; i++) {
            Path candidate = parent.resolve(base + "_" + i + ext).toAbsolutePath().normalize();
            if (!IN_FLIGHT.contains(candidate) && Files.notExists(candidate)) return candidate;
        }
        return output;
    }

    private static boolean runExport(Path folder, Path part, String name, Exporter exporter) {
        SUPPRESS_SAVED.set(Boolean.TRUE);
        ZIP_CLOSED.set(Boolean.FALSE);
        try {
            exporter.export(folder, part, name);
            return ZIP_CLOSED.get();
        } finally {
            SUPPRESS_SAVED.remove();
            ZIP_CLOSED.remove();
        }
    }

    private static void moveIntoPlace(Path part, Path target) throws IOException {
        try {
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void toast(Component message) {
        if (stopping) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        mc.execute(() -> {
            if (stopping || mc.gui == null) return;
            SystemToast.add(mc.gui.toastManager(), FlashbackSystemToasts.RECORDING_TOAST,
                    FlashbackTextComponents.FLASHBACK, message);
        });
    }

    static void flush() {
        ExecutorService current;
        synchronized (LOCK) {
            stopping = true;
            current = executor;
        }
        if (current == null) return;
        current.shutdown();
        try {
            if (!current.awaitTermination(5, TimeUnit.MINUTES)) {
                FlashbackPov.LOG.warn("Timed out waiting for background replay export to finish");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
