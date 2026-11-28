package foundry.veil.api.client.render.framebuffer;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.system.NativeResource;

/**
 * An attachment added to an {@link AdvancedFbo}.
 *
 * <p>Since Minecraft 26.3 has no framebuffer objects, an attachment is simply the {@link GpuTexture} that a render pass
 * can write into. The GL attachment point and format are kept so callers can still tell depth attachments and stencil
 * capable formats apart.</p>
 *
 * @author Ocelot
 */
public interface AdvancedFboAttachment extends NativeResource, Cloneable {

    /**
     * Creates the attachment and initializes it with the default properties.
     */
    void create();

    /**
     * Returns the OpenGL attachment point. One of: <br>
     * <table>
     *     <caption>All possible OpenGL attachment points</caption>
     *     <tr>
     *         <td>{@link GL30C#GL_COLOR_ATTACHMENT0 COLOR_ATTACHMENT0}</td>
     *         <td>{@link GL30C#GL_COLOR_ATTACHMENT1 COLOR_ATTACHMENT1}</td>
     *         <td>{@link GL30C#GL_COLOR_ATTACHMENT2 COLOR_ATTACHMENT2}</td>
     *         <td>{@link GL30C#GL_COLOR_ATTACHMENT3 COLOR_ATTACHMENT3}</td>
     *     </tr>
     *     <tr>
     *         <td>{@link GL30C#GL_DEPTH_ATTACHMENT DEPTH_ATTACHMENT}</td>
     *         <td>{@link GL30C#GL_STENCIL_ATTACHMENT STENCIL_ATTACHMENT}</td>
     *         <td>{@link GL30C#GL_DEPTH_STENCIL_ATTACHMENT DEPTH_STENCIL_ATTACHMENT}</td>
     *     </tr>
     * </table>
     *
     * @return OpenGL attachment point
     */
    int getAttachmentType();

    /**
     * @return The OpenGL internal format for this attachment
     */
    int getFormat();

    /**
     * @return Texture attachments return mipmaps and render attachments return samples.
     */
    int getLevels();

    /**
     * @return Whether this attachment can be read from
     */
    boolean canSample();

    /**
     * @return The custom name of this attachment or <code>null</code> to use <code>DiffuseSampler#</code>
     */
    @Nullable String getName();

    /**
     * @return The texture backing this attachment or <code>null</code> if it does not exist yet
     */
    @Nullable GpuTexture getTexture();

    /**
     * @return The texture view backing this attachment or <code>null</code> if it does not exist yet
     */
    @Nullable GpuTextureView getTextureView();

    /**
     * Single-mip attachment view; the sampling view may span the entire mip chain.
     */
    default @Nullable GpuTextureView getRenderView() {
        return this.getTextureView();
    }

    /**
     * @return The sampler used to read this attachment or <code>null</code> if it cannot be sampled
     */
    @Nullable GpuSampler getSampler();

    /**
     * @return A new identical attachment to this one
     */
    AdvancedFboAttachment clone();
}
