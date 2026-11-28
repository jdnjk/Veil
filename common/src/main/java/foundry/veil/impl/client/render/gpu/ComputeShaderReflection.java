package foundry.veil.impl.client.render.gpu;

import foundry.veil.api.client.render.gpu.ComputePipeline.BindingType;
import foundry.veil.api.client.render.shader.compiler.ShaderException;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.spvc.SpvcReflectedResource;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import static org.lwjgl.util.spvc.Spv.SpvDecorationBinding;
import static org.lwjgl.util.spvc.Spv.SpvDecorationDescriptorSet;
import static org.lwjgl.util.spvc.Spvc.*;

final class ComputeShaderReflection {
    private ComputeShaderReflection() {
    }

    static void validate(MemoryStack stack, ByteBuffer spirv, List<BindingType> layout) throws ShaderException {
        var ptr = stack.mallocPointer(1);
        check(spvc_context_create(ptr));
        long context = ptr.get(0);
        try {
            var words = spirv.order(ByteOrder.nativeOrder()).asIntBuffer();
            check(spvc_context_parse_spirv(context, words, words.remaining(), ptr));
            check(spvc_context_create_compiler(context, SPVC_BACKEND_NONE, ptr.get(0), SPVC_CAPTURE_MODE_TAKE_OWNERSHIP, ptr));
            long compiler = ptr.get(0);
            check(spvc_compiler_create_shader_resources(compiler, ptr));
            long resources = ptr.get(0);
            var count = stack.mallocPointer(1);
            var found = new boolean[layout.size()];
            for (int type = SPVC_RESOURCE_TYPE_UNIFORM_BUFFER; type <= SPVC_RESOURCE_TYPE_ACCELERATION_STRUCTURE; type++) {
                check(spvc_resources_get_resource_list_for_type(resources, type, ptr, count));
                if (count.get(0) == 0) continue;
                BindingType bindingType = switch (type) {
                    case SPVC_RESOURCE_TYPE_UNIFORM_BUFFER -> BindingType.UNIFORM_BUFFER;
                    case SPVC_RESOURCE_TYPE_STORAGE_BUFFER -> BindingType.STORAGE_BUFFER;
                    case SPVC_RESOURCE_TYPE_STORAGE_IMAGE -> BindingType.STORAGE_IMAGE;
                    default -> throw new ShaderException("Unsupported compute shader resource type " + type);
                };
                var descriptors = SpvcReflectedResource.create(ptr.get(0), Math.toIntExact(count.get(0)));
                while (descriptors.hasRemaining()) {
                    var resource = descriptors.get();
                    int binding = spvc_compiler_get_decoration(compiler, resource.id(), SpvDecorationBinding);
                    int set = spvc_compiler_get_decoration(compiler, resource.id(), SpvDecorationDescriptorSet);
                    long resourceType = spvc_compiler_get_type_handle(compiler, resource.type_id());
                    if (binding < 0 || binding >= layout.size() || set != 0 || layout.get(binding) != bindingType
                            || found[binding] || spvc_type_get_num_array_dimensions(resourceType) != 0) {
                        throw new ShaderException("Compute shader resource " + resource.nameString() + " does not match binding " + binding);
                    }
                    found[binding] = true;
                }
            }
            for (int i = 0; i < found.length; i++) {
                if (!found[i]) throw new ShaderException("Compute shader is missing the resource for binding " + i);
            }
        } finally {
            spvc_context_destroy(context);
        }
    }

    private static void check(int result) throws ShaderException {
        if (result != SPVC_SUCCESS) {
            throw new ShaderException("Compute SPIR-V reflection failed: " + result);
        }
    }
}
