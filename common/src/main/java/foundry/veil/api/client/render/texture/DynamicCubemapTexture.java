package foundry.veil.api.client.render.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import net.minecraft.core.Direction;

import static org.lwjgl.opengl.GL13C.GL_TEXTURE_CUBE_MAP_NEGATIVE_Z;
import static org.lwjgl.opengl.GL13C.GL_TEXTURE_CUBE_MAP_POSITIVE_X;

/**
 * Dynamic implementation of {@link CubemapTexture}. Must call {@link #init(int, int)} before it can be used.
 *
 * <p>Since Minecraft 26.3 every face of a cubemap shares a single square size. Uploading an image with a different
 * size re-creates the whole cubemap, discarding the contents of the other faces.</p>
 *
 * @author Ocelot
 */
public class DynamicCubemapTexture extends CubemapTexture {

    private int size;

    public DynamicCubemapTexture() {
        this.size = -1;
    }

    /**
     * Initializes each face to the same size empty texture.
     *
     * @param width  The width of each face
     * @param height The height of each face. Must be equal to the width
     */
    public void init(int width, int height) {
        RenderSystem.assertOnRenderThread();
        if (width != height) {
            throw new IllegalArgumentException("Cubemap faces must be square. Was " + width + "x" + height);
        }
        this.createTexture("Veil Dynamic Cubemap", GpuFormat.RGBA8_UNORM, width, 1);
        this.size = width;
    }

    /**
     * Uploads the same image to all faces of the cubemap.
     *
     * @param image The image to upload
     */
    public void upload(NativeImage image) {
        this.init(image.getWidth(), image.getHeight());
        for (int i = 0; i < 6; i++) {
            uploadFace(this.getTexture(), i, image, 0, 0, this.size);
        }
    }

    /**
     * Uploads the specified image to the specified face.
     *
     * @param face  The face to upload to
     * @param image The image to upload
     */
    public void upload(Direction face, NativeImage image) {
        this.upload(getGlFace(face), image);
    }

    /**
     * Uploads the specified image to the specified face.
     *
     * @param face  The OpenGL face enum to upload to. One of <code>GL_TEXTURE_CUBE_MAP_POSITIVE_X..GL_TEXTURE_CUBE_MAP_NEGATIVE_Z</code>
     * @param image The image to upload
     */
    public void upload(int face, NativeImage image) {
        RenderSystem.assertOnRenderThread();
        if (face < GL_TEXTURE_CUBE_MAP_POSITIVE_X || face > GL_TEXTURE_CUBE_MAP_NEGATIVE_Z) {
            throw new IllegalArgumentException("Invalid cubemap face: " + face);
        }
        if (!this.isCreated() || this.size != image.getWidth() || this.size != image.getHeight()) {
            this.init(image.getWidth(), image.getHeight());
        }
        uploadFace(this.getTexture(), face - GL_TEXTURE_CUBE_MAP_POSITIVE_X, image, 0, 0, this.size);
    }
}
