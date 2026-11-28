package foundry.veil.impl.client.render.gpu;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuBuffer;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import foundry.veil.api.client.render.shader.compiler.ShaderException;
import foundry.veil.mixin.gpu.VulkanCommandEncoderAccessor;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import java.util.List;

import static org.lwjgl.util.shaderc.Shaderc.*;
import static org.lwjgl.vulkan.KHRPushDescriptor.*;
import static org.lwjgl.vulkan.VK12.*;

final class VulkanComputePipeline extends NativeComputePipeline {
    private final VulkanCommandEncoder encoder;
    private final VkDevice device;
    private final long descriptorLayout;
    private final long pipelineLayout;
    private final long pipeline;

    private VulkanComputePipeline(FrontendCommandEncoder frontend, List<BindingType> layout, Limits limits,
                                  VulkanCommandEncoder encoder, VkDevice device, long descriptorLayout, long pipelineLayout, long pipeline) {
        super(frontend, layout, limits);
        this.encoder = encoder;
        this.device = device;
        this.descriptorLayout = descriptorLayout;
        this.pipelineLayout = pipelineLayout;
        this.pipeline = pipeline;
    }

    static VulkanComputePipeline compile(FrontendCommandEncoder frontend, VulkanCommandEncoder encoder, Identifier name,
                                         String source, List<BindingType> layout) throws ShaderException {
        VkDevice device = ((VulkanCommandEncoderAccessor) encoder).veil$getDevice().vkDevice();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var properties = VkPhysicalDeviceProperties.calloc(stack);
            vkGetPhysicalDeviceProperties(device.getPhysicalDevice(), properties);
            var hardware = properties.limits();
            var limits = new Limits(Integer.toUnsignedLong(hardware.maxComputeWorkGroupCount(0)),
                    Integer.toUnsignedLong(hardware.maxComputeWorkGroupCount(1)), Integer.toUnsignedLong(hardware.maxComputeWorkGroupCount(2)),
                    hardware.minUniformBufferOffsetAlignment(), hardware.minStorageBufferOffsetAlignment());
            var pushProperties = VkPhysicalDevicePushDescriptorPropertiesKHR.calloc(stack).sType$Default();
            var properties2 = VkPhysicalDeviceProperties2.calloc(stack).sType$Default().pNext(pushProperties.address());
            vkGetPhysicalDeviceProperties2(device.getPhysicalDevice(), properties2);
            if (layout.size() > pushProperties.maxPushDescriptors()) {
                throw new ShaderException("Too many compute descriptors for Vulkan: " + layout.size());
            }

            long shader = compileModule(device, stack, name, source, layout);
            long descriptorLayout = VK_NULL_HANDLE;
            long pipelineLayout = VK_NULL_HANDLE;
            long pipeline = VK_NULL_HANDLE;
            try {
                var ptr = stack.mallocLong(1);
                if (!layout.isEmpty()) {
                    var descriptors = VkDescriptorSetLayoutBinding.calloc(layout.size(), stack);
                    for (int i = 0; i < layout.size(); i++) {
                        descriptors.get(i).binding(i).descriptorCount(1).descriptorType(descriptorType(layout.get(i)))
                                .stageFlags(VK_SHADER_STAGE_COMPUTE_BIT);
                    }
                    var descriptorInfo = VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default()
                            .flags(VK_DESCRIPTOR_SET_LAYOUT_CREATE_PUSH_DESCRIPTOR_BIT_KHR).pBindings(descriptors);
                    check(vkCreateDescriptorSetLayout(device, descriptorInfo, null, ptr), name, "descriptor layout");
                    descriptorLayout = ptr.get(0);
                }
                var layoutInfo = VkPipelineLayoutCreateInfo.calloc(stack).sType$Default();
                if (descriptorLayout != VK_NULL_HANDLE) {
                    layoutInfo.pSetLayouts(stack.longs(descriptorLayout));
                }
                check(vkCreatePipelineLayout(device, layoutInfo, null, ptr), name, "pipeline layout");
                pipelineLayout = ptr.get(0);

                var compute = VkComputePipelineCreateInfo.calloc(1, stack);
                compute.get(0).sType$Default().layout(pipelineLayout).basePipelineIndex(-1);
                compute.get(0).stage().sType$Default().stage(VK_SHADER_STAGE_COMPUTE_BIT).module(shader).pName(stack.UTF8("main"));
                check(vkCreateComputePipelines(device, VK_NULL_HANDLE, compute, null, ptr), name, "compute pipeline");
                pipeline = ptr.get(0);
                return new VulkanComputePipeline(frontend, layout, limits, encoder, device, descriptorLayout, pipelineLayout, pipeline);
            } finally {
                vkDestroyShaderModule(device, shader, null);
                if (pipeline == VK_NULL_HANDLE) {
                    vkDestroyPipelineLayout(device, pipelineLayout, null);
                    vkDestroyDescriptorSetLayout(device, descriptorLayout, null);
                }
            }
        }
    }

    private static long compileModule(VkDevice device, MemoryStack stack, Identifier name, String source, List<BindingType> layout) throws ShaderException {
        long compiler = shaderc_compiler_initialize();
        long options = shaderc_compile_options_initialize();
        long result = 0;
        try {
            if (compiler == 0 || options == 0) {
                throw new ShaderException("Unable to initialize shaderc for " + name);
            }
            shaderc_compile_options_set_target_env(options, shaderc_target_env_vulkan, shaderc_env_version_vulkan_1_2);
            result = shaderc_compile_into_spv(compiler, source, shaderc_compute_shader, name.toString(), "main", options);
            if (result == 0 || shaderc_result_get_compilation_status(result) != shaderc_compilation_status_success) {
                throw new ShaderException("Failed to compile " + name, result != 0 ? shaderc_result_get_error_message(result) : null);
            }
            var binary = shaderc_result_get_bytes(result);
            ComputeShaderReflection.validate(stack, binary, layout);
            var info = VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(binary);
            var ptr = stack.mallocLong(1);
            check(vkCreateShaderModule(device, info, null, ptr), name, "shader module");
            return ptr.get(0);
        } finally {
            if (result != 0) shaderc_result_release(result);
            if (options != 0) shaderc_compile_options_release(options);
            if (compiler != 0) shaderc_compiler_release(compiler);
        }
    }

    private static void check(int result, Identifier name, String operation) throws ShaderException {
        if (result != VK_SUCCESS) {
            throw new ShaderException("Failed to create Vulkan " + operation + " for " + name + ": VkResult " + result);
        }
    }

    private static int descriptorType(BindingType type) {
        return switch (type) {
            case UNIFORM_BUFFER -> VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER;
            case STORAGE_BUFFER -> VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
            case STORAGE_IMAGE -> VK_DESCRIPTOR_TYPE_STORAGE_IMAGE;
        };
    }

    @Override
    protected void execute(int x, int y, int z, @Nullable GpuBufferSlice indirect, List<? extends Binding> bindings) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var writes = VkWriteDescriptorSet.calloc(bindings.size(), stack);
            for (int i = 0; i < bindings.size(); i++) {
                var write = writes.get(i).sType$Default().dstBinding(i).descriptorCount(1).descriptorType(descriptorType(this.layout.get(i)));
                switch (bindings.get(i)) {
                    case Buffer buffer -> {
                        var slice = buffer.slice();
                        var info = VkDescriptorBufferInfo.calloc(1, stack);
                        info.get(0).buffer(((VulkanGpuBuffer) slice.buffer()).vkBuffer()).offset(slice.offset()).range(slice.length());
                        write.pBufferInfo(info);
                    }
                    case Image image -> {
                        var info = VkDescriptorImageInfo.calloc(1, stack);
                        info.get(0).imageLayout(VK_IMAGE_LAYOUT_GENERAL).imageView(((VulkanGpuTextureView) image.view()).vkImageView());
                        write.pImageInfo(info);
                    }
                }
            }
            VkCommandBuffer command = this.encoder.allocateAndBeginTransientCommandBuffer();
            VulkanCommandEncoder.memoryBarrier(command, stack);
            vkCmdBindPipeline(command, VK_PIPELINE_BIND_POINT_COMPUTE, this.pipeline);
            if (!bindings.isEmpty()) {
                vkCmdPushDescriptorSetKHR(command, VK_PIPELINE_BIND_POINT_COMPUTE, this.pipelineLayout, 0, writes);
            }
            if (indirect == null) {
                vkCmdDispatch(command, x, y, z);
            } else {
                vkCmdDispatchIndirect(command, ((VulkanGpuBuffer) indirect.buffer()).vkBuffer(), indirect.offset());
            }
            VulkanCommandEncoder.memoryBarrier(command, stack);
            int result = vkEndCommandBuffer(command);
            if (result != VK_SUCCESS) throw new IllegalStateException("Ending Vulkan compute commands failed: VkResult " + result);
            this.encoder.execute(command);
        }
    }

    @Override
    protected void destroy() {
        this.encoder.queueForDestroy(() -> {
            vkDestroyPipeline(this.device, this.pipeline, null);
            vkDestroyPipelineLayout(this.device, this.pipelineLayout, null);
            vkDestroyDescriptorSetLayout(this.device, this.descriptorLayout, null);
        });
    }
}
