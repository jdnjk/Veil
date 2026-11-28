package foundry.veil.mixin.pipeline.client;

import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.impl.client.render.light.VoxelShadowGrid;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 26.3 moved block change notifications and level changes from LevelRenderer to {@link LevelExtractor}.
 */
@Mixin(LevelExtractor.class)
public class PipelineLevelExtractorMixin {

    @Inject(method = "blockChanged", at = @At("TAIL"))
    public void veil$onBlockChanged(BlockPos pos, int updateFlags, CallbackInfo ci) {
        VoxelShadowGrid.markBlockDirty(pos);
    }

    @Inject(method = "setLevel", at = @At("HEAD"))
    public void veil$free(ClientLevel level, CallbackInfo ci) {
        VeilRenderSystem.clearLevel();
    }
}
