package foundry.veil.api.client.render.post.stage;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import foundry.veil.Veil;
import foundry.veil.api.client.registry.PostPipelineStageRegistry;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import foundry.veil.api.client.render.framebuffer.FramebufferManager;
import foundry.veil.api.client.render.framebuffer.VeilFramebuffers;
import foundry.veil.api.client.render.post.PostPipeline;
import foundry.veil.api.client.render.post.uniform.UniformValue;
import foundry.veil.api.client.render.shader.program.ShaderProgram;
import foundry.veil.api.client.render.shader.uniform.ShaderUniformAccess;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;

/**
 * A basic stage that draws a quad to the output using a specified shader.
 *
 * @author Ocelot
 */
public class BlitPostStage extends FramebufferPostStage {

    public static final MapCodec<BlitPostStage> CODEC = RecordCodecBuilder.<BlitPostStage>mapCodec(instance -> instance.group(
                    Identifier.CODEC.fieldOf("shader").forGetter(BlitPostStage::getShaderId),
                    Codec.unboundedMap(Codec.STRING, UniformValue.CODEC).optionalFieldOf("uniforms", Collections.emptyMap()).forGetter(BlitPostStage::getUniforms),
                    FramebufferManager.FRAMEBUFFER_CODEC.optionalFieldOf("in").forGetter(stage -> Optional.ofNullable(stage.getIn())),
                    FramebufferManager.FRAMEBUFFER_CODEC.optionalFieldOf("out", VeilFramebuffers.POST).forGetter(BlitPostStage::getOut),
                    Codec.BOOL.optionalFieldOf("clear", true).forGetter(BlitPostStage::clearOut)
            ).apply(instance, (shader, uniforms, in, out, clear) -> new BlitPostStage(shader, uniforms, in.orElse(null), out, clear)))
            .flatXmap(stage -> {
                if (stage.getOut().equals(stage.getIn())) {
                    return DataResult.error(() -> "Input and output targets cannot be the same");
                }
                return DataResult.success(stage);
            }, DataResult::success);

    private final Identifier shader;
    private final Map<String, UniformValue> uniforms;
    private boolean printedError;

    /**
     * Creates a new blit post stage that applies the specified shader.
     *
     * @param shader The shader to apply
     * @param in     The framebuffer to use as <code>DiffuseSampler0</code>-<code>DiffuseSampler7</code>
     *               and <code>DiffuseDepthSampler</code>
     * @param out    The framebuffer to write into
     * @param clear  Whether to clear the output before drawing
     */
    public BlitPostStage(Identifier shader, Map<String, UniformValue> uniforms, @Nullable Identifier in, Identifier out, boolean clear) {
        super(in, out, clear);
        this.shader = shader;
        this.uniforms = uniforms;
    }

    @Override
    public void apply(Context context) {
        ShaderProgram shader = VeilRenderSystem.renderer().getShaderManager().getShader(this.shader);
        if (shader == null) {
            if (!this.printedError) {
                this.printedError = true;
                Veil.LOGGER.warn("Failed to find post shader: {}", this.shader);
            }
            return;
        }

        shader.clearSamplers();
        try {
            context.applySamplers(shader);
            AdvancedFbo out = this.setupFramebuffer(context, shader);
            shader.setDefaultUniforms(PrimitiveTopology.TRIANGLES);
            for (Map.Entry<String, UniformValue> entry : this.uniforms.entrySet()) {
                var uniform = shader.getUniform(entry.getKey());
                if (uniform != null) entry.getValue().apply(uniform);
            }
            shader.prepareDraw(context, out.getColorFormats(), context.colorWriteMask(), out.hasDepthAttachment() ? context.depthState() : null);
            try (RenderPass pass = out.createRenderPass("Veil post: " + this.shader,
                    this.clearOut() ? new Vector4f() : null,
                    this.clearOut() && out.hasDepthAttachment() ? 0.0 : null)) {
                shader.bind(pass);
                pass.draw(3, 1, 0, 0);
            }
        } finally {
            shader.clearSamplers();
        }
    }

    @Override
    public PostPipelineStageRegistry.PipelineType<? extends PostPipeline> getType() {
        return PostPipelineStageRegistry.BLIT.get();
    }

    @Override
    public boolean hasUniform(CharSequence name) {
        ShaderProgram shader = this.getShader();
        return shader != null && shader.hasUniform(name);
    }

    @Override
    public @Nullable ShaderUniformAccess getUniform(CharSequence name) {
        ShaderProgram shader = this.getShader();
        return shader != null ? shader.getUniform(name) : null;
    }

    @Override
    public ShaderUniformAccess getUniformSafe(CharSequence name) {
        ShaderProgram shader = this.getShader();
        return shader != null ? shader.getUniformSafe(name) : ShaderUniformAccess.EMPTY;
    }

    @Override
    public boolean hasUniformBlock(CharSequence name) {
        ShaderProgram shader = this.getShader();
        return shader != null && shader.hasUniformBlock(name);
    }

    @Override
    public boolean hasStorageBlock(CharSequence name) {
        ShaderProgram shader = this.getShader();
        return shader != null && shader.hasStorageBlock(name);
    }

    @Override
    public void setUniformBlock(CharSequence name, int binding) {
        ShaderProgram shader = this.getShader();
        if (shader != null) {
            shader.setUniformBlock(name, binding);
        }
    }

    @Override
    public void setStorageBlock(CharSequence name, int binding) {
        ShaderProgram shader = this.getShader();
        if (shader != null) {
            shader.setStorageBlock(name, binding);
        }
    }

    /**
     * @return The shader this stage should use
     */
    public @Nullable ShaderProgram getShader() {
        return VeilRenderSystem.renderer().getShaderManager().getShader(this.shader);
    }

    /**
     * @return The name of the shader this stage should use
     */
    public Identifier getShaderId() {
        return this.shader;
    }

    /**
     * @return A view of all uniform values set by this stage
     */
    public Map<String, UniformValue> getUniforms() {
        return this.uniforms;
    }
}
