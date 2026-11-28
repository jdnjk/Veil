package foundry.veil.impl.client.render.gpu;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.frontend.shaders.SPIRVModule;
import com.mojang.renderpearl.util.ShaderCompileException;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.spvc.SpvcReflectedResource;

import java.util.Locale;
import java.util.List;

import static org.lwjgl.opengl.GL20C.GL_FRAGMENT_SHADER;
import static org.lwjgl.opengl.GL20C.GL_VERTEX_SHADER;
import static org.lwjgl.opengl.GL32C.GL_GEOMETRY_SHADER;
import static org.lwjgl.opengl.GL40C.GL_TESS_CONTROL_SHADER;
import static org.lwjgl.opengl.GL40C.GL_TESS_EVALUATION_SHADER;
import static org.lwjgl.util.shaderc.Shaderc.*;
import static org.lwjgl.util.spvc.Spv.*;
import static org.lwjgl.util.spvc.Spvc.*;
import static org.lwjgl.vulkan.VK10.*;

/** Carries native stage information that RenderPearl's vertex/fragment enum cannot represent. */
public final class ExtendedShaderModule extends SPIRVModule {
    private final int stage;
    private List<GraphicsStorageBindings.Slot> storage = List.of();
    private final int patchVertices;

    private ExtendedShaderModule(java.nio.ByteBuffer code, int stage, int patchVertices) {
        super(code, stage == GL_FRAGMENT_SHADER ? ShaderType.FRAGMENT : ShaderType.VERTEX);
        this.stage = stage;
        this.patchVertices = patchVertices;
    }

    public int glStage() { return this.stage; }
    public int patchVertices() { return this.patchVertices; }
    public List<GraphicsStorageBindings.Slot> storage() { return this.storage; }
    void setStorage(List<GraphicsStorageBindings.Slot> storage) { this.storage = storage; }

    public int vkStage() {
        return switch (this.stage) {
            case GL_VERTEX_SHADER -> VK_SHADER_STAGE_VERTEX_BIT;
            case GL_TESS_CONTROL_SHADER -> VK_SHADER_STAGE_TESSELLATION_CONTROL_BIT;
            case GL_TESS_EVALUATION_SHADER -> VK_SHADER_STAGE_TESSELLATION_EVALUATION_BIT;
            case GL_GEOMETRY_SHADER -> VK_SHADER_STAGE_GEOMETRY_BIT;
            case GL_FRAGMENT_SHADER -> VK_SHADER_STAGE_FRAGMENT_BIT;
            default -> throw new AssertionError(this.stage);
        };
    }

    public static ExtendedShaderModule compile(String name, int stage, int patchVertices, String source) throws ShaderCompileException {
        int kind = switch (stage) {
            case GL_VERTEX_SHADER -> shaderc_vertex_shader;
            case GL_TESS_CONTROL_SHADER -> shaderc_tess_control_shader;
            case GL_TESS_EVALUATION_SHADER -> shaderc_tess_evaluation_shader;
            case GL_GEOMETRY_SHADER -> shaderc_geometry_shader;
            case GL_FRAGMENT_SHADER -> shaderc_fragment_shader;
            default -> throw new IllegalArgumentException("Unsupported graphics stage " + stage);
        };
        long compiler = shaderc_compiler_initialize();
        long options = shaderc_compile_options_initialize();
        long result = 0;
        try {
            if (compiler == 0 || options == 0) throw new ShaderCompileException("Unable to initialize shaderc");
            var info = RenderSystem.getDevice().getDeviceInfo();
            shaderc_compile_options_set_target_env(options, shaderc_target_env_vulkan, shaderc_env_version_vulkan_1_2);
            shaderc_compile_options_set_auto_bind_uniforms(options, true);
            if (info.isZZeroToOne()) shaderc_compile_options_add_macro_definition(options, "RENDERPEARL_DEPTH_IS_ZERO_TO_ONE", "");
            if (info.hintsAndWorkarounds().isExplicitDepthRequired()) shaderc_compile_options_add_macro_definition(options, "RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE", "");
            result = shaderc_compile_into_spv(compiler, source, kind, name, "main", options);
            if (result == 0) throw new ShaderCompileException("No shaderc result for " + name);
            if (shaderc_result_get_compilation_status(result) != shaderc_compilation_status_success) {
                throw new ShaderCompileException(name + ": " + shaderc_result_get_error_message(result));
            }
            var code = shaderc_result_get_bytes(result);
            var copy = MemoryUtil.memAlloc(code.remaining());
            MemoryUtil.memCopy(code, copy);
            return new ExtendedShaderModule(copy, stage, patchVertices);
        } finally {
            if (result != 0) shaderc_result_release(result);
            if (options != 0) shaderc_compile_options_release(options);
            if (compiler != 0) shaderc_compiler_release(compiler);
        }
    }

    public String toOpenGl() throws ShaderCompileException {
        try (var stack = MemoryStack.stackPush()) {
            var out = stack.mallocPointer(1);
            check(spvc_context_create(out));
            long context = out.get(0);
            try {
                var words = this.spv().asIntBuffer();
                check(spvc_context_parse_spirv(context, words, words.remaining(), out));
                check(spvc_context_create_compiler(context, SPVC_BACKEND_GLSL, out.get(0), SPVC_CAPTURE_MODE_TAKE_OWNERSHIP, out));
                long compiler = out.get(0);
                check(spvc_compiler_create_compiler_options(compiler, out));
                long options = out.get(0);
                int version = GL.getCapabilities().OpenGL45 ? 450 : this.storage.isEmpty() ? 410 : 430;
                check(spvc_compiler_options_set_uint(options, SPVC_COMPILER_OPTION_GLSL_VERSION, version));
                check(spvc_compiler_options_set_bool(options, SPVC_COMPILER_OPTION_GLSL_SEPARATE_SHADER_OBJECTS, true));
                check(spvc_compiler_install_compiler_options(compiler, options));
                check(spvc_compiler_create_shader_resources(compiler, out));
                long resources = out.get(0);
                var count = stack.mallocPointer(1);
                for (int type : new int[]{SPVC_RESOURCE_TYPE_UNIFORM_BUFFER, SPVC_RESOURCE_TYPE_SAMPLED_IMAGE}) {
                    check(spvc_resources_get_resource_list_for_type(resources, type, out, count));
                    if (count.get(0) == 0) continue;
                    var uniforms = SpvcReflectedResource.create(out.get(0), Math.toIntExact(count.get(0)));
                    while (uniforms.hasRemaining()) {
                        var uniform = uniforms.get();
                        int binding = spvc_compiler_get_decoration(compiler, uniform.id(), SpvDecorationBinding);
                        String name = String.format(Locale.ROOT, "_uniform_00_%02d", binding);
                        if (type == SPVC_RESOURCE_TYPE_UNIFORM_BUFFER) {
                            spvc_compiler_set_name(compiler, uniform.base_type_id(), name);
                            spvc_compiler_set_name(compiler, uniform.id(), name + "_instance");
                        } else {
                            spvc_compiler_set_name(compiler, uniform.id(), name);
                        }
                    }
                }
                if (!this.storage.isEmpty()) {
                    int firstBinding = this.storage.getFirst().vkBinding();
                    for (int type : new int[]{SPVC_RESOURCE_TYPE_STORAGE_BUFFER, SPVC_RESOURCE_TYPE_STORAGE_IMAGE}) {
                        check(spvc_resources_get_resource_list_for_type(resources, type, out, count));
                        if (count.get(0) == 0) continue;
                        var resourcesOfType = SpvcReflectedResource.create(out.get(0), Math.toIntExact(count.get(0)));
                        for (var resource : resourcesOfType) {
                            int binding = spvc_compiler_get_decoration(compiler, resource.id(), SpvDecorationBinding);
                            spvc_compiler_set_decoration(compiler, resource.id(), SpvDecorationBinding, this.storage.get(binding - firstBinding).glBinding());
                        }
                    }
                }
                check(spvc_compiler_compile(compiler, out));
                String glsl = MemoryUtil.memUTF8(out.get(0));
                // GLSL before 4.50 rejects shaderc's default gl_PerVertex member even when unused.
                return version >= 450 ? glsl : glsl.replaceAll("(?m)^\\h*float gl_CullDistance\\[\\d+];\\R", "");
            } finally {
                spvc_context_destroy(context);
            }
        }
    }

    private static void check(int result) throws ShaderCompileException {
        if (result != SPVC_SUCCESS) throw new ShaderCompileException("Extended graphics shader translation failed: " + result);
    }
}
