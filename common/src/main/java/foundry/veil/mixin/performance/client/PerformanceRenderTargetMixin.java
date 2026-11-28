package foundry.veil.mixin.performance.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import foundry.veil.ext.PerformanceRenderTargetExtension;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(RenderTarget.class)
public abstract class PerformanceRenderTargetMixin implements PerformanceRenderTargetExtension {

    @Shadow
    public abstract GpuTexture getColorTexture();

    @Override
    public void veil$clearColorBuffer(boolean clearError) {
        RenderSystem.assertOnRenderThread();
        GpuTexture color = this.getColorTexture();
        if (color != null) RenderSystem.getDevice().createCommandEncoder().clearColorTexture(color, new Vector4f());
    }
}
