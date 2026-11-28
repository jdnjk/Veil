package foundry.veil.ext;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

@ApiStatus.Internal
public interface RenderTargetExtension {
    void veil$setWrapper(@Nullable AdvancedFbo fbo);

    @Nullable AdvancedFbo veil$getWrapper();

    default @Nullable GpuTextureView veil$getTexture(int index) {
        AdvancedFbo fbo = this.veil$getWrapper();
        return fbo != null && fbo.hasColorAttachment(index) ? fbo.getColorTextureView(index) : null;
    }
}
