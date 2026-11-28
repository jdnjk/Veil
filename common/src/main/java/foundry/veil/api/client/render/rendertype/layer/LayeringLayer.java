package foundry.veil.api.client.render.rendertype.layer;

import com.mojang.serialization.MapCodec;
import foundry.veil.api.client.registry.RenderTypeLayerRegistry;
import foundry.veil.api.client.render.rendertype.VeilRenderType;
import foundry.veil.api.client.render.rendertype.VeilRenderTypeBuilder;
import net.minecraft.client.renderer.rendertype.LayeringTransform;

public record LayeringLayer(LayerTemplateValue<LayeringState> mode) implements RenderTypeLayer {

    public static final MapCodec<LayeringLayer> CODEC = LayerTemplateValue.enumCodec(LayeringState.class)
            .optionalFieldOf("mode", LayerTemplateValue.raw(LayeringState.POLYGON_OFFSET))
            .xmap(LayeringLayer::new, LayeringLayer::mode);

    @Override
    public void addShard(VeilRenderTypeBuilder builder, Object... params) {
        builder.layering(this.mode.parse(params).transform());
    }

    @Override
    public RenderTypeLayerRegistry.LayerType<?> getType() {
        return RenderTypeLayerRegistry.LAYERING.get();
    }

    public enum LayeringState {
        NONE(LayeringTransform.NO_LAYERING),
        /**
         * Polygon offset is not part of a 26.3 render pipeline, so this falls back to no layering.
         */
        POLYGON_OFFSET(LayeringTransform.NO_LAYERING),
        VIEW_OFFSET(LayeringTransform.VIEW_OFFSET_Z_LAYERING);

        private final LayeringTransform transform;

        LayeringState(LayeringTransform transform) {
            this.transform = transform;
        }

        public LayeringTransform transform() {
            return this.transform;
        }
    }
}
