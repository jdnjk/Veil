package foundry.veil.impl.client.render.shader;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.RenderPipelines;
import org.jetbrains.annotations.ApiStatus;

@ApiStatus.Internal
public final class VeilVanillaShaders {
    private VeilVanillaShaders() {}

    /** Vanilla registers and owns the world border pipeline, including its reload lifecycle. */
    public static RenderPipeline getWorldborder() {
        return RenderPipelines.WORLD_BORDER;
    }
}
