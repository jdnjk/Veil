package foundry.veil.impl.client.render.gpu;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline.CreateInfo;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.mojang.renderpearl.backend.vulkan.init.VulkanFeature;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import com.mojang.renderpearl.frontend.FrontendRenderPipeline;
import com.mojang.renderpearl.util.ShaderCompileException;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.mixin.gpu.FrontendGpuDeviceAccessor;
import foundry.veil.mixin.gpu.VulkanCommandEncoderAccessor;
import foundry.veil.mixin.gpu.VulkanDeviceAccessor;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties2;
import org.lwjgl.vulkan.VkPhysicalDevicePushDescriptorPropertiesKHR;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.lwjgl.opengl.GL20C.GL_VERTEX_SHADER;
import static org.lwjgl.opengl.GL40C.GL_MAX_PATCH_VERTICES;
import static org.lwjgl.opengl.GL11C.glGetInteger;
import static org.lwjgl.util.spvc.Spvc.SPVC_RESOURCE_TYPE_UNIFORM_BUFFER;
import static org.lwjgl.util.spvc.Spvc.SPVC_RESOURCE_TYPE_SAMPLED_IMAGE;
import static org.lwjgl.vulkan.VK10.vkGetPhysicalDeviceProperties;
import static org.lwjgl.opengl.GL43C.GL_MAX_IMAGE_UNITS;
import static org.lwjgl.opengl.GL43C.GL_MAX_SHADER_STORAGE_BUFFER_BINDINGS;
import static org.lwjgl.util.spvc.Spvc.SPVC_RESOURCE_TYPE_STORAGE_BUFFER;
import static org.lwjgl.util.spvc.Spvc.SPVC_RESOURCE_TYPE_STORAGE_IMAGE;
import static org.lwjgl.vulkan.VK11.vkGetPhysicalDeviceProperties2;
import static org.lwjgl.vulkan.VK10.VK_SHADER_STAGE_FRAGMENT_BIT;

/** Extends the backend stage list while retaining the vanilla pass, bindings and draw validation. */
public final class ExtendedGraphicsPipeline {
    public static final FeatureSet GEOMETRY = feature("geometryShader");
    public static final FeatureSet TESSELLATION = feature("tessellationShader");
    public static final FeatureSet VERTEX_STORES = feature("vertexPipelineStoresAndAtomics");
    public static final FeatureSet FRAGMENT_STORES = feature("fragmentStoresAndAtomics");

    private ExtendedGraphicsPipeline() {}

    private static FeatureSet feature(String name) {
        return new FeatureSet("Veil " + name, Set.of(), Set.of(new VulkanFeature(VulkanFeatureSets.VK10_FEATURES_STRUCT, name)));
    }

    public static boolean isSupported(boolean tessellation) {
        if (RenderSystem.tryGetDevice() == null) return false;
        if (VeilRenderSystem.isOpenGl()) {
            return GL.getCapabilities().OpenGL41;
        }
        var encoder = (FrontendCommandEncoder) RenderSystem.getDevice().createCommandEncoder();
        if (!(encoder.backend() instanceof VulkanCommandEncoder vulkan)) return false;
        return enabledFeatures(vulkan).contains(tessellation ? TESSELLATION : GEOMETRY);
    }

    private static FeatureSet enabledFeatures(VulkanCommandEncoder encoder) {
        return ((VulkanDeviceAccessor) ((VulkanCommandEncoderAccessor) encoder).veil$getDevice()).veil$getEnabledFeatures();
    }

    static long vulkanStorageAlignment() {
        var encoder = (FrontendCommandEncoder) RenderSystem.getDevice().createCommandEncoder();
        var device = ((VulkanCommandEncoderAccessor) encoder.backend()).veil$getDevice().vkDevice();
        try (var stack = MemoryStack.stackPush()) {
            var props = VkPhysicalDeviceProperties.calloc(stack);
            vkGetPhysicalDeviceProperties(device.getPhysicalDevice(), props);
            return props.limits().minStorageBufferOffsetAlignment();
        }
    }

    private static void validateStorage(List<GraphicsStorageBindings.Slot> slots, int total, int buffers, int images) throws ShaderCompileException {
        if (slots.isEmpty()) return;
        if (VeilRenderSystem.isOpenGl()) {
            if (!GL.getCapabilities().OpenGL43 || buffers > glGetInteger(GL_MAX_SHADER_STORAGE_BUFFER_BINDINGS) || images > glGetInteger(GL_MAX_IMAGE_UNITS)) {
                throw new ShaderCompileException("Graphics storage descriptors exceed the OpenGL limits");
            }
            return;
        }
        var encoder = (VulkanCommandEncoder) ((FrontendCommandEncoder) RenderSystem.getDevice().createCommandEncoder()).backend();
        var features = enabledFeatures(encoder);
        for (var slot : slots) {
            if (((slot.stageFlags() & VK_SHADER_STAGE_FRAGMENT_BIT) != 0 && !features.contains(FRAGMENT_STORES))
                    || ((slot.stageFlags() & ~VK_SHADER_STAGE_FRAGMENT_BIT) != 0 && !features.contains(VERTEX_STORES))) {
                throw new ShaderCompileException("Graphics storage descriptor " + slot.name() + " uses stages without enabled Vulkan storage features");
            }
        }
        var device = ((VulkanCommandEncoderAccessor) encoder).veil$getDevice().vkDevice();
        try (var stack = MemoryStack.stackPush()) {
            var limits = VkPhysicalDevicePushDescriptorPropertiesKHR.calloc(stack).sType$Default();
            var props = VkPhysicalDeviceProperties2.calloc(stack).sType$Default().pNext(limits.address());
            vkGetPhysicalDeviceProperties2(device.getPhysicalDevice(), props);
            if (total > limits.maxPushDescriptors()) throw new ShaderCompileException("Graphics descriptors exceed the Vulkan push descriptor limit");
        }
    }

    public static int maxPatchVertices() {
        if (VeilRenderSystem.isOpenGl()) return glGetInteger(GL_MAX_PATCH_VERTICES);
        var encoder = (FrontendCommandEncoder) RenderSystem.getDevice().createCommandEncoder();
        var device = ((VulkanCommandEncoderAccessor) encoder.backend()).veil$getDevice().vkDevice();
        try (var stack = MemoryStack.stackPush()) {
            var properties = VkPhysicalDeviceProperties.calloc(stack);
            vkGetPhysicalDeviceProperties(device.getPhysicalDevice(), properties);
            return properties.limits().maxTessellationPatchSize();
        }
    }

    public static int patchVertices(CreateInfo info) {
        return !info.shaders().isEmpty() && info.shaders().getFirst().module() instanceof ExtendedShaderModule extended ? extended.patchVertices() : 0;
    }

    public record Compiled(CompiledRenderPipeline pipeline, List<GraphicsStorageBindings.Slot> storage) {}

    public static List<GraphicsStorageBindings.Slot> storageSlots(CreateInfo info) {
        return !info.shaders().isEmpty() && info.shaders().getFirst().module() instanceof ExtendedShaderModule extended ? extended.storage() : List.of();
    }

    public static Compiled compile(RenderPipeline description, Map<Integer, String> sources, int patchVertices) throws ShaderCompileException {
        var device = RenderSystem.getDevice();
        if (description.getPolygonMode() == PolygonMode.WIREFRAME && !device.getDeviceInfo().features().wireframeFillMode()) {
            throw new ShaderCompileException("Wireframe is not supported on this device");
        }
        var backend = ((FrontendGpuDeviceAccessor) device).veil$getBackend();
        var shaders = new ArrayList<CreateInfo.Shader>(sources.size());
        try {
            for (var entry : sources.entrySet()) {
                String name = description.getLocation().toString();
                var module = ExtendedShaderModule.compile(name, entry.getKey(), patchVertices, entry.getValue());
                shaders.add(new CreateInfo.Shader(name, "main", module));
            }
            var vertex = shaders.stream().map(CreateInfo.Shader::module).map(ExtendedShaderModule.class::cast)
                    .filter(stage -> stage.glStage() == GL_VERTEX_SHADER).findFirst().orElseThrow();
            var inputs = vertex.reflect().inputs();
            var vertexFormats = description.getVertexFormatBindings();
            var buffers = new ArrayList<CreateInfo.VertexBuffer>();
            var attributes = new ArrayList<CreateInfo.AttribBinding>();
            for (int slot = 0; slot < vertexFormats.size(); slot++) {
                var format = vertexFormats.get(slot);
                if (format == null) continue;
                buffers.add(new CreateInfo.VertexBuffer(slot, format.getVertexSize(), format.getStepRate()));
            }
            for (var input : inputs) {
                int columns = 0;
                for (int slot = 0; slot < vertexFormats.size(); slot++) {
                    var format = vertexFormats.get(slot);
                    if (format == null) continue;
                    for (var attr : format.getElements()) {
                        if (attr.name().equals(input.name())) {
                            attributes.add(new CreateInfo.AttribBinding(slot, input.location() + columns++, attr.offset(), attr.format()));
                        }
                    }
                }
                if (columns == 0) throw new ShaderCompileException("Missing vertex input " + input.name());
            }
            var uniformIndices = new Object2IntOpenHashMap<String>();
            var layout = BindGroupLayout.flattenUniforms(description.getBindGroupLayouts());
            var used = new ArrayList<BindGroupLayout.UniformDescription>();
            var storage = new LinkedHashMap<String, List<StorageResource>>();
            for (var shader : shaders) {
                var reflection = shader.module().reflect();
                if (!reflection.pushConstants().isEmpty()) throw new ShaderCompileException("Push constants are not supported in Veil graphics shaders");
                for (var resource : reflection.descriptors()) {
                    if (resource.resourceType() == SPVC_RESOURCE_TYPE_STORAGE_BUFFER || resource.resourceType() == SPVC_RESOURCE_TYPE_STORAGE_IMAGE) {
                        var type = resource.resourceType() == SPVC_RESOURCE_TYPE_STORAGE_BUFFER ? GraphicsStorageBindings.Type.BUFFER : GraphicsStorageBindings.Type.IMAGE;
                        if (resource.type().arrayDimensions() != 0 || type == GraphicsStorageBindings.Type.IMAGE && resource.type().dimensions() != 1) {
                            throw new ShaderCompileException("Unsupported graphics storage resource " + resource.name());
                        }
                        storage.computeIfAbsent(resource.name(), key -> new ArrayList<>()).add(new StorageResource(resource, type,
                                ((ExtendedShaderModule) shader.module()).vkStage()));
                        continue;
                    }
                    int index = uniformIndices.getOrDefault(resource.name(), -1);
                    if (index == -1) {
                        var match = layout.stream().filter(u -> u.name().equals(resource.name())).findFirst().orElse(null);
                        if (match == null) throw new ShaderCompileException("Missing declaration for " + resource.name());
                        index = used.size();
                        used.add(match);
                        uniformIndices.put(match.name(), index);
                    }
                    var expected = used.get(index).type();
                    if (!(expected == UniformType.UNIFORM_BUFFER && resource.resourceType() == SPVC_RESOURCE_TYPE_UNIFORM_BUFFER)
                            && !(expected == UniformType.COMBINED_IMAGE_SAMPLER && resource.resourceType() == SPVC_RESOURCE_TYPE_SAMPLED_IMAGE)) {
                        throw new ShaderCompileException("Unsupported descriptor type for " + resource.name());
                    }
                    resource.descriptorSetIndex(0);
                    resource.binding(index);
                }
            }
            var storageSlots = new ArrayList<GraphicsStorageBindings.Slot>(storage.size());
            int nextBuffer = 0;
            int nextImage = 0;
            for (var entry : storage.entrySet()) {
                var type = entry.getValue().getFirst().type();
                int vkBinding = used.size() + storageSlots.size();
                int glBinding = type == GraphicsStorageBindings.Type.BUFFER ? nextBuffer++ : nextImage++;
                int stageFlags = 0;
                for (var resource : entry.getValue()) {
                    if (type != resource.type()) throw new ShaderCompileException("Conflicting graphics storage types for " + entry.getKey());
                    resource.descriptor().descriptorSetIndex(0);
                    resource.descriptor().binding(vkBinding);
                    stageFlags |= resource.stage();
                }
                storageSlots.add(new GraphicsStorageBindings.Slot(entry.getKey(), type, vkBinding, glBinding, stageFlags));
            }
            List<GraphicsStorageBindings.Slot> slots = List.copyOf(storageSlots);
            validateStorage(slots, used.size() + slots.size(), nextBuffer, nextImage);
            for (var shader : shaders) ((ExtendedShaderModule) shader.module()).setStorage(slots);
            var info = new CreateInfo(description.getLocation().toString(), shaders, buffers, attributes, used, 0,
                    description.getDepthStencilState(), description.getPolygonMode(), description.isCull(), description.getColorTargetStates(),
                    description.getPrimitiveTopology());
            BackendRenderPipeline compiled = backend.compilePipeline(info).finishCompile();
            if (compiled == null) throw new ShaderCompileException("Backend rejected " + description.getLocation());
            var frontend = new FrontendRenderPipeline(info.name(), compiled, vertexFormats, uniformIndices, List.copyOf(used),
                    description.getColorTargetStates(), description.wantsDepthTexture(), 0);
            return new Compiled(frontend, slots);
        } finally {
            for (var shader : shaders) shader.module().close();
        }
    }

    private record StorageResource(com.mojang.renderpearl.backend.api.SpvModule.Reflection.Descriptor descriptor, GraphicsStorageBindings.Type type, int stage) {}
}
