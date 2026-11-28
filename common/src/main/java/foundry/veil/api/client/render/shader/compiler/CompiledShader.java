package foundry.veil.api.client.render.shader.compiler;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/** A preprocessed GLSL stage. The pipeline owns its compiled native objects. */
public record CompiledShader(@Nullable Identifier sourceFile, int type, String sourceCode,
                             Set<String> definitionDependencies, Set<Identifier> includes) {
    public CompiledShader {
        definitionDependencies = Set.copyOf(definitionDependencies);
        includes = Set.copyOf(includes);
    }
}
