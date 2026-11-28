package foundry.veil.mixin.pipeline.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import foundry.veil.ext.RenderTargetExtension;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Redirects vanilla getters AND the fields used directly by copyColorFrom/copyDepthFrom/blitAndBlendToTexture.
 */
@Mixin(RenderTarget.class)
public abstract class PipelineRenderTargetMixin implements RenderTargetExtension {
    @Shadow
    public int width;
    @Shadow
    public int height;
    @Shadow
    protected @Nullable GpuTexture colorTexture;
    @Shadow
    protected @Nullable GpuTextureView colorTextureView;
    @Shadow
    protected @Nullable GpuTexture depthTexture;
    @Shadow
    protected @Nullable GpuTextureView depthTextureView;

    @Unique
    private @Nullable AdvancedFbo veil$wrapper;
    @Unique
    private int veil$width;
    @Unique
    private int veil$height;
    @Unique
    private @Nullable GpuTexture veil$color;
    @Unique
    private @Nullable GpuTextureView veil$colorView;
    @Unique
    private @Nullable GpuTexture veil$depth;
    @Unique
    private @Nullable GpuTextureView veil$depthView;

    @Override
    public @Nullable AdvancedFbo veil$getWrapper() {
        return this.veil$wrapper;
    }

    @Override
    public void veil$setWrapper(@Nullable AdvancedFbo fbo) {
        if (fbo == null) {
            if (this.veil$wrapper != null) {
                this.width = this.veil$width;
                this.height = this.veil$height;
                this.colorTexture = this.veil$color;
                this.colorTextureView = this.veil$colorView;
                this.depthTexture = this.veil$depth;
                this.depthTextureView = this.veil$depthView;
                this.veil$color = this.veil$depth = null;
                this.veil$colorView = this.veil$depthView = null;
            }
        } else {
            if (this.veil$wrapper == null) {
                this.veil$width = this.width;
                this.veil$height = this.height;
                this.veil$color = this.colorTexture;
                this.veil$colorView = this.colorTextureView;
                this.veil$depth = this.depthTexture;
                this.veil$depthView = this.depthTextureView;
            }
            this.width = fbo.getWidth();
            this.height = fbo.getHeight();
            this.colorTextureView = fbo.hasColorAttachment(0) ? fbo.getColorAttachment(0).getRenderView() : null;
            this.colorTexture = this.colorTextureView != null ? this.colorTextureView.texture() : null;
            this.depthTextureView = fbo.hasDepthAttachment() ? fbo.getDepthAttachment().getRenderView() : null;
            this.depthTexture = this.depthTextureView != null ? this.depthTextureView.texture() : null;
        }
        this.veil$wrapper = fbo;
    }

    @Inject(method = "hasDepth", at = @At("HEAD"), cancellable = true)
    private void veil$wrappedDepth(CallbackInfoReturnable<Boolean> cir) {
        if (this.veil$wrapper != null) cir.setReturnValue(this.depthTexture != null);
    }

    @Inject(method = "destroyBuffers", at = @At("HEAD"))
    private void veil$restoreOwnedBuffers(CallbackInfo ci) {
        // In particular, resize() must not destroy borrowed textures or keep a view on the old target.
        this.veil$setWrapper(null);
    }
}
