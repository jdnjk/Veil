package foundry.veil.api.client.render.rendertype.layer;

import com.mojang.serialization.MapCodec;
import foundry.veil.api.client.registry.RenderTypeLayerRegistry;
import foundry.veil.api.client.render.rendertype.VeilRenderTypeBuilder;

import java.util.Arrays;

public record MultiTextureLayer(TextureLayer[] textures) implements RenderTypeLayer {

    public static final MapCodec<MultiTextureLayer> CODEC = TextureLayer.CODEC.codec()
            .listOf(2, 12)
            .fieldOf("textures")
            .xmap(textures -> new MultiTextureLayer(textures.toArray(TextureLayer[]::new)),
                    layer -> Arrays.asList(layer.textures));

    @Override
    public void addShard(VeilRenderTypeBuilder builder, Object... params) {
        for (int i = 0; i < this.textures.length; i++) {
            builder.texture("Sampler" + i, this.textures[i].texture().parse(params));
        }
    }

    @Override
    public RenderTypeLayerRegistry.LayerType<?> getType() {
        return RenderTypeLayerRegistry.MULTI_TEXTURE.get();
    }
}
