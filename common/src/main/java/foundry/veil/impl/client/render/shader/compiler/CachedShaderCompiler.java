package foundry.veil.impl.client.render.shader.compiler;

import foundry.veil.api.client.render.shader.compiler.CompiledShader;
import foundry.veil.api.client.render.shader.compiler.ShaderException;
import foundry.veil.api.client.render.shader.compiler.VeilShaderSource;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

@ApiStatus.Internal
public class CachedShaderCompiler extends DirectShaderCompiler {
    private record StageKey(int type, Object source) {}
    private final Map<StageKey, CompiledShader> stages = new HashMap<>();

    public CachedShaderCompiler(@Nullable ShaderProvider provider) {
        super(provider);
    }

    @Override
    public CompiledShader compile(int type, Identifier path) throws IOException, ShaderException {
        StageKey key = new StageKey(type, path);
        CompiledShader stage = this.stages.get(key);
        if (stage == null) {
            stage = super.compile(type, path);
            this.stages.put(key, stage);
        }
        return stage;
    }

    @Override
    public CompiledShader compile(int type, VeilShaderSource source) throws ShaderException {
        StageKey key = new StageKey(type, source);
        CompiledShader stage = this.stages.get(key);
        if (stage == null) {
            stage = super.compile(type, source);
            this.stages.put(key, stage);
        }
        return stage;
    }

    @Override
    public void free() {
        this.stages.clear();
    }
}
