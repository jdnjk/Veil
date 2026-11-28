package foundry.veil.api.client.render.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import foundry.veil.api.client.render.framebuffer.FramebufferAttachmentDefinition;
import foundry.veil.ext.AbstractTextureExtension;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.jetbrains.annotations.Nullable;

import static org.lwjgl.opengl.GL11C.GL_RGBA;
import static org.lwjgl.opengl.GL11C.GL_RGBA8;

/** A native 2D array texture sampled with {@code sampler2DArray}. */
public abstract class ArrayTexture extends AbstractTexture implements AbstractTextureExtension {

    /** RenderPearl extension flag distinguishing 2D arrays from 2D textures even with one layer. */
    public static final int ARRAY_USAGE = 1 << 17;
    private static final @GpuTexture.Usage int USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING | ARRAY_USAGE;

    private int width;
    private int height;
    private int layers;

    protected ArrayTexture() {
        this.sampler = createSampler(false, false);
    }

    /**
     * Creates a native 2D array texture with the given mip and layer counts.
     *
     * @param label     The debug label of the texture
     * @param format    The format of the texture
     * @param mipLevels The number of mip levels to allocate
     * @param width     The width of each layer
     * @param height    The height of each layer
     * @param layers    The number of layers
     * @return A new texture owned by the caller
     * @since 26.3
     */
    public static GpuTexture createArrayTexture(@Nullable String label, GpuFormat format, int mipLevels, int width, int height, int layers) {
        RenderSystem.assertOnRenderThread();
        return RenderSystem.getDevice().createTexture(label, USAGE, format, width, height, layers, mipLevels);
    }

    /**
     * Creates the sampler used for array textures.
     *
     * @param blur   Whether to use linear filtering
     * @param mipmap Whether to use mipmaps
     * @return A cached sampler
     * @since 26.3
     */
    public static GpuSampler createSampler(boolean blur, boolean mipmap) {
        FilterMode filter = blur ? FilterMode.LINEAR : FilterMode.NEAREST;
        return RenderSystem.getSamplerCache().getSampler(AddressMode.REPEAT, AddressMode.REPEAT, filter, filter, mipmap);
    }

    /**
     * Allocates the texture storage.
     *
     * @param format      The format of the texture
     * @param mipmapLevel The maximum mipmap level, or a negative value for no mipmaps
     * @param width       The width of each layer
     * @param height      The height of each layer
     * @param layers      The number of layers
     * @since 26.3
     */
    protected void init(GpuFormat format, int mipmapLevel, int width, int height, int layers) {
        RenderSystem.assertOnRenderThread();
        this.releaseTextures();
        this.width = width;
        this.height = height;
        this.layers = layers;
        this.texture = createArrayTexture("Veil Array Texture", format, Math.max(0, mipmapLevel) + 1, width, height, layers);
        this.textureView = RenderSystem.getDevice().createTextureView(this.texture);
    }

    /**
     * Allocates the texture storage.
     *
     * @param format      The OpenGL internal format
     * @param mipmapLevel The maximum mipmap level, or a negative value for no mipmaps
     * @param width       The width of each layer
     * @param height      The height of each layer
     * @param depth       The number of layers
     * @deprecated Use {@link #init(GpuFormat, int, int, int, int)}
     */
    @Deprecated
    protected void init(int format, int mipmapLevel, int width, int height, int depth) {
        GpuFormat gpuFormat = format == GL_RGBA || format == GL_RGBA8 ? GpuFormat.RGBA8_UNORM : FramebufferAttachmentDefinition.Format.fromInternalFormat(format, false).getGpuFormat();
        this.init(gpuFormat, mipmapLevel, width, height, depth);
    }

    /**
     * Uploads the specified images into sequential layers, starting at layer 0.
     *
     * @param images The images to upload
     */
    protected void upload(NativeImage... images) {
        for (int i = 0; i < images.length; i++) {
            this.upload(i, images[i]);
        }
    }

    /**
     * Uploads the specified image into a single layer.
     *
     * @param layer The layer to upload into
     * @param image The image to upload
     * @since 26.3
     */
    public void upload(int layer, NativeImage image) {
        RenderSystem.assertOnRenderThread();
        if (image.getWidth() != this.width || image.getHeight() != this.height) {
            throw new IllegalArgumentException("Image dimensions don't match");
        }
        if (layer < 0 || layer >= this.layers) {
            throw new IndexOutOfBoundsException("Layer " + layer + " out of bounds for " + this.layers + " layers");
        }
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(this.getTexture(), image, 0, layer, 0, 0);
    }

    /**
     * Sets the sampler used to read this texture.
     *
     * @param blur   Whether to use linear filtering
     * @param mipmap Whether to use the mipmap levels of this texture
     */
    public void setFilter(boolean blur, boolean mipmap) {
        RenderSystem.assertOnRenderThread();
        this.sampler = createSampler(blur, mipmap);
    }

    /**
     * @return The width of each layer
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * @return The height of each layer
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * @return The number of layers
     */
    public int getLayers() {
        return this.layers;
    }
}
