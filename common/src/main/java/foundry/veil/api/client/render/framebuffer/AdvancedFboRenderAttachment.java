package foundry.veil.api.client.render.framebuffer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.impl.client.render.framebuffer.AdvancedFboImpl;
import org.apache.commons.lang3.Validate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL30C;

/**
 * An attachment for an {@link AdvancedFboImpl} that represents a render buffer.
 *
 * <p>RenderPearl has no render buffer objects, so this is backed by a texture that can only be rendered into. Unlike a
 * GL render buffer it can still be copied out of, which is all Veil uses render buffers for.</p>
 *
 * @author Ocelot
 */
public class AdvancedFboRenderAttachment implements AdvancedFboAttachment {

    private final int attachmentType;
    private final int attachmentFormat;
    private final int width;
    private final int height;
    private final int samples;

    private @Nullable GpuTexture texture;
    private @Nullable GpuTextureView textureView;

    /**
     * Creates a new attachment that adds a renderbuffer.
     *
     * @param attachmentType   The attachment point to put this on
     * @param attachmentFormat The format of the attachment data
     * @param width            The width of the attachment
     * @param height           The height of the attachment
     * @param samples          The number of samples to have. Only single-sample textures are supported in 26.3
     */
    public AdvancedFboRenderAttachment(int attachmentType, int attachmentFormat, int width, int height, int samples) {
        this.attachmentType = attachmentType;
        this.attachmentFormat = attachmentFormat;
        this.width = width;
        this.height = height;
        Validate.isTrue(samples == 1, "RenderPearl does not expose multisampled render attachments");
        this.samples = samples;
    }

    @Override
    public void create() {
        RenderSystem.assertOnRenderThread();
        if (this.texture != null) {
            return;
        }

        boolean depth = this.attachmentType == GL30C.GL_DEPTH_ATTACHMENT || this.attachmentType == GL30C.GL_DEPTH_STENCIL_ATTACHMENT || this.attachmentType == GL30C.GL_STENCIL_ATTACHMENT;
        GpuFormat gpuFormat = FramebufferAttachmentDefinition.Format.fromInternalFormat(this.attachmentFormat, depth).getGpuFormat();
        this.texture = RenderSystem.getDevice().createTexture(
                (String) null,
                GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_RENDER_ATTACHMENT,
                gpuFormat,
                this.width,
                this.height,
                1,
                1);
        try {
            this.textureView = RenderSystem.getDevice().createTextureView(this.texture);
        } catch (RuntimeException | Error e) {
            this.free();
            throw e;
        }
    }

    @Override
    public int getAttachmentType() {
        return this.attachmentType;
    }

    @Override
    public int getFormat() {
        return this.attachmentFormat;
    }

    @Override
    public int getLevels() {
        return this.samples;
    }

    @Override
    public boolean canSample() {
        return false;
    }

    @Override
    public @Nullable String getName() {
        return null;
    }

    @Override
    public @Nullable GpuTexture getTexture() {
        return this.texture;
    }

    @Override
    public @Nullable GpuTextureView getTextureView() {
        return this.textureView;
    }

    @Override
    public @Nullable GpuSampler getSampler() {
        return null;
    }

    @Override
    public @NotNull AdvancedFboAttachment clone() {
        return new AdvancedFboRenderAttachment(this.attachmentType, this.attachmentFormat, this.width, this.height, this.samples);
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || this.getClass() != o.getClass()) {
            return false;
        }

        AdvancedFboRenderAttachment that = (AdvancedFboRenderAttachment) o;
        return this.attachmentType == that.attachmentType && this.attachmentFormat == that.attachmentFormat && this.width == that.width && this.height == that.height && this.samples == that.samples;
    }

    @Override
    public int hashCode() {
        int result = this.attachmentType;
        result = 31 * result + this.attachmentFormat;
        result = 31 * result + this.width;
        result = 31 * result + this.height;
        result = 31 * result + this.samples;
        return result;
    }

    @Override
    public void free() {
        if (this.textureView != null) {
            this.textureView.close();
            this.textureView = null;
        }
        if (this.texture != null) {
            this.texture.close();
            this.texture = null;
        }
    }
}
