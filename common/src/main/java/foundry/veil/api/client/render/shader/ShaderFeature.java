package foundry.veil.api.client.render.shader;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.serialization.Codec;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.util.EnumCodec;
import foundry.veil.api.client.render.gpu.ComputePipeline;
import foundry.veil.impl.client.render.gpu.ExtendedGraphicsPipeline;
import io.github.ocelot.glslprocessor.api.node.GlslTree;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;

/**
 * Shader features allow a higher-level way of requesting GLSL functionality without having to manually enable extensions per-shader.
 *
 * @since 2.0.0
 */
public enum ShaderFeature {
    COMPUTE,
    SHADER_STORAGE,
    ATOMIC_COUNTER,
    BINDLESS_TEXTURE,
    /**
     * @since 2.1.0
     */
    CUBE_MAP_ARRAY,
    /**
     * @since 3.0.0
     */
    FLOAT64,
    /**
     * @since 3.0.0
     */
    INT64,
    /**
     * @since 3.0.0
     */
    VERTEX_ATTRIBUTE64,
    /**
     * @since 3.1.0
     */
    TESSELLATION,
    GEOMETRY;

    @ApiStatus.Internal
    public static final ShaderFeature[] FEATURES = values();
    public static final Codec<ShaderFeature> CODEC = EnumCodec.<ShaderFeature>builder("Shader Feature")
            .values(values())
            .build();

    private final String definitionName;

    ShaderFeature() {
        this.definitionName = "SHADER_FEATURE_" + this.name();
    }

    /**
     * @return Whether this feature is supported on this platform
     */
    public boolean isSupported() {
        return switch (this) {
            case COMPUTE, SHADER_STORAGE -> ComputePipeline.isSupported();
            case GEOMETRY -> ExtendedGraphicsPipeline.isSupported(false);
            case TESSELLATION -> VeilRenderSystem.tessellationSupported();
            case ATOMIC_COUNTER, BINDLESS_TEXTURE, CUBE_MAP_ARRAY, VERTEX_ATTRIBUTE64 -> false;
            // Do not query GL from a Vulkan process or infer enabled features from the driver's hardware version.
            case FLOAT64 -> RenderSystem.getDevice().getDeviceInfo().underlyingExtensions().contains("GL_ARB_gpu_shader_fp64");
            case INT64 -> RenderSystem.getDevice().getDeviceInfo().underlyingExtensions().contains("GL_ARB_gpu_shader_int64");
        };
    }

    /**
     * @return The shader definition name in GLSL code
     */
    public String getDefinitionName() {
        return this.definitionName;
    }

    /**
     * Modifies the specified shader source to add the required GLSL extensions.
     *
     * @param shaderType The type of shader to modify
     * @param tree       The tree to modify
     * @since 3.4.0
     */
    public void modifyShader(int shaderType, GlslTree tree) {
        final List<String> directives = tree.getDirectives();
        switch (this) {
            case ATOMIC_COUNTER -> directives.add("#extension GL_ARB_shader_atomic_counters : require");
            case BINDLESS_TEXTURE -> {
                directives.add("#extension GL_ARB_bindless_texture : require");
                directives.add("#extension GL_NV_gpu_shader5 : enable");
                directives.add("#extension GL_EXT_nonuniform_qualifier : enable");
            }
            case FLOAT64 -> directives.add("#extension GL_ARB_gpu_shader_fp64 : require");
            case INT64 -> directives.add("#extension GL_ARB_gpu_shader_int64 : require");
            case VERTEX_ATTRIBUTE64 -> directives.add("#extension GL_ARB_vertex_attrib_64bit : require");
            // Extended-stage sources compile as GLSL 450 without desktop GL-only directives.
            case TESSELLATION, GEOMETRY -> {}
        }
    }
}
