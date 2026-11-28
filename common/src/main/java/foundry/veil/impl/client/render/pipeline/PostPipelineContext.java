package foundry.veil.impl.client.render.pipeline;

import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import foundry.veil.api.client.render.framebuffer.VeilFramebuffers;
import foundry.veil.api.client.render.post.PostPipeline;
import foundry.veil.api.client.render.shader.program.TextureUniformAccess;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Default implementation of {@link PostPipeline.Context}.
 */
@ApiStatus.Internal
public class PostPipelineContext implements PostPipeline.Context {

    private record Texture(GpuTextureView view, GpuSampler sampler) {}

    private final Map<String, Texture> textures = new HashMap<>();
    private final Map<Identifier, AdvancedFbo> framebuffers = new HashMap<>();

    private int colorMask = ColorTargetState.WRITE_ALL;
    private boolean depthWrite;
    private CompareOp depthFunction = CompareOp.ALWAYS_PASS;

    @Override
    public int colorWriteMask() {
        return this.colorMask;
    }

    @Override
    public @Nullable DepthStencilState depthState() {
        return this.depthFunction == CompareOp.ALWAYS_PASS && !this.depthWrite
                ? null : new DepthStencilState(this.depthFunction, this.depthWrite);
    }

    @Override
    public void setWriteMask(int color, boolean depth) {
        this.colorMask = color;
        this.depthWrite = depth;
    }

    @Override
    public void setDepthFunction(CompareOp function) {
        this.depthFunction = function;
    }

    /**
     * Marks the start of a new post run.
     */
    public void begin() {
        VeilRenderSystem.renderer().getFramebufferManager().getFramebuffers().forEach(this::setFramebuffer);
    }

    /**
     * Ends the running pass and cleans up resources.
     */
    public void end() {
        this.textures.clear();
        this.framebuffers.clear();
        this.setWriteMask(ColorTargetState.WRITE_ALL, false);
        this.setDepthFunction(CompareOp.ALWAYS_PASS);
    }

    @Override
    public void setTexture(CharSequence name, @Nullable GpuTextureView view, @Nullable GpuSampler sampler) {
        if (view == null || sampler == null) this.textures.remove(name.toString());
        else this.textures.put(name.toString(), new Texture(view, sampler));
    }

    @Override
    public void setFramebuffer(Identifier name, AdvancedFbo framebuffer) {
        this.framebuffers.put(name, framebuffer);
    }

    @Override
    public void applySamplers(TextureUniformAccess shader) {
        this.textures.forEach((name, texture) -> shader.setTexture(name, texture.view(), texture.sampler()));
    }

    @Override
    public void clearSamplers(TextureUniformAccess shader) {
        for (CharSequence name : this.textures.keySet()) {
            shader.removeTexture(name);
        }
    }

    @Override
    public @Nullable AdvancedFbo getFramebuffer(Identifier name) {
        return this.framebuffers.get(name);
    }

    @Override
    public AdvancedFbo getDrawFramebuffer() {
        return this.framebuffers.getOrDefault(VeilFramebuffers.POST, AdvancedFbo.getMainFramebuffer());
    }
}
