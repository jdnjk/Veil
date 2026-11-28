package foundry.veil.mixin.perspective.accessor;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LevelExtractor.class)
public interface LevelExtractorAccessor {

    @Invoker("extractVisibleEntities")
    void veil$extractVisibleEntities(Camera camera, Frustum frustum, DeltaTracker deltaTracker, LevelRenderState output);

    @Invoker("extractVisibleBlockEntities")
    void veil$extractVisibleBlockEntities(Camera camera, float deltaPartialTick, LevelRenderState levelRenderState);

    @Invoker("extractBlockDestroyAnimation")
    void veil$extractBlockDestroyAnimation(Camera camera, LevelRenderState levelRenderState);
}
