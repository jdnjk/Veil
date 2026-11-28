package foundry.veil.api.client.render.rendertype.layer;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.serialization.MapCodec;
import foundry.veil.api.client.registry.RenderTypeLayerRegistry;
import foundry.veil.api.client.render.rendertype.VeilRenderTypeBuilder;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.stream.Stream;

/**
 * Uses a vanilla render pipeline as the base of the render type.
 *
 * <p>Minecraft 26.3 replaced named shader instances with {@link RenderPipelines render pipelines}. The name is resolved
 * against the location of every vanilla pipeline, accepting <code>pipeline/entity_cutout</code>,
 * <code>entity_cutout</code> and the legacy <code>rendertype_entity_cutout</code> forms.</p>
 */
public record VanillaShaderLayer(LayerTemplateValue<String> shaderName) implements RenderTypeLayer {

    public static final MapCodec<VanillaShaderLayer> CODEC = LayerTemplateValue.STRING_CODEC
            .fieldOf("name")
            .xmap(VanillaShaderLayer::new, VanillaShaderLayer::shaderName);

    @Override
    public void addShard(VeilRenderTypeBuilder builder, Object... params) {
        String shaderId = this.shaderName.parse(params);
        RenderPipeline pipeline = findPipeline(shaderId);
        if (pipeline == null) {
            throw new IllegalArgumentException("Unknown vanilla render pipeline: " + shaderId);
        }
        builder.withPipeline(pipeline);
    }

    /**
     * Finds the vanilla pipeline matching the specified shader name.
     *
     * @param name The name of the pipeline or legacy shader
     * @return The pipeline found or <code>null</code> if there is none with that name
     */
    public static @Nullable RenderPipeline findPipeline(String name) {
        Identifier id = Identifier.tryParse(name);
        if (id == null) {
            return null;
        }

        String path = id.getPath();
        if (path.startsWith("rendertype_")) {
            path = path.substring("rendertype_".length());
        }
        if (!path.startsWith("pipeline/")) {
            path = "pipeline/" + path;
        }
        Identifier exact = id;
        Identifier pipelineId = id.withPath(path);
        return Stream.concat(RenderPipelines.requiredPipelines().stream(), RenderPipelines.optionalPipelines().stream())
                .filter(pipeline -> pipeline.getLocation().equals(exact) || pipeline.getLocation().equals(pipelineId))
                .findFirst()
                .orElse(null);
    }

    @Override
    public RenderTypeLayerRegistry.LayerType<?> getType() {
        return RenderTypeLayerRegistry.VANILLA_SHADER.get();
    }
}
