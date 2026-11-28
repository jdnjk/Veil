package foundry.veil.api.client.render.rendertype;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import foundry.veil.impl.client.render.vertex.MeshRenderTypeDraw;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * <p>Builds a {@link RenderType} for Minecraft 26.3's render setup model.</p>
 *
 * <p>Minecraft 26.3 replaced the old {@code RenderStateShard}/{@code CompositeState} system with immutable
 * {@link RenderPipeline pipelines} plus a {@link RenderSetup}. Blend, depth, cull and write-mask state are part of the
 * pipeline, while textures, lightmap/overlay usage and the transform modifiers live in the setup.</p>
 *
 * <p>Since a pipeline is immutable, every render type needs its own pipeline. This builder collects the requested state
 * and assembles the pipeline when {@link #create()} is called.</p>
 *
 * @author Ocelot
 */
public final class VeilRenderTypeBuilder {

    private final String name;
    private final VertexFormat format;
    private final PrimitiveTopology topology;
    private final int bufferSize;
    private final boolean affectsCrumbling;
    private final boolean sortOnUpload;

    private @Nullable RenderPipeline basePipeline;
    private @Nullable Identifier veilShader;
    private @Nullable Identifier vertexShader;
    private @Nullable Identifier fragmentShader;
    private final Map<String, Identifier> textures = new LinkedHashMap<>();

    private VeilRenderType.Cull cull = VeilRenderType.Cull.BACK;
    private VeilRenderType.DepthTest depthTest = VeilRenderType.DepthTest.LEQUAL;
    private VeilRenderType.WriteMask writeMask = VeilRenderType.WriteMask.COLOR_DEPTH;
    private VeilRenderType.Transparency transparency = VeilRenderType.Transparency.NONE;
    private VeilRenderType.Outline outline = VeilRenderType.Outline.NONE;
    private boolean lightmap;
    private int patchVertices;
    private boolean overlay;
    private LayeringTransform layering = LayeringTransform.NO_LAYERING;
    private TextureTransform texturing = TextureTransform.DEFAULT_TEXTURING;

    @ApiStatus.Internal
    public VeilRenderTypeBuilder(String name, VertexFormat format, PrimitiveTopology topology, int bufferSize, boolean affectsCrumbling, boolean sortOnUpload) {
        this.name = name;
        this.format = format;
        this.topology = topology;
        this.bufferSize = bufferSize;
        this.affectsCrumbling = affectsCrumbling;
        this.sortOnUpload = sortOnUpload;
    }

    /**
     * Uses an existing pipeline as the base for this render type. All state set on this builder overrides the pipeline.
     *
     * @param pipeline The pipeline to base this render type on
     * @return This builder
     */
    public VeilRenderTypeBuilder withPipeline(RenderPipeline pipeline) {
        this.basePipeline = pipeline;
        this.veilShader = null;
        return this;
    }

    /**
     * Points this render type at a Veil shader. The pipeline is resolved from the shader when the render type is created.
     *
     * @param shader The id of the Veil shader to use
     * @return This builder
     */
    public VeilRenderTypeBuilder withShader(Identifier shader) {
        this.veilShader = shader;
        this.basePipeline = null;
        this.vertexShader = shader;
        this.fragmentShader = shader;
        return this;
    }

    /**
     * Points this render type at raw Minecraft shader files.
     *
     * @param vertex   The id of the vertex shader
     * @param fragment The id of the fragment shader
     * @return This builder
     */
    public VeilRenderTypeBuilder withShader(Identifier vertex, Identifier fragment) {
        this.basePipeline = null;
        this.veilShader = null;
        this.vertexShader = vertex;
        this.fragmentShader = fragment;
        return this;
    }

    public VeilRenderTypeBuilder cull(VeilRenderType.Cull cull) {
        this.cull = cull;
        return this;
    }

    public VeilRenderTypeBuilder depthTest(VeilRenderType.DepthTest depthTest) {
        this.depthTest = depthTest;
        return this;
    }

    public VeilRenderTypeBuilder writeMask(VeilRenderType.WriteMask writeMask) {
        this.writeMask = writeMask;
        return this;
    }

    public VeilRenderTypeBuilder transparency(VeilRenderType.Transparency transparency) {
        this.transparency = transparency;
        return this;
    }

    public VeilRenderTypeBuilder outline(VeilRenderType.Outline outline) {
        this.outline = outline;
        return this;
    }

    /**
     * Binds a texture to sampler 0.
     *
     * @param texture The texture to bind, or <code>null</code> to leave the sampler unbound
     * @return This builder
     */
    public VeilRenderTypeBuilder texture(@Nullable Identifier texture) {
        return this.texture("Sampler0", texture);
    }

    /**
     * Binds a texture to the specified sampler.
     *
     * @param sampler The name of the sampler to bind, e.g. {@code Sampler1}
     * @param texture The texture to bind, or <code>null</code> to leave the sampler unbound
     * @return This builder
     */
    public VeilRenderTypeBuilder texture(String sampler, @Nullable Identifier texture) {
        if (texture == null) {
            this.textures.remove(sampler);
        } else {
            this.textures.put(sampler, texture);
        }
        return this;
    }

    public VeilRenderTypeBuilder lightmap(boolean lightmap) {
        this.lightmap = lightmap;
        return this;
    }

    public VeilRenderTypeBuilder overlay(boolean overlay) {
        this.overlay = overlay;
        return this;
    }

    public VeilRenderTypeBuilder layering(LayeringTransform layering) {
        this.layering = layering;
        return this;
    }

    public VeilRenderTypeBuilder texturing(TextureTransform texturing) {
        this.texturing = texturing;
        return this;
    }

    /** Sets the patch control-point count for a Veil tessellation shader. */
    public VeilRenderTypeBuilder patches(int vertices) {
        if (vertices <= 0) throw new IllegalArgumentException("Expected a positive patch vertex count");
        this.patchVertices = vertices;
        return this;
    }

    /**
     * Assembles the pipeline and creates the render type.
     *
     * @return A new render type
     * @throws IllegalStateException If no shader or base pipeline was provided
     */
    public RenderType create() {
        if (this.patchVertices != 0 && this.veilShader == null) throw new IllegalStateException("Patch draws require a Veil tessellation shader");
        RenderPipeline.Builder pipeline = this.basePipeline != null
                ? RenderPipeline.builder(MeshRenderTypeDraw.copyState(this.basePipeline)).withLocation(this.name)
                : this.createPipelineBuilder();

        pipeline.withColorTargetState(this.colorTargetState())
                .withDepthStencilState(new DepthStencilState(this.depthTest.compareOp(), this.writeMask.depthWrite()))
                .withCull(this.cull.cull())
                .withVertexBinding(0, this.format)
                .withPrimitiveTopology(this.topology);

        RenderSetup.RenderSetupBuilder setup = RenderSetup.builder(pipeline.build());
        this.textures.forEach(setup::withTexture);
        if (this.lightmap) {
            setup.useLightmap();
        }
        if (this.overlay) {
            setup.useOverlay();
        }
        if (this.affectsCrumbling) {
            setup.affectsCrumbling();
        }
        if (this.sortOnUpload) {
            setup.sortOnUpload();
        }
        setup.setLayeringTransform(this.layering);
        setup.setTextureTransform(this.texturing);
        setup.setOutline(switch (this.outline) {
            case NONE -> RenderSetup.OutlineProperty.NONE;
            case IS_OUTLINE -> RenderSetup.OutlineProperty.IS_OUTLINE;
            case AFFECTS_OUTLINE -> RenderSetup.OutlineProperty.AFFECTS_OUTLINE;
        });
        RenderType type = RenderType.create(this.name, setup.createRenderSetup());
        if (this.veilShader != null) VeilRenderType.registerShader(type, this.veilShader);
        if (this.patchVertices != 0) VeilRenderType.registerPatchVertices(type, this.patchVertices);
        return type;
    }

    private RenderPipeline.Builder createPipelineBuilder() {
        if (this.vertexShader == null || this.fragmentShader == null) {
            throw new IllegalStateException("Render type " + this.name + " has no shader or base pipeline");
        }
        return RenderPipeline.builder()
                .withLocation(this.name)
                .withVertexShader(this.vertexShader)
                .withFragmentShader(this.fragmentShader);
    }

    private ColorTargetState colorTargetState() {
        Optional<BlendFunction> blend = this.transparency.blend();
        return new ColorTargetState(blend, GpuFormat.RGBA8_UNORM, this.writeMask.colorMask());
    }

    /**
     * @return The name of the render type being built
     */
    public String getName() {
        return this.name;
    }

    /**
     * @return The vertex format of the render type being built
     */
    public VertexFormat getFormat() {
        return this.format;
    }

    /**
     * @return The primitive topology of the render type being built
     */
    public PrimitiveTopology getTopology() {
        return this.topology;
    }

    /**
     * @return The buffer size of the render type being built
     */
    public int getBufferSize() {
        return this.bufferSize;
    }

    /**
     * @return Whether this render type affects crumbling
     */
    public boolean affectsCrumbling() {
        return this.affectsCrumbling;
    }

    /**
     * @return Whether this render type sorts on upload
     */
    public boolean sortOnUpload() {
        return this.sortOnUpload;
    }
}
