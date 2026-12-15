package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moulberry.flashback.screen.select_replay.ReplaySelectionList;
import dev.tatutoriku.flashbackpov.ReplaySaves;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;

@Mixin(value = ReplaySelectionList.class, remap = false)
abstract class ReplaySelectionListMixin {
    @WrapOperation(method = "loadReplays", at = @At(value = "INVOKE",
            target = "Ljava/nio/file/Files;newDirectoryStream(Ljava/nio/file/Path;)Ljava/nio/file/DirectoryStream;"))
    private DirectoryStream<Path> pov$completeFiles(Path directory, Operation<DirectoryStream<Path>> original) throws IOException {
        return Files.newDirectoryStream(directory, ReplaySaves::visible);
    }
}
