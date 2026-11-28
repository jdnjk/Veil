package foundry.veil.api.client.render.rendertype.layer;

import com.mojang.serialization.MapCodec;
import foundry.veil.api.client.registry.RenderTypeLayerRegistry;
import foundry.veil.api.client.render.rendertype.VeilRenderType;
import foundry.veil.api.client.render.rendertype.VeilRenderTypeBuilder;

public record DepthTestLayer(LayerTemplateValue<DepthState> mode) implements RenderTypeLayer {

    public static final MapCodec<DepthTestLayer> CODEC = LayerTemplateValue.enumCodec(DepthState.class)
            .fieldOf("mode")
            .xmap(DepthTestLayer::new, DepthTestLayer::mode);

    @Override
    public void addShard(VeilRenderTypeBuilder builder, Object... params) {
        builder.depthTest(this.mode.parse(params).depthTest());
    }

    @Override
    public RenderTypeLayerRegistry.LayerType<?> getType() {
        return RenderTypeLayerRegistry.DEPTH_TEST.get();
    }

    public enum DepthState {
        NEVER(VeilRenderType.DepthTest.NEVER),
        LESS(VeilRenderType.DepthTest.LESS),
        EQUAL(VeilRenderType.DepthTest.EQUAL),
        LEQUAL(VeilRenderType.DepthTest.LEQUAL),
        GREATER(VeilRenderType.DepthTest.GREATER),
        NOTEQUAL(VeilRenderType.DepthTest.NOTEQUAL),
        GEQUAL(VeilRenderType.DepthTest.GEQUAL),
        ALWAYS(VeilRenderType.DepthTest.ALWAYS);

        private final VeilRenderType.DepthTest depthTest;

        DepthState(VeilRenderType.DepthTest depthTest) {
            this.depthTest = depthTest;
        }

        public VeilRenderType.DepthTest depthTest() {
            return this.depthTest;
        }
    }
}
