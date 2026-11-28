package foundry.veil.mixin.gpu;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import foundry.veil.api.client.render.texture.ArrayTexture;
import org.lwjgl.vulkan.VkImageSubresourceRange;
import org.lwjgl.vulkan.VkImageViewCreateInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import static org.lwjgl.vulkan.VK10.VK_IMAGE_VIEW_TYPE_2D_ARRAY;

@Mixin(VulkanGpuTextureView.class)
public abstract class VulkanGpuTextureViewMixin {
    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/VkImageViewCreateInfo;viewType(I)Lorg/lwjgl/vulkan/VkImageViewCreateInfo;"))
    private VkImageViewCreateInfo veil$arrayViewType(VkImageViewCreateInfo info, int type, Operation<VkImageViewCreateInfo> original,
                                                     @Local(argsOnly = true) VulkanGpuTexture texture) {
        return original.call(info, (texture.usage() & ArrayTexture.ARRAY_USAGE) != 0 ? VK_IMAGE_VIEW_TYPE_2D_ARRAY : type);
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/VkImageSubresourceRange;layerCount(I)Lorg/lwjgl/vulkan/VkImageSubresourceRange;"))
    private VkImageSubresourceRange veil$arrayLayerRange(VkImageSubresourceRange range, int layers, Operation<VkImageSubresourceRange> original,
                                                         @Local(argsOnly = true) VulkanGpuTexture texture) {
        return original.call(range, (texture.usage() & ArrayTexture.ARRAY_USAGE) != 0 ? texture.getDepthOrLayers() : layers);
    }
}
