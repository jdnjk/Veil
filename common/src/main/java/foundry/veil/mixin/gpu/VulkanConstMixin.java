package foundry.veil.mixin.gpu;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import foundry.veil.api.client.render.gpu.ComputePipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import static org.lwjgl.vulkan.VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT;
import static org.lwjgl.vulkan.VK10.VK_IMAGE_USAGE_STORAGE_BIT;

@Mixin(VulkanConst.class)
public class VulkanConstMixin {
    @Inject(method = "bufferUsageToVk", at = @At("RETURN"), cancellable = true)
    private static void veil$storageBufferUsage(int usage, CallbackInfoReturnable<Integer> cir) {
        if ((usage & ComputePipeline.STORAGE_BUFFER_USAGE) != 0) {
            cir.setReturnValue(cir.getReturnValueI() | VK_BUFFER_USAGE_STORAGE_BUFFER_BIT);
        }
    }

    @Inject(method = "textureUsageToVk", at = @At("RETURN"), cancellable = true)
    private static void veil$storageImageUsage(int usage, GpuFormat format, CallbackInfoReturnable<Integer> cir) {
        if ((usage & ComputePipeline.STORAGE_IMAGE_USAGE) != 0) {
            cir.setReturnValue(cir.getReturnValueI() | VK_IMAGE_USAGE_STORAGE_BIT);
        }
    }
}
