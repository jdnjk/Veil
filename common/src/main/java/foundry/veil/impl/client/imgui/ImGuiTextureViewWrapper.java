package foundry.veil.impl.client.imgui;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Non-owning {@link AbstractTexture} around an arbitrary RenderPearl texture view. ImGuiMC only knows how to display
 * {@link AbstractTexture} instances, so this lets Veil show framebuffers, shader outputs, etc. in ImGui.
 * Closing this wrapper does <b>not</b> close the wrapped view.
 */
@ApiStatus.Internal
public final class ImGuiTextureViewWrapper extends AbstractTexture {

    public ImGuiTextureViewWrapper(GpuTextureView view, @Nullable GpuSampler sampler) {
        this.texture = view.texture();
        this.textureView = view;
        if (sampler != null) {
            this.sampler = sampler;
        }
    }

    @Override
    public void close() {
        // The view is owned by somebody else
        this.texture = null;
        this.textureView = null;
    }
}
