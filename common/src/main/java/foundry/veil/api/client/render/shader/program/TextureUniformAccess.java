package foundry.veil.api.client.render.shader.program;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import foundry.veil.api.client.render.framebuffer.AdvancedFboAttachment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** Supplies borrowed texture views and samplers for named combined-image descriptors. */
@ApiStatus.NonExtendable
public interface TextureUniformAccess {
    default void setFramebufferSamplers(AdvancedFbo framebuffer) {
        boolean first = true;
        for (int i = 0; i < framebuffer.getColorAttachments(); i++) {
            AdvancedFboAttachment attachment = framebuffer.getColorAttachment(i);
            if (!attachment.canSample() || attachment.getTextureView() == null || attachment.getSampler() == null) {
                continue;
            }
            this.setAttachment("DiffuseSampler" + i, attachment);
            if (first) {
                this.setAttachment("DiffuseSampler", attachment);
                first = false;
            }
        }
        if (framebuffer.hasDepthAttachment()) {
            AdvancedFboAttachment attachment = framebuffer.getDepthAttachment();
            if (attachment.canSample() && attachment.getTextureView() != null && attachment.getSampler() != null) {
                this.setAttachment("DiffuseDepthSampler", attachment);
            }
        }
    }

    private void setAttachment(String name, AdvancedFboAttachment attachment) {
        GpuTextureView view = Objects.requireNonNull(attachment.getTextureView());
        GpuSampler sampler = Objects.requireNonNull(attachment.getSampler());
        this.setTexture(name, view, sampler);
        if (attachment.getName() != null) {
            this.setTexture(attachment.getName(), view, sampler);
        }
    }

    default void setTexture(CharSequence name, Identifier location) {
        this.setTexture(name, Minecraft.getInstance().getTextureManager().getTexture(location));
    }

    default void setTexture(CharSequence name, AbstractTexture texture) {
        this.setTexture(name, texture.getTextureView(), texture.getSampler());
    }

    void setTexture(CharSequence name, GpuTextureView view, GpuSampler sampler);

    void removeTexture(CharSequence name);

    void clearSamplers();
}
