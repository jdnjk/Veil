package foundry.veil.impl.client.render.shader.compiler;

import com.mojang.renderpearl.api.pipeline.ShaderType;
import foundry.veil.api.client.render.shader.ShaderManager;
import foundry.veil.api.client.render.shader.compiler.CompiledShader;
import foundry.veil.api.client.render.shader.compiler.ShaderCompiler;
import foundry.veil.api.client.render.shader.compiler.ShaderException;
import foundry.veil.api.client.render.shader.compiler.VeilShaderSource;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

import static org.lwjgl.opengl.GL20C.GL_FRAGMENT_SHADER;
import static org.lwjgl.opengl.GL20C.GL_VERTEX_SHADER;

@ApiStatus.Internal
public class DirectShaderCompiler implements ShaderCompiler {
    private final @Nullable ShaderProvider provider;

    public DirectShaderCompiler(@Nullable ShaderProvider provider) {
        this.provider = provider;
    }

    @Override
    public CompiledShader compile(int type, Identifier path) throws IOException, ShaderException {
        if (this.provider == null) {
            throw new IOException("No shader source provider for " + path);
        }
        return this.compile(type, this.provider.getShader(path));
    }

    @Override
    public CompiledShader compile(int type, VeilShaderSource source) throws ShaderException {
        ShaderType stage = switch (type) {
            case GL_VERTEX_SHADER -> ShaderType.VERTEX;
            case GL_FRAGMENT_SHADER -> ShaderType.FRAGMENT;
            default -> throw new ShaderException("RenderPearl does not support " + ShaderManager.getTypeName(type) + " shader stages");
        };
        return new CompiledShader(source.sourceId(), stage, source.sourceCode(), source.definitionDependencies(), source.includes());
    }

    @Override
    public void free() {
        // Stage sources are immutable Java values; the program owns the compiled pipeline.
    }
}
