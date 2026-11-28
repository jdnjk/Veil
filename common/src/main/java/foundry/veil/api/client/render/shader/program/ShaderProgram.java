package foundry.veil.api.client.render.shader.program;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.gpu.ComputePipeline;
import foundry.veil.api.client.render.shader.ShaderFeature;
import foundry.veil.api.client.render.shader.compiler.CompiledShader;
import foundry.veil.api.client.render.shader.texture.ShaderTextureSource;
import foundry.veil.api.client.render.shader.uniform.ShaderUniform;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fc;
import org.lwjgl.system.NativeResource;

import java.util.List;
import java.util.Set;

import static org.lwjgl.opengl.GL20C.*;
import static org.lwjgl.opengl.GL32C.GL_GEOMETRY_SHADER;
import static org.lwjgl.opengl.GL40C.GL_TESS_CONTROL_SHADER;
import static org.lwjgl.opengl.GL40C.GL_TESS_EVALUATION_SHADER;
import static org.lwjgl.opengl.GL43C.GL_COMPUTE_SHADER;

/**
 * Represents a usable shader program with shaders attached.
 *
 * @author Ocelot
 */
@ApiStatus.NonExtendable
public interface ShaderProgram extends NativeResource, UniformAccess, TextureUniformAccess {

    /** The pipeline selected by the last prepareDraw; owned by this program, not the vanilla cache. */
    RenderPipeline getPipeline();

    /** Takes a snapshot of descriptor resources before opening the pass. */
    default void prepareDraw() {
        this.prepareDraw(ShaderTextureSource.GLOBAL_CONTEXT);
    }

    default void prepareDraw(@Nullable ShaderTextureSource.Context context) {
        this.prepareDraw(context, List.of(GpuFormat.RGBA8_UNORM));
    }

    /** Color formats must match the render pass attachments in slot order (null denotes an unused slot). */
    void prepareDraw(@Nullable ShaderTextureSource.Context context, List<GpuFormat> colorFormats);

    void prepareDraw(@Nullable ShaderTextureSource.Context context, List<GpuFormat> colorFormats, int writeMask, @Nullable DepthStencilState depthState);

    /** Explicit draw state for custom vertex layouts, instancing, depth testing and culling. */
    void prepareDraw(@Nullable ShaderTextureSource.Context context, List<GpuFormat> colorFormats,
                     PrimitiveTopology topology, List<VertexFormat> bindings, @Nullable DepthStencilState depth, boolean cull);

    /** Takes the per-target blend/mask, depth test, culling and polygon mode from an existing render state. */
    void prepareDraw(@Nullable ShaderTextureSource.Context context, List<GpuFormat> colorFormats,
                     PrimitiveTopology topology, List<VertexFormat> bindings, RenderPipeline renderState);

    /** Prepares a draw with an explicit number of tessellation control points, or zero for the program default. */
    void prepareDraw(@Nullable ShaderTextureSource.Context context, List<GpuFormat> colorFormats,
                     PrimitiveTopology topology, List<VertexFormat> bindings, RenderPipeline renderState, int patchVertices);

    /** Binds the prepared pipeline and resources into this pass. */
    void bind(RenderPass pass);

    /** Takes the prepared resources for deferred execution during this frame, before the program is reloaded or freed. */
    PreparedDraw takePreparedDraw();

    /** Binds a borrowed buffer slice to a named storage block. */
    void setStorageBlock(CharSequence name, @Nullable GpuBufferSlice slice);

    /** Binds a borrowed storage image to a named shader resource. */
    void setStorageImage(CharSequence name, @Nullable ComputePipeline.Image image);

    /** Dispatches the compute stage outside a render pass. */
    void dispatchCompute(int groupsX, int groupsY, int groupsZ);

    /** Dispatches the compute stage with GPU-supplied group counts. */
    void dispatchComputeIndirect(GpuBufferSlice command);

    @FunctionalInterface
    interface PreparedDraw {
        void bind(RenderPass pass);
    }

    default void setDefaultUniforms(PrimitiveTopology mode) {
        this.setDefaultUniforms(mode, RenderSystem.getModelViewMatrixCopy(), VeilRenderSystem.renderer().getCameraMatrices().getProjectionMatrix());
    }

    void setDefaultUniforms(PrimitiveTopology mode, Matrix4fc modelViewMatrix, Matrix4fc projectionMatrix);

    /** Assign a borrowed buffer slice to a named uniform block. */
    void setUniformBlock(CharSequence name, @Nullable GpuBufferSlice slice);

    ShaderUniformCache getUniformCache();

    /** True if setTexture supplied a sampler override (not a definition/resource default). */
    boolean hasTextureOverride(CharSequence name);

    /**
     * @return The active buffers in the compiled program
     * @since 2.3.0
     */
    int getActiveDynamicBuffers();

    @Override
    @Nullable ShaderUniform getUniform(CharSequence name);

    /**
     * @return The definition used to compile the latest version of this shader
     */
    @Nullable
    ProgramDefinition getDefinition();

    /**
     * @return The shaders attached to this program
     */
    Int2ObjectMap<CompiledShader> getShaders();

    /**
     * @return The vertex shader attached to this program or <code>null</code> if there is no valid shader
     * @since 3.4.0
     */
    default @Nullable CompiledShader getVertexShader() {
        return this.getShaders().get(GL_VERTEX_SHADER);
    }

    /**
     * @return The geometry shader attached to this program or <code>null</code> if there is no valid shader
     * @since 3.4.0
     */
    default @Nullable CompiledShader getGeometryShader() {
        return this.getShaders().get(GL_GEOMETRY_SHADER);
    }

    /**
     * @return The tessellation control shader attached to this program or <code>null</code> if there is no valid shader
     * @since 3.4.0
     */
    default @Nullable CompiledShader getTessellationControlShader() {
        return this.getShaders().get(GL_TESS_CONTROL_SHADER);
    }

    /**
     * @return The tessellation evaluation shader attached to this program or <code>null</code> if there is no valid shader
     * @since 3.4.0
     */
    default @Nullable CompiledShader getTessellationEvaluationShader() {
        return this.getShaders().get(GL_TESS_EVALUATION_SHADER);
    }

    /**
     * @return The fragment shader attached to this program or <code>null</code> if there is no valid shader
     * @since 3.4.0
     */
    default @Nullable CompiledShader getFragmentShader() {
        return this.getShaders().get(GL_FRAGMENT_SHADER);
    }

    /**
     * @return The compute shader attached to this program or <code>null</code> if there is no valid shader
     * @since 3.4.0
     */
    default @Nullable CompiledShader getComputeShader() {
        return this.getShaders().get(GL_COMPUTE_SHADER);
    }

    /**
     * @return Whether this program has a valid compiled shader
     * @since 2.0.0
     */
    boolean isValid();

    /**
     * @return Whether this program has the vertex stage
     */
    default boolean hasVertex() {
        return this.getShaders().containsKey(GL_VERTEX_SHADER);
    }

    /**
     * @return Whether this program has the geometry stage
     */
    default boolean hasGeometry() {
        return this.getShaders().containsKey(GL_GEOMETRY_SHADER);
    }

    /**
     * @return Whether this program has the fragment stage
     */
    default boolean hasFragment() {
        return this.getShaders().containsKey(GL_FRAGMENT_SHADER);
    }

    /**
     * @return Whether this program has the tesselation stages
     */
    default boolean hasTesselation() {
        Int2ObjectMap<CompiledShader> shaders = this.getShaders();
        return shaders.containsKey(GL_TESS_CONTROL_SHADER) && shaders.containsKey(GL_TESS_EVALUATION_SHADER);
    }

    /**
     * @return Whether this program has the compute stage
     */
    default boolean isCompute() {
        return this.getShaders().containsKey(GL_COMPUTE_SHADER);
    }

    /**
     * @return The features this program needs to function
     * @since 2.0.0
     */
    Set<ShaderFeature> getRequiredFeatures();

    /**
     * @return A guess at the best vertex format for this program
     */
    @Nullable
    VertexFormat getFormat();

    /**
     * @return All shader definitions this program depends on
     */
    Set<String> getDefinitionDependencies();

    /**
     * @return The name of this program
     */
    Identifier getName();

}
