package foundry.veil.mixin.gpu;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPipeline;
import foundry.veil.impl.client.render.gpu.ExtendedGraphicsPipeline;
import foundry.veil.impl.client.render.gpu.ExtendedShaderModule;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkGraphicsPipelineCreateInfo;
import org.lwjgl.vulkan.VkPipelineTessellationStateCreateInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import static org.lwjgl.vulkan.VK10.VK_PRIMITIVE_TOPOLOGY_PATCH_LIST;
import static org.lwjgl.vulkan.VK10.VK_SHADER_STAGE_VERTEX_BIT;
import static org.lwjgl.vulkan.VK10.VK_SHADER_STAGE_FRAGMENT_BIT;

@Mixin(VulkanRenderPipeline.class)
public abstract class VulkanRenderPipelineMixin {
    @WrapOperation(method = "compile", at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/VkDescriptorSetLayoutCreateInfo;pBindings(Lorg/lwjgl/vulkan/VkDescriptorSetLayoutBinding$Buffer;)Lorg/lwjgl/vulkan/VkDescriptorSetLayoutCreateInfo;"))
    private static VkDescriptorSetLayoutCreateInfo veil$appendStorageBindings(VkDescriptorSetLayoutCreateInfo layout,
                                                                               VkDescriptorSetLayoutBinding.Buffer bindings,
                                                                               Operation<VkDescriptorSetLayoutCreateInfo> original,
                                                                               @Local(argsOnly = true) BackendRenderPipeline.CreateInfo info) {
        var storage = ExtendedGraphicsPipeline.storageSlots(info);
        if (storage.isEmpty()) return original.call(layout, bindings);
        var extended = VkDescriptorSetLayoutBinding.calloc(bindings.remaining() + storage.size(), MemoryStack.stackGet());
        extended.put(bindings.duplicate());
        for (var slot : storage) {
            extended.get().binding(slot.vkBinding()).descriptorType(slot.type().vkType()).descriptorCount(1).stageFlags(slot.stageFlags());
        }
        return original.call(layout, extended.flip());
    }

    @WrapOperation(method = "compile", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanConst;toVk(Lcom/mojang/renderpearl/api/pipeline/ShaderType;)I"))
    private static int veil$nativeStage(ShaderType type, Operation<Integer> original, @Local BackendRenderPipeline.CreateInfo.Shader shader) {
        return shader.module() instanceof ExtendedShaderModule extended ? extended.vkStage() : original.call(type);
    }

    @WrapOperation(method = "compile", at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/VkDescriptorSetLayoutBinding;stageFlags(I)Lorg/lwjgl/vulkan/VkDescriptorSetLayoutBinding;"))
    private static VkDescriptorSetLayoutBinding veil$descriptorStages(VkDescriptorSetLayoutBinding descriptor, int flags,
                                                                     Operation<VkDescriptorSetLayoutBinding> original,
                                                                     @Local(argsOnly = true) BackendRenderPipeline.CreateInfo info) {
        if (!info.shaders().isEmpty() && info.shaders().getFirst().module() instanceof ExtendedShaderModule) {
            flags = VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT;
            for (var shader : info.shaders()) flags |= ((ExtendedShaderModule) shader.module()).vkStage();
        }
        return original.call(descriptor, flags);
    }

    @WrapOperation(method = "compile", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanConst;toVk(Lcom/mojang/renderpearl/api/pipeline/PrimitiveTopology;)I"))
    private static int veil$patchTopology(PrimitiveTopology topology, Operation<Integer> original,
                                         @Local(argsOnly = true) BackendRenderPipeline.CreateInfo info) {
        return ExtendedGraphicsPipeline.patchVertices(info) > 0 ? VK_PRIMITIVE_TOPOLOGY_PATCH_LIST : original.call(topology);
    }

    @WrapOperation(method = "compile", at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/VkGraphicsPipelineCreateInfo$Buffer;layout(J)Lorg/lwjgl/vulkan/VkGraphicsPipelineCreateInfo$Buffer;"))
    private static VkGraphicsPipelineCreateInfo.Buffer veil$tessellationState(VkGraphicsPipelineCreateInfo.Buffer pipeline, long layout,
                                                                            Operation<VkGraphicsPipelineCreateInfo.Buffer> original,
                                                                            @Local(argsOnly = true) BackendRenderPipeline.CreateInfo info) {
        int patchVertices = ExtendedGraphicsPipeline.patchVertices(info);
        if (patchVertices > 0) {
            pipeline.pTessellationState(VkPipelineTessellationStateCreateInfo.calloc(MemoryStack.stackGet()).sType$Default().patchControlPoints(patchVertices));
        }
        return original.call(pipeline, layout);
    }
}
