package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.tatutoriku.flashbackpov.HudCommands;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(InventoryScreen.class)
abstract class PortraitMixin {
    @WrapMethod(method = "renderEntityInInventoryFollowsMouse")
    private static void pov$portrait(GuiGraphics graphics, int x, int y, int x2, int y2,
                                     int scale, float offset, float mouseX, float mouseY, LivingEntity entity,
                                     Operation<Void> draw) {
        boolean outer = HudCommands.enter(graphics);
        try {
            if (outer) HudCommands.portrait(x, y, x2, y2, scale, offset, entity, Math.round(mouseX), Math.round(mouseY));
            draw.call(graphics, x, y, x2, y2, scale, offset, mouseX, mouseY, entity);
        } finally { HudCommands.leave(); }
    }
}
