package foundry.veil.api.client.render.framebuffer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.api.client.render.texture.TextureFilter;
import foundry.veil.impl.client.render.framebuffer.AdvancedFboImpl;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL30C;

import java.util.Objects;

/**
 * An attachment for an {@link AdvancedFboImpl} that represents a color texture buffer.
 *
 * @author Ocelot
 */
public class AdvancedFboTextureAttachment extends AbstractTexture implements AdvancedFboAttachment {

    private final int attachmentType;
    private final int format;
    private final int internalFormat;
    private final int width;
    private final int height;
    private final int mipmapLevels;
    private final TextureFilter filter;
    private final String name;
    private @Nullable GpuSampler ownedSampler;
    protected @Nullable GpuTextureView renderView;

    /**
     * Creates a new attachment that adds a texture.
     *
     * @param attachmentType The attachment point to put this on
     * @param internalFormat The internal format of the image data
     * @param format         The format of the image data when initializing
     * @param width          The width of the attachment
     * @param height         The height of the attachment
     * @param mipmapLevels   The number of mipmaps levels to have
     * @param filter         The filtering to apply when sampling this attachment
     * @param name           The custom name of this attachment for shader references
     */
    public AdvancedFboTextureAttachment(int attachmentType,
                                        int internalFormat,
                                        int format,
                                        int width,
                                        int height,
                                        int mipmapLevels,
                                        TextureFilter filter,
                                        @Nullable String name) {
        this.attachmentType = attachmentType;
        this.format = format;
        this.internalFormat = internalFormat;
        this.width = width;
        this.height = height;
        this.mipmapLevels = mipmapLevels;
        this.filter = filter;
        this.name = name;
    }

    private boolean isDepth() {
        return this.attachmentType == GL30C.GL_DEPTH_ATTACHMENT || this.attachmentType == GL30C.GL_DEPTH_STENCIL_ATTACHMENT || this.attachmentType == GL30C.GL_STENCIL_ATTACHMENT;
    }

    @Override
    public void create() {
        RenderSystem.assertOnRenderThread();
        if (this.texture != null) {
            return;
        }

        GpuFormat gpuFormat = FramebufferAttachmentDefinition.Format.fromInternalFormat(this.internalFormat, this.isDepth()).getGpuFormat();
        this.texture = RenderSystem.getDevice().createTexture(
                this.name,
                GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT,
                gpuFormat,
                this.width,
                this.height,
                1,
                Math.max(1, this.mipmapLevels));
        try {
            this.textureView = RenderSystem.getDevice().createTextureView(this.texture);
            this.renderView = this.mipmapLevels == 1 ? this.textureView : RenderSystem.getDevice().createTextureView(this.texture, 0, 1);
            this.sampler = this.ownedSampler = this.filter.createSampler();
        } catch (RuntimeException | Error e) {
            this.close();
            throw e;
        }
    }

    @Override
    public AdvancedFboTextureAttachment clone() {
        return new AdvancedFboTextureAttachment(this.attachmentType, this.internalFormat, this.format, this.width, this.height, this.mipmapLevels, this.filter, this.name);
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || this.getClass() != o.getClass()) {
            return false;
        }

        AdvancedFboTextureAttachment that = (AdvancedFboTextureAttachment) o;
        return this.attachmentType == that.attachmentType && this.internalFormat == that.internalFormat && this.width == that.width && this.height == that.height && this.mipmapLevels == that.mipmapLevels && this.filter.equals(that.filter) && Objects.equals(this.name, that.name);
    }

    @Override
    public int hashCode() {
        int result = this.attachmentType;
        result = 31 * result + this.internalFormat;
        result = 31 * result + this.width;
        result = 31 * result + this.height;
        result = 31 * result + this.mipmapLevels;
        result = 31 * result + this.filter.hashCode();
        result = 31 * result + Objects.hashCode(this.name);
        return result;
    }

    @Override
    public int getAttachmentType() {
        return this.attachmentType;
    }

    @Override
    public int getFormat() {
        return this.internalFormat;
    }

    /**
     * @return The internal format of this attachment as a RenderPearl format
     */
    public GpuFormat getGpuFormat() {
        return FramebufferAttachmentDefinition.Format.fromInternalFormat(this.internalFormat, this.isDepth()).getGpuFormat();
    }

    public int getWidth() {
        return this.width;
    }

    public int getHeight() {
        return this.height;
    }

    @Override
    public int getLevels() {
        return this.mipmapLevels;
    }

    public TextureFilter getFilter() {
        return this.filter;
    }

    @Override
    public boolean canSample() {
        return true;
    }

    @Override
    public @Nullable String getName() {
        return this.name;
    }

    /**
     * @return The sampler to use when reading this attachment
     */
    @Override
    public GpuSampler getSampler() {
        return this.sampler;
    }

    /**
     * @return The texture view to render into or sample from
     */
    @Override
    public @Nullable GpuTextureView getTextureView() {
        return this.textureView;
    }

    /**
     * @return The texture to render into, or <code>null</code> if this attachment has not been created yet
     */
    @Override
    public @Nullable GpuTexture getTexture() {
        return this.texture;
    }

    @Override
    public void free() {
        this.close();
    }

    @Override
    public @Nullable GpuTextureView getRenderView() {
        return this.renderView;
    }

    @Override
    public void close() {
        if (this.ownedSampler != null) {
            this.ownedSampler.close();
            this.ownedSampler = null;
        }
        if (this.renderView != null && this.renderView != this.textureView) this.renderView.close();
        this.renderView = null;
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
