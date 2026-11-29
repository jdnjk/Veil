package foundry.veil.fabric.compat.sodium;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.backend.opengl.GlRenderPipeline;
import com.mojang.renderpearl.frontend.FrontendRenderPipeline;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.compat.SodiumCompat;
import foundry.veil.fabric.mixin.compat.sodium.ShaderChunkRendererMixin;
import it.unimi.dsi.fastutil.objects.Object2IntArrayMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public class VeilFabricSodiumCompat implements SodiumCompat {

    @Override
    public Object2IntMap<Identifier> getLoadedShaders() {
        if (!VeilRenderSystem.isOpenGl()) {
            return Object2IntMaps.emptyMap();
        }
        var shaders = new Object2IntArrayMap<Identifier>();
        for (var description : ShaderChunkRendererMixin.veil$getPrograms().values()) {
            if (RenderSystem.getCompiledPipelineNullable(description) instanceof FrontendRenderPipeline pipeline
                    && pipeline.backendRenderPipeline() instanceof GlRenderPipeline gl) {
                shaders.put(description.getLocation(), gl.program().getProgramId());
            }
        }
        return shaders;
    }

    @Override
    public void recompile() {
        Minecraft.getInstance().reloadResourcePacks();
    }

    @Override
    public void markChunksDirty() {
        var renderer = SodiumWorldRenderer.instanceNullable();
        if (renderer != null) {
            renderer.reload();
        }
    }
}
