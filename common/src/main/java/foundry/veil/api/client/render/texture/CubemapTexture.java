package foundry.veil.api.client.render.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import foundry.veil.ext.AbstractTextureExtension;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

import static org.lwjgl.opengl.GL13C.*;

/**
 * {@link AbstractTexture} implementation for using a cubemap texture.
 *
 * <p>Since Minecraft 26.3 cubemaps are regular RenderPearl {@link GpuTexture GpuTextures} created with
 * {@link GpuTexture#USAGE_CUBEMAP_COMPATIBLE} and 6 layers. Layer <code>i</code> is the face
 * <code>GL_TEXTURE_CUBE_MAP_POSITIVE_X + i</code>. All faces must be square and share the same size.</p>
 *
 * @author Ocelot
 */
public abstract class CubemapTexture extends AbstractTexture implements AbstractTextureExtension {

    private static final @GpuTexture.Usage int USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_CUBEMAP_COMPATIBLE;

    protected CubemapTexture() {
        this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
    }

    /**
     * Converts the {@link Direction} value to the correct GL cubemap enum.
     *
     * @param direction The direction to convert
     * @return The OpenGL enum
     */
    public static int getGlFace(Direction direction) {
        return switch (direction) {
            case DOWN -> GL_TEXTURE_CUBE_MAP_NEGATIVE_Y;
            case UP -> GL_TEXTURE_CUBE_MAP_POSITIVE_Y;
            case NORTH -> GL_TEXTURE_CUBE_MAP_NEGATIVE_Z;
            case SOUTH -> GL_TEXTURE_CUBE_MAP_POSITIVE_Z;
            case WEST -> GL_TEXTURE_CUBE_MAP_NEGATIVE_X;
            case EAST -> GL_TEXTURE_CUBE_MAP_POSITIVE_X;
        };
    }

    /**
     * Converts the {@link Direction} value to the cubemap layer used by RenderPearl.
     *
     * @param direction The direction to convert
     * @return The texture layer index of that face
     * @since 26.3
     */
    public static int getLayer(Direction direction) {
        return getGlFace(direction) - GL_TEXTURE_CUBE_MAP_POSITIVE_X;
    }

    /**
     * Creates a new cubemap texture.
     *
     * @param label     The debug label of the texture
     * @param format    The format of each face
     * @param size      The width and height of each face
     * @param mipLevels The number of mip levels to allocate
     * @return A new cubemap texture owned by the caller
     * @since 26.3
     */
    public static GpuTexture createCubemap(@Nullable String label, GpuFormat format, int size, int mipLevels) {
        RenderSystem.assertOnRenderThread();
        return RenderSystem.getDevice().createTexture(label, USAGE, format, size, size, 6, Math.max(1, mipLevels));
    }

    /**
     * Uploads a sub-region of the specified image into a single cubemap face.
     *
     * @param texture The cubemap texture to upload into
     * @param layer   The face layer to upload into
     * @param image   The source image
     * @param x       The x position in the source image
     * @param y       The y position in the source image
     * @param size    The size of the square region to copy
     * @since 26.3
     */
    public static void uploadFace(GpuTexture texture, int layer, NativeImage image, int x, int y, int size) {
        GpuDevice device = RenderSystem.getDevice();
        if (x == 0 && y == 0 && image.getWidth() == size && image.getHeight() == size) {
            device.createCommandEncoder().writeToTexture(texture, image, 0, layer, 0, 0);
            return;
        }

        try (NativeImage face = new NativeImage(image.format(), size, size, false)) {
            image.copyRect(face, x, y, 0, 0, size, size, false, false);
            device.createCommandEncoder().writeToTexture(texture, face, 0, layer, 0, 0);
        }
    }

    /**
     * Replaces the backing texture of this cubemap, closing the previous one.
     *
     * @param label     The debug label of the texture
     * @param format    The format of each face
     * @param size      The width and height of each face
     * @param mipLevels The number of mip levels to allocate
     */
    protected void createTexture(@Nullable String label, GpuFormat format, int size, int mipLevels) {
        this.releaseTextures();
        this.texture = createCubemap(label, format, size, mipLevels);
        this.textureView = RenderSystem.getDevice().createTextureView(this.texture);
    }

    /**
     * Sets the sampler used to read this cubemap.
     *
     * @param blur   Whether to use linear filtering
     * @param mipmap Whether to use the mipmap levels of this texture
     */
    public void setFilter(boolean blur, boolean mipmap) {
        RenderSystem.assertOnRenderThread();
        this.sampler = RenderSystem.getSamplerCache().getClampToEdge(blur ? FilterMode.LINEAR : FilterMode.NEAREST, mipmap);
    }

    /**
     * @return Whether the GPU texture for this cubemap has been created
     */
    public boolean isCreated() {
        return this.texture != null && !this.texture.isClosed();
    }

    @Override
    public int getTextureTarget() {
        return GL_TEXTURE_CUBE_MAP;
    }
}
