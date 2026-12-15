package dev.tatutoriku.flashbackpov;

import com.moulberry.flashback.screen.select_replay.ReplaySelectionList;
import com.moulberry.flashback.screen.select_replay.SelectReplayScreen;
import net.minecraft.client.Minecraft;

import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** NeoForge Fixed may finalize the ZIP on a worker while the replay browser opens. */
public final class ReplaySaves {
    private static final Set<Path> writing = ConcurrentHashMap.newKeySet();

    public static void begin(Path file) {
        writing.add(file.toAbsolutePath().normalize());
    }

    public static boolean visible(Path file) {
        return writing.isEmpty() || !writing.contains(file.toAbsolutePath().normalize());
    }

    public static void finish(Path file) {
        Path output = file.toAbsolutePath().normalize();
        writing.remove(output);
        var mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.screen instanceof SelectReplayScreen screen
                    && screen.path.toAbsolutePath().normalize().equals(output.getParent())) {
                for (var widget : screen.children()) {
                    if (widget instanceof ReplaySelectionList list) list.reloadReplayList();
                }
            }
        });
    }
}
