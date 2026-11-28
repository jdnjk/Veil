package foundry.veil.api.client.render.shader.compiler;

import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/** A prepared stage. RenderPearl compiles the vertex/fragment pair together, not individual shader objects. */
public record CompiledShader(@Nullable Identifier sourceFile, ShaderType type, String sourceCode,
                             Set<String> definitionDependencies, Set<Identifier> includes) {
    public CompiledShader {
        definitionDependencies = Set.copyOf(definitionDependencies);
        includes = Set.copyOf(includes);
    }
}
