package foundry.veil.impl.client.render.pipeline;

import foundry.veil.api.client.render.shader.block.ShaderBlock;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/** Uniform buffers shared by Veil draw calls, identified by descriptor name. */
@ApiStatus.Internal
public final class VeilShaderBlockState {
    private final Map<String, ShaderBlock<?>> blocks = new HashMap<>();

    public void bind(CharSequence name, ShaderBlock<?> block) {
        this.blocks.put(name.toString(), block);
    }

    public void unbind(ShaderBlock<?> block) {
        this.blocks.values().removeIf(bound -> bound == block);
    }

    public @Nullable ShaderBlock<?> get(String name) {
        return this.blocks.get(name);
    }
}
