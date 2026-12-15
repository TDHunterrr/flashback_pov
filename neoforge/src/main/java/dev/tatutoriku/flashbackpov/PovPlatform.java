package dev.tatutoriku.flashbackpov;

import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import com.moulberry.flashback.screen.select_replay.SelectReplayScreen;

@Mod(value="flashback_pov", dist=Dist.CLIENT)
public final class PovPlatform {
    public PovPlatform(IEventBus bus, ModContainer mod) {
        mod.registerExtensionPoint(IConfigScreenFactory.class,
                (IConfigScreenFactory)(container,parent) -> new PovSettingsScreen(parent));
        bus.addListener((FMLClientSetupEvent event) ->
                event.enqueueWork(() -> FlashbackPov.initialize(FMLPaths.CONFIGDIR.get())));
        NeoForge.EVENT_BUS.addListener(PovPlatform::screen);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) ->
                Minecraft.getInstance().execute(PovRenderer::disconnect));
        NeoForge.EVENT_BUS.addListener((GameShuttingDownEvent event) -> PovRenderer.close());
    }

    private static void screen(ScreenEvent.Init.Post event) {
        var screen=event.getScreen();
        if (!(screen instanceof PauseScreen || screen instanceof SelectReplayScreen)) return;
        var widgets=new ArrayList<AbstractWidget>();
        for (var listener:event.getListenersList()) {
            if (listener instanceof AbstractWidget widget) widgets.add(widget);
        }
        int original=widgets.size();
        PovControls.addButtons(Minecraft.getInstance(),screen,screen.width,screen.height,widgets);
        for (int i=original;i<widgets.size();i++) event.addListener(widgets.get(i));
    }

    public static boolean isTracking(Entity entity, ServerPlayer player) {
        return player.serverLevel().getChunkSource().chunkMap.getPlayersWatching(entity).contains(player);
    }
}
