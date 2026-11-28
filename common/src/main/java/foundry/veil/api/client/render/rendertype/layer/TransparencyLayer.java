package foundry.veil.api.client.render.rendertype.layer;

import com.mojang.serialization.MapCodec;
import foundry.veil.api.client.registry.RenderTypeLayerRegistry;
import foundry.veil.api.client.render.rendertype.VeilRenderType;
import foundry.veil.api.client.render.rendertype.VeilRenderTypeBuilder;

public record TransparencyLayer(LayerTemplateValue<BlendState> mode) implements RenderTypeLayer {

    public static final MapCodec<TransparencyLayer> CODEC = LayerTemplateValue.enumCodec(BlendState.class)
            .fieldOf("mode")
            .xmap(TransparencyLayer::new, TransparencyLayer::mode);

    @Override
    public void addShard(VeilRenderTypeBuilder builder, Object... params) {
        builder.transparency(this.mode.parse(params).transparency());
    }

    @Override
    public RenderTypeLayerRegistry.LayerType<?> getType() {
        return RenderTypeLayerRegistry.TRANSPARENCY.get();
    }

    public enum BlendState {
        NONE(VeilRenderType.Transparency.NONE),
        ADDITIVE(VeilRenderType.Transparency.ADDITIVE),
        LIGHTNING(VeilRenderType.Transparency.LIGHTNING),
        GLINT(VeilRenderType.Transparency.GLINT),
        CRUMBLING(VeilRenderType.Transparency.CRUMBLING),
        TRANSLUCENT(VeilRenderType.Transparency.TRANSLUCENT);

        private final VeilRenderType.Transparency transparency;

        BlendState(VeilRenderType.Transparency transparency) {
            this.transparency = transparency;
        }

        public VeilRenderType.Transparency transparency() {
            return this.transparency;
        }
    }
}
