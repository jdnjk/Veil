package foundry.veil.fabric.mixin.compat.sodium;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.caffeinemc.mods.sodium.client.render.chunk.ShaderChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(value = ShaderChunkRenderer.class, remap = false)
public interface ShaderChunkRendererMixin {

    @Accessor("programs")
    static Map<TerrainRenderPass, RenderPipeline> veil$getPrograms() {
        throw new AssertionError();
    }
}
