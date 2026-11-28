package foundry.veil.impl.client.render.framebuffer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.api.client.render.framebuffer.AdvancedFboTextureAttachment;
import foundry.veil.api.client.render.framebuffer.FramebufferAttachmentDefinition;
import foundry.veil.api.client.render.texture.TextureFilter;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import static org.lwjgl.opengl.GL30C.*;

/**
 * A non-owning attachment. Neither replacing nor closing it closes the caller's texture or view.
 */
@ApiStatus.Internal
public class AdvancedFboMutableTextureAttachment extends AdvancedFboTextureAttachment {

    private boolean created;
    private @Nullable GpuTextureView wrapped;

    public AdvancedFboMutableTextureAttachment(int attachmentType, @Nullable GpuTextureView view, int layer, @Nullable String name) {
        super(attachmentType, 0, 0, 0, 0, 1, TextureFilter.CLAMP, name);
        this.setTexture(view, layer);
        this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
    }

    @Override
    public void create() {
        this.created = true;
        this.setTexture(this.wrapped, -1);
    }

    @Override
    public AdvancedFboMutableTextureAttachment clone() {
        return new AdvancedFboMutableTextureAttachment(this.getAttachmentType(), this.wrapped, -1, this.getName());
    }

    @Override
    public int getFormat() {
        return FramebufferAttachmentDefinition.Format.fromGpuFormat(this.getGpuFormat()).getInternalFormat();
    }

    @Override
    public GpuFormat getGpuFormat() {
        return java.util.Objects.requireNonNull(this.texture, "Detached texture").getFormat();
    }

    @Override
    public int getWidth() {
        return this.textureView != null ? this.textureView.getWidth(0) : 0;
    }

    @Override
    public int getHeight() {
        return this.textureView != null ? this.textureView.getHeight(0) : 0;
    }

    @Override
    public void close() {
        if (this.renderView != null && this.renderView != this.textureView) this.renderView.close();
        this.created = false;
        this.renderView = null;
        this.textureView = null;
        this.texture = null;
    }

    public void setTexture(@Nullable GpuTextureView view, int layer) {
        if (layer < -1 || layer > 0 || (view != null && view.texture().getDepthOrLayers() != 1)) {
            throw new UnsupportedOperationException("RenderPearl does not expose array-layer attachment views");
        }
        if (view != null) {
            GpuFormat format = view.texture().getFormat();
            if (view.isClosed() || view.texture().isClosed() || (view.texture().usage() & GpuTexture.USAGE_RENDER_ATTACHMENT) == 0 ||
                    (this.getAttachmentType() == GL_COLOR_ATTACHMENT0 ? !format.hasColorAspect() : !format.hasDepthAspect()) ||
                    (this.getAttachmentType() == GL_DEPTH_STENCIL_ATTACHMENT && !format.hasStencilAspect())) {
                throw new IllegalArgumentException("Invalid texture view for attachment: " + format);
            }
        }
        if (this.wrapped == view && this.renderView != null) return;
        GpuTextureView renderView = !this.created ? null : view != null && view.mipLevels() > 1
                ? RenderSystem.getDevice().createTextureView(view.texture(), view.baseMipLevel(), 1) : view;
        if (this.renderView != null && this.renderView != this.textureView) this.renderView.close();
        this.wrapped = view;
        this.renderView = renderView;
        this.textureView = view;
        this.texture = view != null ? view.texture() : null;
    }

    @Override
    public boolean canSample() {
        return this.texture != null && (this.texture.usage() & GpuTexture.USAGE_TEXTURE_BINDING) != 0;
    }

    public @Nullable GpuTextureView getWrappedView() {
        return this.wrapped;
    }
}
