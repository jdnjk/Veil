package foundry.veil.impl.client.render.dynamicbuffer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.Veil;
import foundry.veil.VeilClient;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.dynamicbuffer.DynamicBufferType;
import foundry.veil.api.client.render.dynamicbuffer.DynamicBuffersChange;
import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import foundry.veil.api.client.render.framebuffer.FramebufferAttachmentDefinition.Format;
import foundry.veil.api.client.render.framebuffer.FramebufferStack;
import foundry.veil.ext.RenderTargetExtension;
import it.unimi.dsi.fastutil.objects.Object2IntArrayMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.NativeResource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;

import static org.lwjgl.opengl.GL30C.GL_COLOR_ATTACHMENT1;
import static org.lwjgl.opengl.GL30C.GL_COLOR_BUFFER_BIT;

/**
 * Adds packed MRT outputs to a vanilla or Veil render target without taking ownership of its color/depth attachments.
 */
@ApiStatus.Internal
public class DynamicBufferManager implements NativeResource {
    public static final Identifier MAIN_WRAPPER = Veil.veilPath("dynamic_main");

    private final Object2IntMap<Identifier> activeBufferLayers = new Object2IntArrayMap<>();
    private final Map<Identifier, AdvancedFbo> framebuffers = new HashMap<>();
    private final List<AdvancedFbo> dynamicFramebuffers = new ArrayList<>();
    private int width;
    private int height;
    private int activeBuffers;
    private DynamicBufferType[] outputs = {};
    private int[] clearBuffers = {};
    private boolean enabled;
    private int dynamicFboPointer;
    private @Nullable AdvancedFbo shared;

    public DynamicBufferManager(int width, int height) {
        this.width = width;
        this.height = height;
    }

    private void deleteFramebuffers() {
        this.framebuffers.forEach((name, fbo) -> {
            var manager = VeilRenderSystem.renderer().getFramebufferManager();
            if (manager.getFramebuffer(name) == fbo) manager.removeFramebuffer(name);
            fbo.free();
        });
        this.framebuffers.clear();
        this.dynamicFramebuffers.forEach(AdvancedFbo::free);
        this.dynamicFramebuffers.clear();
        this.dynamicFboPointer = 0;
        if (this.shared != null) {
            this.shared.free();
            this.shared = null;
        }
    }

    public int getActiveBuffers(Identifier name) {
        return this.activeBufferLayers.getInt(name);
    }

    public int getActiveBuffers() {
        return this.activeBuffers;
    }

    /**
     * Borrowed view, valid until resize, layer change, or the owning target is released.
     */
    public @Nullable GpuTextureView getBufferTexture(DynamicBufferType type) {
        if ((this.activeBuffers & type.getMask()) == 0) return null;
        int index = Integer.bitCount(this.activeBuffers & (type.getMask() - 1));
        RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        AdvancedFbo wrapped = ((RenderTargetExtension) main).veil$getWrapper();
        if (hasOutput(wrapped, index, type)) return wrapped.getColorTextureView(index + 1);
        // A non-window-sized named target has its own outputs instead of using shared textures.
        AdvancedFbo draw = FramebufferStack.getDrawFramebuffer();
        if (hasOutput(draw, index, type)) return draw.getColorTextureView(index + 1);
        return this.shared().getColorTextureView(index);
    }

    private static boolean hasOutput(@Nullable AdvancedFbo fbo, int index, DynamicBufferType type) {
        return fbo != null && fbo.hasColorAttachment(index + 1) && type.getSourceName().equals(fbo.getColorAttachment(index + 1).getName());
    }

    public boolean setActiveBuffers(Identifier name, int mask) {
        if (Veil.IRIS || this.activeBufferLayers.getInt(name) == mask) return false;
        if ((mask & ~DynamicBufferType.encode(DynamicBufferType.values())) != 0)
            throw new IllegalArgumentException("Unknown dynamic buffer bits: " + mask);
        int flags = mask;
        for (var entry : this.activeBufferLayers.object2IntEntrySet()) {
            if (!entry.getKey().equals(name)) flags |= entry.getIntValue();
        }
        if (1 + Integer.bitCount(flags) > RenderSystem.getDevice().getDeviceInfo().limits().maxColorAttachments()) {
            throw new IllegalArgumentException("Not enough color attachments for requested dynamic buffers");
        }
        if (mask == 0) this.activeBufferLayers.removeInt(name);
        else this.activeBufferLayers.put(name, mask);
        int previous = this.activeBuffers;
        if (flags == previous) return false;

        this.deleteFramebuffers();
        this.activeBuffers = flags;
        this.outputs = DynamicBufferType.decode(flags);
        this.clearBuffers = IntStream.range(0, this.outputs.length).map(i -> GL_COLOR_ATTACHMENT1 + i).toArray();
        VeilRenderSystem.renderer().getShaderManager().setActiveBuffers(flags);
        VeilClient.clientPlatform().onVeilDynamicBuffersChanged(new DynamicBuffersChange(previous, flags));
        return true;
    }

    public boolean isEnabled() {
        return this.activeBuffers != 0 && this.enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled && !Veil.IRIS;
    }

    @Override
    public void free() {
        this.deleteFramebuffers();
    }

    private void addDynamicTextures(AdvancedFbo.Builder builder) {
        for (DynamicBufferType type : this.outputs) {
            // Three-component color attachments are not generally renderable on Vulkan devices.
            Format format = switch (type) {
                case NORMAL -> Format.RGBA8_SNORM;
                case LIGHT_COLOR -> Format.RGBA8;
                default -> Format.fromInternalFormat(type.getInternalFormat(), false);
            };
            builder.setFormat(format).setName(type.getSourceName()).addColorTextureBuffer();
        }
    }

    private AdvancedFbo shared() {
        if (this.shared == null) {
            var builder = AdvancedFbo.withSize(this.width, this.height).setDebugLabel("Veil dynamic outputs");
            this.addDynamicTextures(builder);
            this.shared = builder.build(true);
            this.shared.clear();
        }
        return this.shared;
    }

    /**
     * Obtain the MRT to pass to createRenderPass for a vanilla draw (without changing logical binding).
     */
    public AdvancedFbo getRenderTargetFbo(Identifier name, RenderTarget target) {
        if (!this.isEnabled()) throw new IllegalStateException("Dynamic buffers are not enabled for this draw");
        var color = Objects.requireNonNull(target.getColorTextureView(), "Dynamic outputs require a primary color attachment");
        var depth = target.getDepthTextureView();
        AdvancedFbo old = this.framebuffers.get(name);
        if (old != null && old.getWidth() == target.width && old.getHeight() == target.height && old.hasDepthAttachment() == (depth != null)) {
            old.setColorAttachmentTexture(0, color);
            if (depth != null) old.setDepthAttachmentTexture(depth);
            var manager = VeilRenderSystem.renderer().getFramebufferManager();
            if (manager.getFramebuffer(name) != old) manager.setFramebuffer(name, old);
            return old;
        }
        var builder = AdvancedFbo.withSize(target.width, target.height).setDebugLabel(name.toString()).addColorTextureWrapper(color);
        boolean sharedSize = target.width == this.width && target.height == this.height;
        if (sharedSize) {
            AdvancedFbo textures = this.shared();
            for (int i = 0; i < this.outputs.length; i++)
                builder.setName(this.outputs[i].getSourceName()).addColorTextureWrapper(textures.getColorTextureView(i));
        } else {
            this.addDynamicTextures(builder);
        }
        if (depth != null) builder.setDepthTextureWrapper(depth);
        AdvancedFbo fbo = builder.build(true);
        if (!sharedSize) fbo.clear(GL_COLOR_BUFFER_BIT, this.clearBuffers);
        this.framebuffers.put(name, fbo);
        VeilRenderSystem.renderer().getFramebufferManager().setFramebuffer(name, fbo);
        if (old != null) old.free();
        return fbo;
    }

    public void setupRenderState(Identifier name, @Nullable RenderTarget target, boolean setViewport) {
        if (!this.isEnabled()) return;
        if (target == null) {
            AdvancedFbo old = this.framebuffers.remove(name);
            if (old != null) {
                VeilRenderSystem.renderer().getFramebufferManager().removeFramebuffer(name);
                old.free();
            }
            target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
            name = MAIN_WRAPPER;
        }
        this.getRenderTargetFbo(name, target).bind(setViewport);
    }

    /**
     * Reuses per-draw outputs only after endFrame; dynamic attachments, not the borrowed main color/depth, are cleared.
     */
    public AdvancedFbo getDynamicFbo(AdvancedFbo framebuffer) {
        if (!this.isEnabled() || !framebuffer.hasColorAttachment(0)) return framebuffer;
        var color = framebuffer.getColorAttachment(0).getRenderView();
        var depth = framebuffer.hasDepthAttachment() ? framebuffer.getDepthAttachment().getRenderView() : null;
        if (color == null) throw new IllegalStateException("Missing primary framebuffer view");
        AdvancedFbo fbo = this.dynamicFboPointer < this.dynamicFramebuffers.size() ? this.dynamicFramebuffers.get(this.dynamicFboPointer) : null;
        if (fbo != null && fbo.getWidth() == framebuffer.getWidth() && fbo.getHeight() == framebuffer.getHeight() && fbo.hasDepthAttachment() == (depth != null)) {
            fbo.setColorAttachmentTexture(0, color);
            if (depth != null) fbo.setDepthAttachmentTexture(depth);
        } else {
            var builder = AdvancedFbo.withSize(framebuffer.getWidth(), framebuffer.getHeight()).setDebugLabel(framebuffer.getDebugLabel()).addColorTextureWrapper(color);
            this.addDynamicTextures(builder);
            if (depth != null) builder.setDepthTextureWrapper(depth);
            AdvancedFbo next = builder.build(true);
            if (fbo == null) this.dynamicFramebuffers.add(next);
            else {
                this.dynamicFramebuffers.set(this.dynamicFboPointer, next);
                fbo.free();
            }
            fbo = next;
        }
        this.dynamicFboPointer++;
        fbo.clear(GL_COLOR_BUFFER_BIT, this.clearBuffers);
        return fbo;
    }

    public int[] getClearBuffers() {
        return this.clearBuffers.clone();
    }

    public void endFrame() {
        if (this.shared != null) this.shared.clear();
        for (AdvancedFbo fbo : this.framebuffers.values()) {
            if (fbo.getWidth() != this.width || fbo.getHeight() != this.height)
                fbo.clear(GL_COLOR_BUFFER_BIT, this.clearBuffers);
        }
        while (this.dynamicFramebuffers.size() > this.dynamicFboPointer) this.dynamicFramebuffers.removeLast().free();
        this.dynamicFboPointer = 0;
    }

    public void resizeFramebuffers(int width, int height) {
        this.deleteFramebuffers();
        this.width = width;
        this.height = height;
    }
}
