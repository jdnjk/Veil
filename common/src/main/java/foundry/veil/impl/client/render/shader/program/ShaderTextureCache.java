package foundry.veil.impl.client.render.shader.program;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.api.client.render.shader.texture.ShaderTextureSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Per-descriptor bindings, never texture units. Neither the views nor the samplers are owned here. */
final class ShaderTextureCache {
    private record Binding(GpuTextureView view, GpuSampler sampler) {}
    private final Map<String, Binding> overrides = new HashMap<>();
    private final Map<String, Binding> prepared = new HashMap<>();

    void put(CharSequence name, GpuTextureView view, GpuSampler sampler) {
        this.overrides.put(name.toString(), new Binding(view, sampler));
    }

    boolean hasOverride(CharSequence name) {
        return this.overrides.containsKey(name.toString());
    }

    void remove(CharSequence name) {
        this.overrides.remove(name.toString());
    }

    void clear() {
        this.overrides.clear();
        this.prepared.clear();
    }

    void prepare(Set<String> names, Map<String, ShaderTextureSource.Binding> definitions, @Nullable ShaderTextureSource.Context context) {
        this.prepared.clear();
        for (String name : names) {
            Binding binding = this.overrides.get(name);
            ShaderTextureSource.Binding source = definitions.get(name);
            if (binding == null && source != null && context != null) {
                GpuTextureView view = source.getTextureView(context);
                if (view != null) {
                    GpuSampler sampler = source.getSampler(context);
                    if (sampler == null) throw new IllegalStateException("Texture source for " + name + " has a view but no sampler");
                    binding = new Binding(view, sampler);
                }
            }
            if (binding == null) {
                AbstractTexture missing = Minecraft.getInstance().getTextureManager().getTexture(MissingTextureAtlasSprite.getLocation());
                binding = new Binding(missing.getTextureView(), missing.getSampler());
            }
            this.prepared.put(name, binding);
        }
    }

    java.util.function.Consumer<RenderPass> snapshot() {
        var bindings = Map.copyOf(this.prepared);
        return pass -> bindings.forEach((name, binding) -> pass.setUniform(name, binding.view(), binding.sampler()));
    }

    void bind(RenderPass pass) {
        this.prepared.forEach((name, binding) -> pass.setUniform(name, binding.view(), binding.sampler()));
    }
}
