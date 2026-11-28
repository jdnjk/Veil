package foundry.veil.api.client.render.rendertype.layer;

import com.mojang.serialization.MapCodec;
import foundry.veil.api.client.registry.RenderTypeLayerRegistry;
import foundry.veil.api.client.render.rendertype.VeilRenderTypeBuilder;
import net.minecraft.client.Minecraft;

public record VanillaShaderLayer(LayerTemplateValue<String> shaderName) implements RenderTypeLayer {

    public static final MapCodec<VanillaShaderLayer> CODEC = LayerTemplateValue.STRING_CODEC
            .fieldOf("name")
            .xmap(VanillaShaderLayer::new, VanillaShaderLayer::shaderName);

    @Override
    public void addShard(VeilRenderTypeBuilder builder, Object... params) {
        String shaderId = this.shaderName.parse(params);
        // Minecraft 26.3 no longer exposes named vanilla shaders; the pipeline is chosen when the render type is created
        throw new UnsupportedOperationException("Vanilla shader layers are not supported in Minecraft 26.3, use a render pipeline instead");
    }

    @Override
    public RenderTypeLayerRegistry.LayerType<?> getType() {
        return RenderTypeLayerRegistry.VANILLA_SHADER.get();
    }
}
