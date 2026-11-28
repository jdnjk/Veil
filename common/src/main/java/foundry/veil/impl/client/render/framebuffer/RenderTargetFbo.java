package foundry.veil.impl.client.render.framebuffer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.api.client.render.framebuffer.AdvancedFboAttachment;
import foundry.veil.api.client.render.framebuffer.AdvancedFboTextureAttachment;
import foundry.veil.api.client.render.framebuffer.FramebufferAttachmentDefinition;
import foundry.veil.api.client.render.texture.TextureFilter;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Supplier;

import static org.lwjgl.opengl.GL30C.*;

/**
 * A borrowed live view, not a snapshot of the texture IDs at wrap time.
 */
@ApiStatus.Internal
public final class RenderTargetFbo extends AdvancedFboImpl {
    private final Supplier<RenderTarget> target;

    public RenderTargetFbo(Supplier<RenderTarget> target) {
        super(0, 0, new AdvancedFboAttachment[]{new LiveAttachment(target, false)}, new LiveAttachment(target, true), null);
        this.target = target;
    }

    @Override
    public int getWidth() {
        return this.toRenderTarget().width;
    }

    @Override
    public int getHeight() {
        return this.toRenderTarget().height;
    }

    @Override
    public int getColorAttachments() {
        return this.toRenderTarget().getColorTextureView() != null ? 1 : 0;
    }

    @Override
    public boolean hasDepthAttachment() {
        return this.toRenderTarget().getDepthTextureView() != null;
    }

    @Override
    public RenderTarget toRenderTarget() {
        return Objects.requireNonNull(this.target.get(), "Render target is unavailable");
    }

    @Override
    public void create() {
        throw new UnsupportedOperationException("The render target owns its buffers");
    }

    private static final class LiveAttachment extends AdvancedFboTextureAttachment {
        private final Supplier<RenderTarget> target;
        private final boolean depth;

        LiveAttachment(Supplier<RenderTarget> target, boolean depth) {
            super(depth ? GL_DEPTH_ATTACHMENT : GL_COLOR_ATTACHMENT0, 0, 0, 0, 0, 1, TextureFilter.CLAMP, null);
            this.target = target;
            this.depth = depth;
            this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        }

        @Override
        public @Nullable GpuTextureView getTextureView() {
            return this.depth ? this.target.get().getDepthTextureView() : this.target.get().getColorTextureView();
        }

        @Override
        public @Nullable GpuTextureView getRenderView() {
            return this.getTextureView();
        }

        @Override
        public @Nullable GpuTexture getTexture() {
            var view = this.getTextureView();
            return view != null ? view.texture() : null;
        }

        @Override
        public GpuFormat getGpuFormat() {
            return Objects.requireNonNull(this.getTexture()).getFormat();
        }

        @Override
        public int getFormat() {
            return FramebufferAttachmentDefinition.Format.fromGpuFormat(this.getGpuFormat()).getInternalFormat();
        }

        @Override
        public int getWidth() {
            return this.target.get().width;
        }

        @Override
        public int getHeight() {
            return this.target.get().height;
        }

        @Override
        public void create() {
            throw new UnsupportedOperationException("The render target owns this attachment");
        }

        @Override
        public AdvancedFboTextureAttachment clone() {
            var format = FramebufferAttachmentDefinition.Format.fromGpuFormat(this.getGpuFormat());
            return new AdvancedFboTextureAttachment(this.getAttachmentType(), format.getInternalFormat(), format.getFormat(),
                    this.getWidth(), this.getHeight(), 1, TextureFilter.CLAMP, null);
        }
    }
}
