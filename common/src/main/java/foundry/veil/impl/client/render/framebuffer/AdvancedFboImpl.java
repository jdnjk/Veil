package foundry.veil.impl.client.render.framebuffer;

import com.google.common.base.Suppliers;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.Veil;
import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import foundry.veil.api.client.render.framebuffer.AdvancedFboAttachment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;

import java.util.HashSet;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import static org.lwjgl.opengl.GL30C.*;

/**
 * A framebuffer describes render pass attachments; it has no native framebuffer name.
 */
@ApiStatus.Internal
public class AdvancedFboImpl implements AdvancedFbo {

    public static final Supplier<AdvancedFbo> MAIN_WRAPPER = Suppliers.memoize(() -> new RenderTargetFbo(() -> Minecraft.getInstance().gameRenderer.mainRenderTarget()));
    private static final EnumMap<GpuFormat, RenderPipeline> COLOR_BLITS = new EnumMap<>(GpuFormat.class);

    private final int width;
    private final int height;
    private final AdvancedFboAttachment[] colors;
    private final @Nullable AdvancedFboAttachment depth;
    private final @Nullable String label;
    private int[] drawBuffers;
    private boolean created;
    private @Nullable Wrapper wrapper;

    public AdvancedFboImpl(int width, int height, AdvancedFboAttachment[] colors, @Nullable AdvancedFboAttachment depth, @Nullable String label) {
        this.width = width;
        this.height = height;
        this.colors = colors;
        this.depth = depth;
        this.label = label;
    }

    @Override
    public void create() {
        RenderSystem.assertOnRenderThread();
        if (!this.created) {
            this.created = true;
            try {
                for (var attachment : this.colors) attachment.create();
                if (this.depth != null) this.depth.create();
                this.refreshWrapper();
            } catch (RuntimeException | Error e) {
                this.free();
                throw e;
            }
        }
    }

    @Override
    public void free() {
        if (this.created) {
            this.created = false;
            for (var attachment : this.colors) attachment.free();
            if (this.depth != null) this.depth.free();
            this.refreshWrapper();
        }
    }

    @Override
    public int getWidth() {
        return this.width;
    }

    @Override
    public int getHeight() {
        return this.height;
    }

    @Override
    public int getColorAttachments() {
        return this.colors.length;
    }

    @Override
    public boolean hasColorAttachment(int index) {
        return index >= 0 && index < this.getColorAttachments();
    }

    @Override
    public boolean hasDepthAttachment() {
        return this.depth != null;
    }

    @Override
    public @Nullable String getDebugLabel() {
        return this.label;
    }

    @Override
    public boolean hasStencilAttachment() {
        var texture = this.getDepthTexture();
        return texture != null && texture.getFormat().hasStencilAspect();
    }

    @Override
    public int getClearMask() {
        // RenderPearl exposes color and depth clears, not stencil clears.
        return (this.getColorAttachments() > 0 ? GL_COLOR_BUFFER_BIT : 0) | (this.hasDepthAttachment() ? GL_DEPTH_BUFFER_BIT : 0);
    }

    @Override
    public int[] getDrawBuffers() {
        return this.drawBuffers != null ? this.drawBuffers.clone() : IntStream.range(0, this.getColorAttachments()).map(i -> GL_COLOR_ATTACHMENT0 + i).toArray();
    }

    @Override
    public void resetDrawBuffers() {
        this.drawBuffers = null;
    }

    @Override
    public void drawBuffers(int... buffers) {
        if (buffers.length > RenderSystem.getDevice().getDeviceInfo().limits().maxColorAttachments()) {
            throw new IllegalArgumentException("Too many fragment output slots");
        }
        var used = new HashSet<Integer>();
        for (int buffer : buffers) {
            if (buffer == GL_NONE) continue;
            if (!this.hasColorAttachment(buffer - GL_COLOR_ATTACHMENT0) || !used.add(buffer)) {
                throw new IllegalArgumentException("Invalid or duplicate draw attachment: " + buffer);
            }
        }
        this.drawBuffers = buffers.clone();
    }

    @Override
    public AdvancedFboAttachment getColorAttachment(int index) {
        return this.colors[Objects.checkIndex(index, this.getColorAttachments())];
    }

    @Override
    public AdvancedFboAttachment getDepthAttachment() {
        return Objects.requireNonNull(this.depth, "Depth attachment does not exist");
    }

    @Override
    public @Nullable GpuTextureView getColorTextureView(int index) {
        return this.getColorAttachment(index).getTextureView();
    }

    @Override
    public @Nullable GpuTexture getColorTexture(int index) {
        return this.getColorAttachment(index).getTexture();
    }

    @Override
    public @Nullable GpuTextureView getDepthTextureView() {
        return this.hasDepthAttachment() ? this.getDepthAttachment().getTextureView() : null;
    }

    @Override
    public @Nullable GpuTexture getDepthTexture() {
        return this.hasDepthAttachment() ? this.getDepthAttachment().getTexture() : null;
    }

    @Override
    public void clear(float red, float green, float blue, float alpha, float depth, int mask, int... buffers) {
        RenderSystem.assertOnRenderThread();
        rejectStencil(mask);
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        if ((mask & GL_COLOR_BUFFER_BIT) != 0) {
            var color = new Vector4f(red, green, blue, alpha);
            for (int buffer : buffers) {
                if (buffer == GL_NONE) continue;
                var view = this.getColorAttachment(buffer - GL_COLOR_ATTACHMENT0).getRenderView();
                if (view == null) continue;
                if (view.texture().getMipLevels() == 1 && (view.texture().usage() & GpuTexture.USAGE_COPY_DST) != 0) {
                    encoder.clearColorTexture(view.texture(), color);
                } else {
                    // A texture clear affects every mip; a pass load operation affects only this view.
                    encoder.createRenderPass(() -> "Clear color attachment", view, Optional.of(color)).close();
                }
            }
        }
        if ((mask & GL_DEPTH_BUFFER_BIT) != 0 && this.hasDepthAttachment()) {
            var view = this.getDepthAttachment().getRenderView();
            if (view != null) {
                if (view.texture().getMipLevels() == 1 && (view.texture().usage() & GpuTexture.USAGE_COPY_DST) != 0) {
                    encoder.clearDepthTexture(view.texture(), depth);
                } else {
                    encoder.createRenderPass(RenderPassDescriptor.builder(() -> "Clear depth attachment")
                            .withDepthAttachment(view, OptionalDouble.of(depth)).build()).close();
                }
            }
        }
    }

    private static void rejectStencil(int mask) {
        if ((mask & GL_STENCIL_BUFFER_BIT) != 0)
            throw new UnsupportedOperationException("RenderPearl has no stencil clear or copy operation");
    }

    @Override
    public void resolveToAdvancedFbo(AdvancedFbo target, int mask, int filtering) {
        RenderSystem.assertOnRenderThread();
        rejectStencil(mask);
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        if ((mask & GL_COLOR_BUFFER_BIT) != 0) {
            int count = Math.min(this.getColorAttachments(), target.getColorAttachments());
            for (int i = 0; i < count; i++)
                copy(encoder, this.getColorAttachment(i).getRenderView(), target.getColorAttachment(i).getRenderView(), filtering);
        }
        if ((mask & GL_DEPTH_BUFFER_BIT) != 0 && this.hasDepthAttachment() && target.hasDepthAttachment()) {
            copy(encoder, this.getDepthAttachment().getRenderView(), target.getDepthAttachment().getRenderView(), GL_NEAREST);
        }
    }

    @Override
    public void resolveToRenderTarget(RenderTarget target, int mask, int filtering) {
        RenderSystem.assertOnRenderThread();
        rejectStencil(mask);
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        if ((mask & GL_COLOR_BUFFER_BIT) != 0 && this.hasColorAttachment(0))
            copy(encoder, this.getColorAttachment(0).getRenderView(), target.getColorTextureView(), filtering);
        if ((mask & GL_DEPTH_BUFFER_BIT) != 0 && this.hasDepthAttachment())
            copy(encoder, this.getDepthAttachment().getRenderView(), target.getDepthTextureView(), GL_NEAREST);
    }

    private static void copy(CommandEncoder encoder, @Nullable GpuTextureView src, @Nullable GpuTextureView dst, int filter) {
        if (src == null || dst == null) return;
        GpuTexture source = src.texture(), target = dst.texture();
        if (source == target && src.baseMipLevel() == dst.baseMipLevel()) return;
        if ((source.usage() & GpuTexture.USAGE_COPY_SRC) != 0 && (target.usage() & GpuTexture.USAGE_COPY_DST) != 0
                && src.baseMipLevel() == dst.baseMipLevel() && src.getWidth(0) == dst.getWidth(0) && src.getHeight(0) == dst.getHeight(0) && source.getFormat() == target.getFormat()) {
            encoder.copyTextureToTexture(source, target, src.baseMipLevel(), 0, 0, 0, 0, src.getWidth(0), src.getHeight(0));
            return;
        }
        if (source == target || (source.usage() & GpuTexture.USAGE_TEXTURE_BINDING) == 0) {
            throw new IllegalArgumentException("Scaled blits require a sampleable, non-aliased source");
        }
        boolean depth = target.getFormat().hasDepthAspect();
        if (depth != source.getFormat().hasDepthAspect() || isIntegerColor(source.getFormat()) || isIntegerColor(target.getFormat())) {
            throw new IllegalArgumentException("Cannot use floating-point blit shader for " + source.getFormat() + " -> " + target.getFormat());
        }
        var descriptor = RenderPassDescriptor.builder(() -> "Veil framebuffer blit");
        var pipeline = depth ? RenderPipelines.BLIT_DEPTH : COLOR_BLITS.computeIfAbsent(target.getFormat(), AdvancedFboImpl::colorBlitPipeline);
        if (depth) descriptor.withDepthAttachment(dst);
        else descriptor.withColorAttachment(dst);
        // Vanilla's fullscreen triangle already uses the backend's render-target UV convention.
        try (var pass = encoder.createRenderPass(descriptor.build())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", src, RenderSystem.getSamplerCache().getClampToEdge(filter == GL_LINEAR ? FilterMode.LINEAR : FilterMode.NEAREST));
            pass.draw(3, 1, 0, 0);
        }
    }

    private static boolean isIntegerColor(GpuFormat format) {
        return format == GpuFormat.RGB10A2_UINT || switch (format.componentType()) {
            case UINT_8, UINT_16, UINT_32, SINT_8, SINT_16, SINT_32 -> true;
            default -> false;
        };
    }

    private static RenderPipeline colorBlitPipeline(GpuFormat format) {
        return RenderPipeline.builder().withLocation(Veil.veilPath("pipeline/blit/" + format.name().toLowerCase(Locale.ROOT)))
                .withVertexShader("core/screenquad").withFragmentShader("core/blit_screen")
                .withBindGroupLayout(BindGroupLayouts.GLOBALS).withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withColorTargetState(new ColorTargetState(Optional.empty(), format, ColorTargetState.WRITE_ALL)).build();
    }

    @Override
    public void setColorAttachmentTexture(int index, @Nullable GpuTextureView view, int layer) {
        AdvancedFbo.super.setColorAttachmentTexture(index, view, layer);
        this.refreshWrapper();
    }

    @Override
    public void setDepthAttachmentTexture(@Nullable GpuTextureView view, int layer) {
        AdvancedFbo.super.setDepthAttachmentTexture(view, layer);
        this.refreshWrapper();
    }

    private void refreshWrapper() {
        if (this.wrapper != null) this.wrapper.refresh();
    }

    @Override
    public RenderTarget toRenderTarget() {
        if (this.wrapper == null) this.wrapper = new Wrapper(this);
        return this.wrapper;
    }

    public static Builder copy(RenderTarget parent) {
        return parent instanceof Wrapper wrapper ? AdvancedFbo.copy(wrapper.fbo) : new Builder(parent.width, parent.height).addAttachments(parent);
    }

    /**
     * Borrowed vanilla facade. Vanilla copy/blit methods read the backing fields directly.
     */
    public static final class Wrapper extends RenderTarget {
        private final AdvancedFbo fbo;

        private Wrapper(AdvancedFbo fbo) {
            super(fbo.getDebugLabel(), fbo.hasColorAttachment(0) && fbo.getColorTexture(0) != null ? fbo.getColorTexture(0).getFormat() : null,
                    fbo.getDepthTexture() != null ? fbo.getDepthTexture().getFormat() : null);
            this.fbo = fbo;
            this.refresh();
        }

        private void refresh() {
            this.width = this.fbo.getWidth();
            this.height = this.fbo.getHeight();
            this.colorTextureView = this.fbo.hasColorAttachment(0) ? this.fbo.getColorAttachment(0).getRenderView() : null;
            this.colorTexture = this.colorTextureView != null ? this.colorTextureView.texture() : null;
            this.depthTextureView = this.fbo.hasDepthAttachment() ? this.fbo.getDepthAttachment().getRenderView() : null;
            this.depthTexture = this.depthTextureView != null ? this.depthTextureView.texture() : null;
        }

        @Override
        public boolean hasDepth() {
            return this.depthTexture != null;
        }

        @Override
        public void createBuffers(int width, int height) {
            throw new UnsupportedOperationException("Resize the owning AdvancedFbo");
        }

        @Override
        public void destroyBuffers() {
            throw new UnsupportedOperationException("Free the owning AdvancedFbo");
        }

        public AdvancedFbo fbo() {
            return this.fbo;
        }
    }
}
