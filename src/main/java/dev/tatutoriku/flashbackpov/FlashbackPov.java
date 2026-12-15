package dev.tatutoriku.flashbackpov;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;

public final class FlashbackPov implements ClientModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("Flashback POV");
    static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("flashback-pov.properties");
    static PovSettings settings = new PovSettings();

    @Override public void onInitializeClient() {
        com.moulberry.flashback.keyframe.KeyframeRegistry.register(PovKeyframe.TYPE);
        try {
            settings = PovSettings.load(CONFIG);
        } catch (IOException | IllegalArgumentException e) {
            settings.start = PovSettings.Start.OFF;
            LOG.error("Could not load POV settings, disabling capture", e);
        }
        ScreenEvents.AFTER_INIT.register(PovControls::addButtons);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(PovRenderer::disconnect));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> PovRenderer.close());
        LOG.info("Flashback POV ready (start={}, uiFps={})", settings.start, settings.uiFps);
    }
}
