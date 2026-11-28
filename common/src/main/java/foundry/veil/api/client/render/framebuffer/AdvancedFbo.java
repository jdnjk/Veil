package foundry.veil.api.client.render.framebuffer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.api.client.render.texture.TextureFilter;
import foundry.veil.impl.client.render.framebuffer.AdvancedFboImpl;
import foundry.veil.impl.client.render.framebuffer.AdvancedFboMutableTextureAttachment;
import org.apache.commons.lang3.Validate;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4fc;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.system.NativeResource;

import java.util.LinkedList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

import static org.lwjgl.opengl.GL11C.GL_DEPTH_COMPONENT;
import static org.lwjgl.opengl.GL30C.*;

/**
 * <p>A framebuffer that has more capabilities than the vanilla Minecraft {@link RenderTarget}.</p>
 * <p>In order to resize, {@link #free()} must be called and a new framebuffer should be created.
 * Multiple color buffers of different types and depth attachments can be added.</p>
 * <p>Fragment outputs initially map to every color attachment in order. {@link #getDrawBuffers()}
 * returns the current mapping; {@link #resetDrawBuffers()} restores the default.</p>
 *
 * @author Ocelot
 * @see Builder
 */
public interface AdvancedFbo extends NativeResource {

    /**
     * Creates the framebuffer and all attachments.
     */
    void create();

    /**
     * Clears the buffers in this framebuffer.
     */
    default void clear() {
        this.clear(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, this.getClearMask(), this.getDrawBuffers());
    }

    /**
     * Clears the specified buffers.
     *
     * @param clearMask The buffers to clear
     */
    default void clear(int clearMask) {
        this.clear(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, clearMask, this.getDrawBuffers());
    }

    /**
     * Clears the specified buffers.
     *
     * @param clearMask    The buffers to clear
     * @param clearBuffers The color buffers to clear
     */
    default void clear(int clearMask, int... clearBuffers) {
        this.clear(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, clearMask, clearBuffers);
    }

    /**
     * Clears the specified buffers.
     *
     * @param red       The red clear value
     * @param green     The green clear value
     * @param blue      The blue clear value
     * @param alpha     The alpha clear value
     * @param clearMask The buffers to clear
     */
    default void clear(float red, float green, float blue, float alpha, int clearMask) {
        this.clear(red, green, blue, alpha, 0.0F, clearMask, this.getDrawBuffers());
    }

    /**
     * Clears the specified buffers.
     *
     * @param red          The red clear value
     * @param green        The green clear value
     * @param blue         The blue clear value
     * @param alpha        The alpha clear value
     * @param clearMask    The buffers to clear
     * @param clearBuffers The color buffers to clear
     */
    default void clear(float red, float green, float blue, float alpha, int clearMask, int... clearBuffers) {
        this.clear(red, green, blue, alpha, 0.0F, clearMask, clearBuffers);
    }

    /**
     * Clears the specified buffers.
     *
     * @param red       The red clear value
     * @param green     The green clear value
     * @param blue      The blue clear value
     * @param alpha     The alpha clear value
     * @param depth     The depth to clear the framebuffer with
     * @param clearMask The buffers to clear
     * @since 1.3.0
     */
    default void clear(float red, float green, float blue, float alpha, float depth, int clearMask) {
        this.clear(red, green, blue, alpha, depth, clearMask, this.getDrawBuffers());
    }

    /**
     * Clears the specified buffers.
     *
     * @param red          The red clear value
     * @param green        The green clear value
     * @param blue         The blue clear value
     * @param alpha        The alpha clear value
     * @param depth        The depth to clear the framebuffer with
     * @param clearMask    The buffers to clear
     * @param clearBuffers The color buffers to clear
     * @since 1.3.0
     */
    void clear(float red, float green, float blue, float alpha, float depth, int clearMask, int... clearBuffers);

    /**
     * Resets the draw buffers to enable all buffers.
     */
    void resetDrawBuffers();

    /**
     * Sets the buffers to draw to.
     *
     * @param buffers The attachment selectors in fragment output order (GL_COLOR_ATTACHMENT0 + index, or GL_NONE)
     */
    void drawBuffers(int... buffers);

    /**
     * Binds this framebuffer for read and draw requests.
     *
     * @param setViewport Legacy parameter; 26.3 sets viewport bounds when opening the render pass
     */
    default void bind(boolean setViewport) {
        this.bindRead();
        this.bindDraw(setViewport);
    }

    /**
     * Binds this framebuffer for read requests.
     */
    default void bindRead() {
        FramebufferStack.setRead(this);
    }

    /**
     * Binds this framebuffer for draw requests.
     *
     * @param setViewport Legacy parameter; 26.3 sets viewport bounds when opening the render pass
     */
    default void bindDraw(boolean setViewport) {
        FramebufferStack.setDraw(this);
    }

    /**
     * @return The main framebuffer
     */
    static AdvancedFbo getMainFramebuffer() {
        return AdvancedFboImpl.MAIN_WRAPPER.get();
    }

    /**
     * Binds the main Minecraft framebuffer for writing and reading.
     */
    static void unbind() {
        unbindRead();
        unbindDraw();
    }

    /**
     * Binds the main Minecraft framebuffer for reading.
     */
    static void unbindRead() {
        FramebufferStack.setRead(null);
    }

    /**
     * Binds the main Minecraft framebuffer for drawing.
     */
    static void unbindDraw() {
        FramebufferStack.setDraw(null);
    }

    /**
     * Creates a render pass that draws into this framebuffer without clearing anything.
     *
     * @param label The debug label of the pass
     * @return A new render pass writing to every attachment selected by {@link #getDrawBuffers()}
     */
    default RenderPass createRenderPass(String label) {
        return this.createRenderPass(label, null, null);
    }

    /**
     * Creates a render pass that draws into this framebuffer.
     *
     * @param label      The debug label of the pass
     * @param clearColor The color to clear the color attachments with or <code>null</code> to keep their contents
     * @param clearDepth The depth to clear the depth attachment with or <code>null</code> to keep its contents
     * @return A new render pass writing to every attachment selected by {@link #getDrawBuffers()}
     */
    default RenderPass createRenderPass(String label, @Nullable Vector4fc clearColor, @Nullable Double clearDepth) {
        RenderSystem.assertOnRenderThread();

        RenderPassDescriptor.Builder builder = RenderPassDescriptor.builder(() -> label);
        // Slot N in the descriptor is fragment output location N. Do not sort or compact it.
        var views = this.drawViews();
        if (!views.isEmpty() && views.getFirst() == null) {
            throw new IllegalStateException("RenderPearl 26.3 requires color slot zero to be populated (or no color slots for a depth-only pass)");
        }
        for (GpuTextureView view : views) {
            if (view == null) {
                builder.withUnusedColorAttachment();
            } else {
                builder.withColorAttachment(view, Optional.ofNullable(clearColor));
            }
        }

        GpuTextureView depth = this.hasDepthAttachment() ? this.getDepthAttachment().getRenderView() : null;
        if (depth != null) {
            builder.withDepthAttachment(depth, clearDepth != null ? OptionalDouble.of(clearDepth) : OptionalDouble.empty());
        }

        builder.withRenderArea(new RenderPass.RenderArea(0, 0, this.getWidth(), this.getHeight()));
        return RenderSystem.getDevice().createCommandEncoder().createRenderPass(builder.build());
    }

    private List<GpuTextureView> drawViews() {
        return java.util.Arrays.stream(this.getDrawBuffers()).mapToObj(buffer -> buffer == GL_NONE ? null : this.getColorAttachment(buffer - GL_COLOR_ATTACHMENT0).getRenderView()).toList();
    }

    /**
     * Pipeline color formats in fragment output order, including null slots for unused outputs.
     */
    default List<GpuFormat> getColorFormats() {
        return this.drawViews().stream().map(view -> view != null ? view.texture().getFormat() : null).toList();
    }

    /**
     * Retrieves the texture view for the specified color attachment.
     *
     * @param attachment The attachment to get
     * @return The view to draw into or sample from, or <code>null</code> if the attachment is not a texture
     */
    @Contract(pure = true)
    @Nullable GpuTextureView getColorTextureView(int attachment);

    /**
     * Retrieves the texture for the specified color attachment.
     *
     * @param attachment The attachment to get
     * @return The texture or <code>null</code> if the attachment has not been created
     */
    @Contract(pure = true)
    @Nullable GpuTexture getColorTexture(int attachment);

    /**
     * @return The texture view of the depth attachment or <code>null</code> if there is none
     */
    @Contract(pure = true)
    @Nullable GpuTextureView getDepthTextureView();

    /**
     * @return The depth texture or <code>null</code> if there is none
     */
    @Contract(pure = true)
    @Nullable GpuTexture getDepthTexture();

    /**
     * Resolves this framebuffer to the provided advanced framebuffer as the target.
     *
     * @param target The target framebuffer to copy data into
     */
    default void resolveToAdvancedFbo(AdvancedFbo target) {
        this.resolveToAdvancedFbo(target,
                GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT,
                GL_NEAREST);
    }

    /**
     * Resolves this framebuffer to the provided advanced framebuffer as the target.
     *
     * @param target    The target framebuffer to copy data into
     * @param mask      The buffers to copy into the provided framebuffer
     * @param filtering The filter to use if this framebuffer and the provided framebuffer are different sizes
     */
    void resolveToAdvancedFbo(AdvancedFbo target, int mask, int filtering);

    /**
     * Resolves this framebuffer to the provided minecraft framebuffer as the target.
     *
     * @param target The target framebuffer to copy data into
     */
    default void resolveToRenderTarget(RenderTarget target) {
        this.resolveToRenderTarget(target,
                GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT,
                GL_NEAREST);
    }

    /**
     * Resolves this framebuffer to the provided minecraft framebuffer as the target.
     *
     * @param target    The target framebuffer to copy data into
     * @param mask      The buffers to copy into the provided framebuffer
     * @param filtering The filter to use if this framebuffer and the provided framebuffer are different sizes
     */
    void resolveToRenderTarget(RenderTarget target, int mask, int filtering);

    /**
     * Resolves this framebuffer to the window framebuffer as the target.
     */
    default void resolveToScreen() {
        this.resolveToAdvancedFbo(getMainFramebuffer(), GL_COLOR_BUFFER_BIT, GL_NEAREST);
    }

    /**
     * Resolves this framebuffer to the window framebuffer as the target.
     *
     * @param mask      The buffers to copy into the provided framebuffer
     * @param filtering The filter to use if this framebuffer and the provided framebuffer are different sizes
     */
    default void resolveToScreen(int mask, int filtering) {
        this.resolveToAdvancedFbo(getMainFramebuffer(), mask, filtering);
    }

    /**
     * @return The width of this framebuffer
     */
    @Contract(pure = true)
    int getWidth();

    /**
     * @return The height of this framebuffer
     */
    @Contract(pure = true)
    int getHeight();

    /**
     * @return The number of color attachments in this framebuffer
     */
    @Contract(pure = true)
    int getColorAttachments();

    /**
     * @return The mask used while clearing the buffer
     */
    @Contract(pure = true)
    int getClearMask();

    /**
     * @return The attachment selectors in current fragment output order
     */
    @Contract(pure = true)
    int[] getDrawBuffers();

    /**
     * Checks to see if the provided attachment has been added to this framebuffer.
     *
     * @param attachment The attachment to check
     * @return Whether there is a valid attachment in the specified slot
     */
    @Contract(pure = true)
    boolean hasColorAttachment(int attachment);

    /**
     * @return Whether there is a depth attachment added to this framebuffer
     */
    @Contract(pure = true)
    boolean hasDepthAttachment();

    /**
     * @return Whether a depth-stencil attachment is added to this framebuffer
     */
    boolean hasStencilAttachment();

    /**
     * Checks the attachments for the specified slot.
     * If the amount of attachments is unknown, use {@link #hasColorAttachment(int)} to verify before calling this.
     *
     * @param attachment The attachment to get
     * @return The attachment in the specified attachment slot
     * @throws IllegalArgumentException If there is no attachment in the specified attachment slot
     */
    @Contract(pure = true)
    AdvancedFboAttachment getColorAttachment(int attachment);

    /**
     * Checks to see if the provided attachment has been added to this framebuffer and is a texture attachment.
     *
     * @param attachment The attachment to check
     * @return Whether there is a valid attachment in the specified slot
     */
    @Contract(pure = true)
    default boolean isColorTextureAttachment(int attachment) {
        return this.hasColorAttachment(attachment) && this.getColorAttachment(attachment) instanceof AdvancedFboTextureAttachment;
    }

    /**
     * Checks to see if the provided attachment has been added to this framebuffer and is a mutable texture attachment.
     *
     * @param attachment The attachment to check
     * @return Whether there is a valid attachment in the specified slot
     */
    @Contract(pure = true)
    default boolean isMutableColorTextureAttachment(int attachment) {
        return this.hasColorAttachment(attachment) && this.getColorAttachment(attachment) instanceof AdvancedFboMutableTextureAttachment;
    }

    /**
     * Checks to see if the provided attachment has been added to this framebuffer and is a render attachment.
     *
     * @param attachment The attachment to check
     * @return Whether there is a valid attachment in the specified slot
     */
    @Contract(pure = true)
    default boolean isColorRenderAttachment(int attachment) {
        return this.hasColorAttachment(attachment) && this.getColorAttachment(attachment) instanceof AdvancedFboRenderAttachment;
    }

    /**
     * Retrieves the attachment for the specified slot.
     * If the attachment is not known to be an {@link AdvancedFboTextureAttachment},
     * use {@link #isColorTextureAttachment(int)} before calling this.
     *
     * @param attachment The attachment to get
     * @return The texture attachment in the specified attachment slot
     * @throws IllegalArgumentException If there is no attachment in the specified attachment
     *                                  slot, or it is not an {@link AdvancedFboTextureAttachment}
     */
    @Contract(pure = true)
    default AdvancedFboTextureAttachment getColorTextureAttachment(int attachment) {
        AdvancedFboAttachment advancedFboAttachment = this.getColorAttachment(attachment);
        Validate.isTrue(this.isColorTextureAttachment(attachment), "Color attachment " + attachment + " must be a texture attachment to get texture information.");
        return (AdvancedFboTextureAttachment) advancedFboAttachment;
    }

    /**
     * Updates the 2D texture attachment reference for the specified slot.
     * If the attachment is not known to be an {@link AdvancedFboMutableTextureAttachment},
     * use {@link #isMutableColorTextureAttachment(int)} before calling this.
     *
     * @param attachment The attachment to modify
     * @param view       The texture view to draw into
     * @throws IllegalArgumentException If there is no attachment in the specified attachment
     *                                  slot, or it is not an {@link AdvancedFboMutableTextureAttachment}
     */
    default void setColorAttachmentTexture(int attachment, @Nullable GpuTextureView view) {
        this.setColorAttachmentTexture(attachment, view, -1);
    }

    /**
     * <p>Updates the texture attachment reference for the specified slot.
     * if the attachment is not known to be an {@link AdvancedFboMutableTextureAttachment},
     * use {@link #isMutableColorTextureAttachment(int)} before calling this.</p>
     *
     * @param attachment The attachment to modify
     * @param view       The texture view to draw into
     * @param layer      The texture layer to attach. For cubemaps this is the attachment face
     * @throws IllegalArgumentException If there is no attachment in the specified attachment
     *                                  slot, or it is not an {@link AdvancedFboMutableTextureAttachment}
     */
    default void setColorAttachmentTexture(int attachment, @Nullable GpuTextureView view, int layer) {
        AdvancedFboAttachment advancedFboAttachment = this.getColorAttachment(attachment);
        Validate.isTrue(this.isMutableColorTextureAttachment(attachment), "Color attachment " + attachment + " must be a mutable texture attachment to modify texture information.");
        AdvancedFboMutableTextureAttachment mutableTextureAttachment = (AdvancedFboMutableTextureAttachment) advancedFboAttachment;
        mutableTextureAttachment.setTexture(view, layer);
    }

    /**
     * Retrieves the attachment for the specified slot.
     * If the attachment is not known to be an {@link AdvancedFboRenderAttachment},
     * use {@link #isColorRenderAttachment(int)} before calling this.
     *
     * @param attachment The attachment to get
     * @return The render attachment in the specified attachment slot
     * @throws IllegalArgumentException If there is no attachment in the specified attachment
     *                                  slot, or it is not an {@link AdvancedFboRenderAttachment}
     */
    @Contract(pure = true)
    default AdvancedFboRenderAttachment getColorRenderAttachment(int attachment) {
        AdvancedFboAttachment advancedFboAttachment = this.getColorAttachment(attachment);
        Validate.isTrue(this.isColorRenderAttachment(attachment), "Color attachment " + attachment + " must be a render attachment to get render information.");
        return (AdvancedFboRenderAttachment) advancedFboAttachment;
    }

    /**
     * @return The depth attachment of this framebuffer
     * @throws IllegalArgumentException If there is no depth attachment in this framebuffer
     */
    @Contract(pure = true)
    AdvancedFboAttachment getDepthAttachment();

    /**
     * @return Whether a depth texture attachment has been added to this framebuffer
     */
    @Contract(pure = true)
    default boolean isDepthTextureAttachment() {
        return this.hasDepthAttachment() && this.getDepthAttachment() instanceof AdvancedFboTextureAttachment;
    }

    /**
     * @return Whether a mutable depth texture attachment has been added to this framebuffer
     */
    @Contract(pure = true)
    default boolean isDepthMutableTextureAttachment() {
        return this.hasDepthAttachment() && this.getDepthAttachment() instanceof AdvancedFboMutableTextureAttachment;
    }

    /**
     * @return Whether a depth render attachment has been added to this framebuffer
     */
    @Contract(pure = true)
    default boolean isDepthRenderAttachment() {
        return this.hasDepthAttachment() && this.getDepthAttachment() instanceof AdvancedFboRenderAttachment;
    }

    /**
     * Retrieves a depth buffer texture attachment.
     * If the attachment is not known to be a {@link AdvancedFboTextureAttachment},
     * use {@link #isDepthTextureAttachment()} before calling this.
     *
     * @return The texture attachment in the specified attachment slot
     * @throws IllegalArgumentException If there is no depth attachment in this framebuffer,
     *                                  or it is not an {@link AdvancedFboTextureAttachment}
     */
    @Contract(pure = true)
    default AdvancedFboTextureAttachment getDepthTextureAttachment() {
        AdvancedFboAttachment advancedFboAttachment = this.getDepthAttachment();
        Validate.isTrue(this.isDepthTextureAttachment(), "Depth attachment must be a texture attachment to get texture information.");
        return (AdvancedFboTextureAttachment) advancedFboAttachment;
    }

    /**
     * Updates the 2D depth texture attachment reference for the specified slot.
     * If the attachment is not known to be an {@link AdvancedFboMutableTextureAttachment},
     * use {@link #isMutableColorTextureAttachment(int)} before calling this.
     *
     * @param view The texture view to draw into
     * @throws IllegalArgumentException If there is no attachment in the specified attachment
     *                                  slot, or it is not an {@link AdvancedFboMutableTextureAttachment}
     */
    default void setDepthAttachmentTexture(@Nullable GpuTextureView view) {
        this.setDepthAttachmentTexture(view, -1);
    }

    /**
     * <p>Updates the depth texture attachment reference for the specified slot.
     * If the attachment is not known to be an {@link AdvancedFboMutableTextureAttachment},
     * use {@link #isMutableColorTextureAttachment(int)} before calling this.</p>
     *
     * @param view  The texture view to draw into
     * @param layer The texture layer to attach. For cubemaps this is the attachment face
     * @throws IllegalArgumentException If there is no attachment in the specified attachment
     *                                  slot, or it is not an {@link AdvancedFboMutableTextureAttachment}
     */
    default void setDepthAttachmentTexture(@Nullable GpuTextureView view, int layer) {
        AdvancedFboAttachment advancedFboAttachment = this.getDepthAttachment();
        Validate.isTrue(this.isDepthMutableTextureAttachment(), "Depth attachment must be a mutable texture attachment to modify texture information.");
        AdvancedFboMutableTextureAttachment mutableTextureAttachment = (AdvancedFboMutableTextureAttachment) advancedFboAttachment;
        mutableTextureAttachment.setTexture(view, layer);
    }

    /**
     * Retrieves a depth buffer render attachment.
     * If the attachment is not known to be a {@link AdvancedFboRenderAttachment},
     * use {@link #isDepthRenderAttachment()} before calling this.
     *
     * @return The render attachment in the specified attachment slot
     * @throws IllegalArgumentException If there is no depth attachment in this framebuffer,
     *                                  or it is not an {@link AdvancedFboRenderAttachment}
     */
    @Contract(pure = true)
    default AdvancedFboRenderAttachment getDepthRenderAttachment() {
        AdvancedFboAttachment advancedFboAttachment = this.getDepthAttachment();
        Validate.isTrue(this.isDepthRenderAttachment(), "Depth attachment must be a render attachment to get render information.");
        return (AdvancedFboRenderAttachment) advancedFboAttachment;
    }

    /**
     * @return The debug label of this framebuffer in a graphics debugger
     */
    @Nullable
    @Contract(pure = true)
    String getDebugLabel();

    /**
     * @return A {@link RenderTarget} that uses this advanced fbo as the target
     */
    RenderTarget toRenderTarget();

    /**
     * Creates a new {@link AdvancedFbo} with the provided width and height.
     *
     * @param width  The width of the canvas
     * @param height The height of the canvas
     * @return A builder to construct a new FBO
     */
    static Builder withSize(int width, int height) {
        return new Builder(width, height);
    }

    /**
     * Creates a copy of the provided {@link AdvancedFbo}.
     *
     * @param parent The parent to copy attachments from
     * @return A builder to construct a new FBO
     */
    static Builder copy(AdvancedFbo parent) {
        return new Builder(parent.getWidth(), parent.getHeight()).addAttachments(parent);
    }

    /**
     * Creates a copy of the provided {@link RenderTarget}.
     *
     * @param parent The parent to copy attachments from
     * @return A builder to construct a new FBO
     */
    static Builder copy(RenderTarget parent) {
        return AdvancedFboImpl.copy(parent);
    }

    /**
     * A builder used to attach buffers to an {@link AdvancedFbo}.
     *
     * @author Ocelot
     * @see AdvancedFbo
     * @since 2.4.0
     */
    class Builder {

        private final int width;
        private final int height;
        private final List<AdvancedFboAttachment> colorAttachments;
        private AdvancedFboAttachment depthAttachment;
        private String debugLabel;

        private int levels;
        private int format;
        private int internalFormat;

        private boolean blur;
        private boolean mipmap;
        private float anisotropy;
        private TextureFilter.CompareFunction compareFunction;
        private TextureFilter.Wrap wrapS;
        private TextureFilter.Wrap wrapT;
        private int borderColor;

        private String name;

        /**
         * Creates a new builder of the specified size.
         *
         * @param width  The width of the framebuffer
         * @param height The height of the framebuffer
         */
        public Builder(int width, int height) {
            this.width = width;
            this.height = height;
            this.colorAttachments = new LinkedList<>();
            this.depthAttachment = null;
            this.debugLabel = null;
            this.reset();
        }

        private void setDefaultFormat(FramebufferAttachmentDefinition.Format format) {
            if (this.format == 0 && this.internalFormat == 0) {
                this.setFormat(format);
            }
        }

        private void reset() {
            this.levels = 1;
            this.format = 0;
            this.internalFormat = 0;

            this.blur = false;
            this.mipmap = false;
            this.anisotropy = 1.0F;
            this.compareFunction = null;
            this.wrapS = TextureFilter.Wrap.CLAMP_TO_EDGE;
            this.wrapT = TextureFilter.Wrap.CLAMP_TO_EDGE;
            this.borderColor = 0xFF000000;

            this.name = null;
        }

        private void validateColorSize() {
            Validate.inclusiveBetween(0, RenderSystem.getDevice().getDeviceInfo().limits().maxColorAttachments(), this.colorAttachments.size());
        }

        private void validateSamples() {
            int samples = -1;
            for (AdvancedFboAttachment attachment : this.colorAttachments) {
                if (!(attachment instanceof AdvancedFboRenderAttachment)) {
                    continue;
                }
                if (samples == -1) {
                    samples = attachment.getLevels();
                    continue;
                }
                if (attachment.getLevels() != samples) {
                    throw new IllegalArgumentException("Framebuffer attachments need to have the same number of samples to be complete.");
                }
            }
            if (samples != -1 && this.depthAttachment instanceof AdvancedFboRenderAttachment && this.depthAttachment.getLevels() != samples) {
                throw new IllegalArgumentException("Framebuffer attachments need to have the same number of samples to be complete.");
            }
        }

        private TextureFilter.EdgeType getEdgeType() {
            if (this.format == GL_RED_INTEGER ||
                    this.format == GL_RG_INTEGER ||
                    this.format == GL_RGB_INTEGER ||
                    this.format == GL_RGBA_INTEGER) {
                return TextureFilter.EdgeType.INT;
            }
            if (this.format == GL_DEPTH_STENCIL) {
                return TextureFilter.EdgeType.UINT;
            }
            return TextureFilter.EdgeType.FLOAT;
        }

        /**
         * Adds copies of the buffers inside the specified fbo.
         *
         * @param parent The parent to add the attachments for
         */
        public Builder addAttachments(AdvancedFbo parent) {
            for (int i = 0; i < parent.getColorAttachments(); i++) {
                this.colorAttachments.add(parent.getColorAttachment(i).clone());
            }
            this.validateColorSize();
            if (parent.hasDepthAttachment()) {
                Validate.isTrue(this.depthAttachment == null, "Only one depth attachment can be applied to an FBO.");
                this.depthAttachment = parent.getDepthAttachment().clone();
            }
            return this;
        }

        /**
         * Adds copies of the buffers inside the specified fbo.
         *
         * @param parent The parent to add the attachments for
         */
        public Builder addAttachments(RenderTarget parent) {
            this.reset();
            if (parent.getColorTexture() != null) {
                this.setFormat(FramebufferAttachmentDefinition.Format.fromGpuFormat(parent.getColorTexture().getFormat())).addColorTextureBuffer(parent.width, parent.height);
            }
            if (parent.getDepthTexture() != null) {
                Validate.isTrue(this.depthAttachment == null, "Only one depth attachment can be applied to an FBO.");
                this.setFormat(FramebufferAttachmentDefinition.Format.fromGpuFormat(parent.getDepthTexture().getFormat())).setDepthTextureBuffer(parent.width, parent.height);
            }
            return this;
        }

        /**
         * Sets the number of samples to use for render buffer and texture attachments.
         * <code>1</code> is the default for single sample buffers.
         *
         * @param levels The samples to have
         */
        public Builder setLevels(int levels) {
            this.levels = levels;
            return this;
        }

        /**
         * Sets the format to use for texture attachments.
         *
         * @param format The new format to use
         */
        public Builder setFormat(FramebufferAttachmentDefinition.Format format) {
            return this.setFormat(format.getFormat(), format.getInternalFormat());
        }

        /**
         * Sets the format to use for texture attachments. {@link GL11C#GL_RGBA} is the default.
         *
         * @param format         The new format to use
         * @param internalFormat The new internal format to use
         */
        public Builder setFormat(int format, int internalFormat) {
            this.format = format;
            this.internalFormat = internalFormat;
            return this;
        }

        /**
         * Sets the sampling mode for textures.
         *
         * @param blur   Whether linear filtering should be used
         * @param mipmap Whether the framebuffer has any mipmaps that should be respected
         */
        public Builder setFilter(boolean blur, boolean mipmap) {
            this.blur = blur;
            this.mipmap = mipmap;
            return this;
        }

        /**
         * Sets the anisotropic filtering value. Set to {@link Float#MAX_VALUE} to set to the platform maximum.
         *
         * @param anisotropy The value to use. Any value >1 is considered to be enabled
         */
        public Builder setAnisotropy(float anisotropy) {
            this.anisotropy = anisotropy;
            return this;
        }

        /**
         * Sets the compare function to use. Only valid for depth textures.
         *
         * @param compareFunction The compare function to use
         */
        public Builder setCompareFunction(@Nullable TextureFilter.CompareFunction compareFunction) {
            this.compareFunction = compareFunction;
            return this;
        }

        /**
         * Sets the clamping for the X axis on the texture.
         *
         * @param wrapS The wrap mode
         */
        public Builder setWrapS(TextureFilter.Wrap wrapS) {
            this.wrapS = wrapS;
            return this;
        }

        /**
         * Sets the clamping for the X axis on the texture.
         *
         * @param wrapS The wrap mode
         */
        public Builder setWrapS(int wrapS) {
            this.wrapS = TextureFilter.Wrap.BY_GL_ID.getOrDefault(wrapS, TextureFilter.Wrap.CLAMP_TO_EDGE);
            return this;
        }

        /**
         * Sets the clamping for the Y axis on the texture.
         *
         * @param wrapT The wrap mode
         */
        public Builder setWrapT(TextureFilter.Wrap wrapT) {
            this.wrapT = wrapT;
            return this;
        }

        /**
         * Sets the clamping for the Y axis on the texture.
         *
         * @param wrapT The wrap mode
         */
        public Builder setWrapT(int wrapT) {
            this.wrapT = TextureFilter.Wrap.BY_GL_ID.getOrDefault(wrapT, TextureFilter.Wrap.CLAMP_TO_EDGE);
            return this;
        }

        /**
         * Sets the clamping for the X and Y axis on the texture.
         *
         * @param wrapS The X wrap mode
         * @param wrapT The Y wrap mode
         */
        public Builder setWrap(TextureFilter.Wrap wrapS, TextureFilter.Wrap wrapT) {
            this.wrapS = wrapS;
            this.wrapT = wrapT;
            return this;
        }

        /**
         * Sets the clamping for the X and Y axis on the texture.
         *
         * @param wrapS The X wrap mode
         * @param wrapT The Y wrap mode
         */
        public Builder setWrap(int wrapS, int wrapT) {
            this.wrapS = TextureFilter.Wrap.BY_GL_ID.getOrDefault(wrapS, TextureFilter.Wrap.CLAMP_TO_EDGE);
            this.wrapT = TextureFilter.Wrap.BY_GL_ID.getOrDefault(wrapT, TextureFilter.Wrap.CLAMP_TO_EDGE);
            return this;
        }

        /**
         * Sets the color to get when sampling the texture out of bounds when using {@link TextureFilter.Wrap#CLAMP_TO_BORDER}.
         *
         * @param borderColor The new border color in ARGB
         */
        public Builder setBorderColor(int borderColor) {
            this.borderColor = borderColor;
            return this;
        }

        /**
         * Sets the texture filtering options to match the specified filter.
         *
         * @param filter The texture filtering options
         */
        public Builder setFilter(TextureFilter filter) {
            this.setFilter(filter.blur(), filter.mipmap());
            this.setAnisotropy(filter.anisotropy());
            this.setCompareFunction(filter.compareFunction());
            this.setWrap(filter.wrapX(), filter.wrapY());
            this.setBorderColor(filter.borderColor());
            return this;
        }

        /**
         * Sets the uniform name for textures.
         *
         * @param name The custom name to use for the sampler in shaders
         */
        public Builder setName(@Nullable String name) {
            this.name = name;
            return this;
        }

        /**
         * Adds the specified color attachment.
         *
         * @param attachment The attachment to add
         */
        public Builder addColorBuffer(AdvancedFboAttachment attachment) {
            this.colorAttachments.add(attachment);
            this.reset();
            this.validateColorSize();
            return this;
        }

        /**
         * Adds the specified texture as a texture attachment.
         *
         * @param view The texture view to add
         */
        public Builder addColorTextureWrapper(GpuTextureView view) {
            return this.addColorTextureWrapper(view, -1);
        }

        /**
         * Adds the specified texture as a texture attachment.
         *
         * @param view  The texture view to add
         * @param layer The layer of the texture to use
         */
        public Builder addColorTextureWrapper(GpuTextureView view, int layer) {
            return this.addColorBuffer(new AdvancedFboMutableTextureAttachment(
                    GL_COLOR_ATTACHMENT0,
                    view,
                    layer,
                    this.name));
        }

        /**
         * Adds a color texture buffer with the size of the framebuffer.
         */
        public Builder addColorTextureBuffer() {
            return this.addColorTextureBuffer(this.width, this.height);
        }

        /**
         * Adds a color texture buffer with the specified size.
         *
         * @param width  The width of the texture buffer
         * @param height The height of the texture buffer
         */
        public Builder addColorTextureBuffer(int width, int height) {
            this.setDefaultFormat(FramebufferAttachmentDefinition.Format.RGBA8);
            Validate.isTrue(this.format != GL_DEPTH_COMPONENT && this.format != GL_DEPTH_STENCIL, "A color renderable format must be specified for color attachments");
            return this.addColorBuffer(new AdvancedFboTextureAttachment(
                    GL_COLOR_ATTACHMENT0,
                    this.internalFormat,
                    this.format,
                    width,
                    height,
                    this.levels,
                    new TextureFilter(this.blur, this.mipmap, this.anisotropy, this.compareFunction, this.wrapS, this.wrapT, TextureFilter.Wrap.CLAMP_TO_EDGE, this.borderColor, this.getEdgeType(), false),
                    this.name));
        }

        /**
         * <p>Adds a color render buffer with the size of the framebuffer and 1 sample.</p>
         * <p><b><i>NOTE: COLOR RENDER BUFFERS CAN ONLY BE COPIED TO OTHER FRAMEBUFFERS</i></b></p>
         */
        public Builder addColorRenderBuffer() {
            return this.addColorRenderBuffer(this.width, this.height);
        }

        /**
         * <p>Adds a color render buffer with the specified size and the specified samples.</p>
         * <p><b><i>NOTE: COLOR RENDER BUFFERS CAN ONLY BE COPIED TO OTHER FRAMEBUFFERS</i></b></p>
         *
         * @param width  The width of the render buffer
         * @param height The height of the render buffer
         */
        public Builder addColorRenderBuffer(int width, int height) {
            this.setDefaultFormat(FramebufferAttachmentDefinition.Format.RGBA8);
            Validate.isTrue(this.format != GL_DEPTH_COMPONENT && this.format != GL_DEPTH_STENCIL, "A color renderable format must be specified for color attachments");
            return this.addColorBuffer(new AdvancedFboRenderAttachment(
                    GL_COLOR_ATTACHMENT0,
                    this.internalFormat,
                    width,
                    height,
                    this.levels));
        }

        /**
         * Sets the depth buffer to the specified attachment.
         *
         * @param attachment The attachment to add
         */
        public Builder setDepthBuffer(@Nullable AdvancedFboAttachment attachment) {
            this.depthAttachment = attachment;
            this.reset();
            return this;
        }

        /**
         * Adds the specified texture as a texture attachment.
         *
         * @param view The texture view to add
         */
        public Builder setDepthTextureWrapper(GpuTextureView view) {
            return this.setDepthTextureWrapper(view, -1);
        }

        /**
         * Adds the specified texture as a texture attachment.
         *
         * @param view  The texture view to add
         * @param layer The layer of the texture to use
         */
        public Builder setDepthTextureWrapper(GpuTextureView view, int layer) {
            return this.setDepthBuffer(new AdvancedFboMutableTextureAttachment(
                    GL_DEPTH_ATTACHMENT,
                    view,
                    layer,
                    this.name));
        }

        /**
         * Adds the specified depth-stencil texture as a depth-stencil texture attachment.
         *
         * @param view The texture view to add. It must have a depth-stencil internal format
         */
        public Builder setDepthStencilTextureWrapper(GpuTextureView view) {
            return this.setDepthBuffer(new AdvancedFboMutableTextureAttachment(
                    GL_DEPTH_STENCIL_ATTACHMENT,
                    view,
                    -1,
                    this.name));
        }

        /**
         * Sets the depth texture buffer to the size of the framebuffer.
         */
        public Builder setDepthTextureBuffer() {
            this.setDefaultFormat(FramebufferAttachmentDefinition.Format.DEPTH_COMPONENT);
            return this.setDepthTextureBuffer(this.width, this.height);
        }

        /**
         * Sets the depth texture buffer to the specified size and data type.
         *
         * @param width  The width of the texture buffer
         * @param height The height of the texture buffer
         */
        public Builder setDepthTextureBuffer(int width, int height) {
            this.setDefaultFormat(FramebufferAttachmentDefinition.Format.DEPTH_COMPONENT);
            Validate.isTrue(this.format == GL_DEPTH_COMPONENT || this.format == GL_DEPTH_STENCIL, "A depth or depth stencil format must be specified for depth attachments");
            return this.setDepthBuffer(new AdvancedFboTextureAttachment(
                    this.format == GL_DEPTH_STENCIL ? GL_DEPTH_STENCIL_ATTACHMENT : GL_DEPTH_ATTACHMENT,
                    this.internalFormat,
                    this.format,
                    width,
                    height,
                    this.levels,
                    new TextureFilter(this.blur, this.mipmap, this.anisotropy, this.compareFunction, this.wrapS, this.wrapT, TextureFilter.Wrap.CLAMP_TO_EDGE, this.borderColor, this.getEdgeType(), false),
                    this.name));
        }

        /**
         * <p>Sets the depth texture buffer to the size of the framebuffer and 1 sample.</p>
         * <p><b><i>NOTE: DEPTH RENDER BUFFERS CAN ONLY BE COPIED TO OTHER FRAMEBUFFERS</i></b></p>
         */
        public Builder setDepthRenderBuffer() {
            return this.setDepthRenderBuffer(this.width, this.height);
        }

        /**
         * <p>Sets the depth texture buffer to the specified size and the specified samples.</p>
         * <p><b><i>NOTE: DEPTH RENDER BUFFERS CAN ONLY BE COPIED TO OTHER FRAMEBUFFERS</i></b></p>
         *
         * @param width  The width of the render buffer
         * @param height The height of the render buffer
         */
        public Builder setDepthRenderBuffer(int width, int height) {
            this.setDefaultFormat(FramebufferAttachmentDefinition.Format.DEPTH_COMPONENT);
            Validate.isTrue(this.format == GL_DEPTH_COMPONENT || this.format == GL_DEPTH_STENCIL, "A depth or depth stencil format must be specified for depth attachments");
            return this.setDepthBuffer(new AdvancedFboRenderAttachment(
                    this.format == GL_DEPTH_STENCIL ? GL_DEPTH_STENCIL_ATTACHMENT : GL_DEPTH_ATTACHMENT,
                    this.internalFormat,
                    width,
                    height,
                    this.levels));
        }

        /**
         * Sets the debug label for this framebuffer and all attachments in a graphics debugger.
         *
         * @param debugLabel The new label or <code>null</code> to use the default
         */
        public Builder setDebugLabel(@Nullable String debugLabel) {
            this.debugLabel = debugLabel;
            return this;
        }

        /**
         * Constructs a new {@link AdvancedFbo} with the specified attachments.
         *
         * @param create Whether to immediately create the buffer
         * @return A new {@link AdvancedFbo} with the specified builder properties.
         */
        public AdvancedFbo build(boolean create) {
            if (this.colorAttachments.isEmpty() && this.depthAttachment == null) {
                throw new IllegalArgumentException("Framebuffer needs at least one attachment to be complete.");
            }
            if (this.width <= 0 || this.height <= 0) {
                throw new IllegalArgumentException("Framebuffer needs a positive area to be complete. (Was " + this.width + "x" + this.height + ")");
            }
            this.validateSamples();
            AdvancedFbo framebuffer = new AdvancedFboImpl(this.width, this.height, this.colorAttachments.toArray(AdvancedFboAttachment[]::new), this.depthAttachment, this.debugLabel);
            if (create) {
                framebuffer.create();
            }
            return framebuffer;
        }
    }
}
