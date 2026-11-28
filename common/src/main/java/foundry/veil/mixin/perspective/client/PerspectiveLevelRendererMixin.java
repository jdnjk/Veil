package foundry.veil.mixin.perspective.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import foundry.veil.api.client.render.VeilLevelPerspectiveRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.ChunkLoadingRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Keeps {@link LevelRenderer#render} from mutating the shared chunk state (view area center, section compilation and
 * the vanilla occlusion graph) while {@link VeilLevelPerspectiveRenderer} renders from another camera.
 */
@Mixin(LevelRenderer.class)
public class PerspectiveLevelRendererMixin {

    @WrapWithCondition(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;repositionCamera(Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V"))
    private boolean veil$repositionCamera(LevelRenderer instance, CameraRenderState camera) {
        return !VeilLevelPerspectiveRenderer.isRenderingPerspective();
    }

    @WrapWithCondition(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;compileSections(Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V"))
    private boolean veil$compileSections(LevelRenderer instance, CameraRenderState camera) {
        return !VeilLevelPerspectiveRenderer.isRenderingPerspective();
    }

    @WrapWithCondition(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SectionOcclusionGraph;update(Lnet/minecraft/client/renderer/state/level/CameraRenderState;ILnet/minecraft/client/renderer/state/level/ChunkLoadingRenderState;)V"))
    private boolean veil$updateOcclusion(SectionOcclusionGraph instance, CameraRenderState camera, int fov, ChunkLoadingRenderState chunkLoadingRenderState) {
        return !VeilLevelPerspectiveRenderer.isRenderingPerspective();
    }
}
