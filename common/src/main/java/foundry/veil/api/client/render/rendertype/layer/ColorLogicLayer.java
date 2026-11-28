package foundry.veil.api.client.render.rendertype.layer;

import com.mojang.serialization.MapCodec;
import foundry.veil.api.client.registry.RenderTypeLayerRegistry;
import foundry.veil.api.client.render.rendertype.VeilRenderTypeBuilder;

/**
 * Configures the colour logic operation of a render type.
 *
 * <p>Logic ops are not part of a Minecraft 26.3 render pipeline, so this layer is kept for data pack compatibility and
 * has no effect.</p>
 */
public record ColorLogicLayer(LayerTemplateValue<LogicOp> operation) implements RenderTypeLayer {

    public static final MapCodec<ColorLogicLayer> CODEC = LayerTemplateValue.enumCodec(LogicOp.class)
            .fieldOf("operation")
            .xmap(ColorLogicLayer::new, ColorLogicLayer::operation);

    @Override
    public void addShard(VeilRenderTypeBuilder builder, Object... params) {
        // Logic ops are not part of a Minecraft 26.3 render pipeline
    }

    @Override
    public RenderTypeLayerRegistry.LayerType<?> getType() {
        return RenderTypeLayerRegistry.COLOR_LOGIC.get();
    }

    /**
     * The OpenGL colour logic operations.
     */
    public enum LogicOp {
        CLEAR,
        AND,
        AND_REVERSE,
        COPY,
        AND_INVERTED,
        NOOP,
        XOR,
        OR,
        NOR,
        EQUIV,
        INVERT,
        OR_REVERSE,
        COPY_INVERTED,
        OR_INVERTED,
        NAND,
        SET
    }
}
