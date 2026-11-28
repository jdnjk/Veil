package foundry.veil.api.client.render.rendertype.layer;

import com.mojang.serialization.MapCodec;
import foundry.veil.api.client.registry.RenderTypeLayerRegistry;
import foundry.veil.api.client.render.rendertype.VeilRenderType;
import foundry.veil.api.client.render.rendertype.VeilRenderTypeBuilder;

public record CullLayer(LayerTemplateValue<CullFace> face) implements RenderTypeLayer {

    public static final MapCodec<CullLayer> CODEC = LayerTemplateValue.enumCodec(CullFace.class)
            .optionalFieldOf("face", LayerTemplateValue.raw(CullFace.BACK))
            .xmap(CullLayer::new, CullLayer::face);

    @Override
    public void addShard(VeilRenderTypeBuilder builder, Object... params) {
        builder.cull(this.face.parse(params).cull());
    }

    @Override
    public RenderTypeLayerRegistry.LayerType<?> getType() {
        return RenderTypeLayerRegistry.CULL.get();
    }

    public enum CullFace {
        FRONT(VeilRenderType.Cull.FRONT),
        BACK(VeilRenderType.Cull.BACK),
        FRONT_AND_BACK(VeilRenderType.Cull.FRONT_AND_BACK),
        NONE(VeilRenderType.Cull.NONE);

        private final VeilRenderType.Cull cull;

        CullFace(VeilRenderType.Cull cull) {
            this.cull = cull;
        }

        public VeilRenderType.Cull cull() {
            return this.cull;
        }
    }
}
