package foundry.veil.mixin.gpu;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.frontend.FrontendGpuDevice;
import foundry.veil.api.client.render.texture.ArrayTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FrontendGpuDevice.class)
public abstract class FrontendGpuDeviceMixin {
    @WrapOperation(method = "createTexture(Ljava/lang/String;ILcom/mojang/renderpearl/api/GpuFormat;IIII)Lcom/mojang/renderpearl/api/textures/GpuTexture;",
            at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/frontend/FrontendGpuDevice;verifyTextureCreationArgs(IIIII)V"))
    private void veil$allowTextureArrays(FrontendGpuDevice device, int usage, int width, int height, int layers, int mipLevels, Operation<Void> original) {
        if ((usage & ArrayTexture.ARRAY_USAGE) != 0) {
            if (layers < 1 || width < 1 || height < 1 || (usage & (GpuTexture.USAGE_CUBEMAP_COMPATIBLE | GpuTexture.USAGE_RENDER_ATTACHMENT)) != 0) {
                throw new IllegalArgumentException("Expected a nonempty sampled 2D array texture");
            }
            // Check the normal 2D dimensions and mip count; the backend still receives the true layer count.
            original.call(device, usage, width, height, 1, mipLevels);
        } else {
            original.call(device, usage, width, height, layers, mipLevels);
        }
    }
}
