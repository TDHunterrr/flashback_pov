package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.moulberry.flashback.editor.ui.CustomImGuiWindowerSdl;
import org.lwjgl.sdl.SDL_Event;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = CustomImGuiWindowerSdl.class, remap = false)
abstract class EditorMouseMixin {
    @Shadow private double grabbedCurrMouseX;
    @Shadow private double grabbedCurrMouseY;

    // Flashback 0.50.0 reads event.motion().x()/y() while EDITOR_GRABBED, which SDL3
    // clamps to the window bounds in relative mode. Accumulate xrel()/yrel() instead.
    @WrapOperation(method = "processEvent", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, ordinal = 1,
            target = "Lcom/moulberry/flashback/editor/ui/CustomImGuiWindowerSdl;grabbedCurrMouseX:D"))
    private void pov$relativeGrabX(CustomImGuiWindowerSdl self, double ignored, Operation<Void> original,
                                   @Local(argsOnly = true) SDL_Event event) {
        original.call(self, grabbedCurrMouseX + event.motion().xrel());
    }

    @WrapOperation(method = "processEvent", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, ordinal = 1,
            target = "Lcom/moulberry/flashback/editor/ui/CustomImGuiWindowerSdl;grabbedCurrMouseY:D"))
    private void pov$relativeGrabY(CustomImGuiWindowerSdl self, double ignored, Operation<Void> original,
                                   @Local(argsOnly = true) SDL_Event event) {
        original.call(self, grabbedCurrMouseY + event.motion().yrel());
    }
}
