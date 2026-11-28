package foundry.veil.api.client.render.rendertype.layer;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import foundry.veil.api.client.registry.RenderTypeLayerRegistry;
import foundry.veil.api.client.render.rendertype.VeilRenderType;
import foundry.veil.api.client.render.rendertype.VeilRenderTypeBuilder;

public record WriteMaskLayer(boolean color, boolean depth) implements RenderTypeLayer {

    public static final MapCodec<WriteMaskLayer> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("color", true).forGetter(WriteMaskLayer::color),
            Codec.BOOL.optionalFieldOf("depth", true).forGetter(WriteMaskLayer::depth)
    ).apply(instance, WriteMaskLayer::new));

    @Override
    public void addShard(VeilRenderTypeBuilder builder, Object... params) {
        VeilRenderType.WriteMask mask;
        if (this.color && this.depth) {
            mask = VeilRenderType.WriteMask.COLOR_DEPTH;
        } else if (this.color) {
            mask = VeilRenderType.WriteMask.COLOR;
        } else if (this.depth) {
            mask = VeilRenderType.WriteMask.DEPTH;
        } else {
            mask = VeilRenderType.WriteMask.NONE;
        }
        builder.writeMask(mask);
    }

    @Override
    public RenderTypeLayerRegistry.LayerType<?> getType() {
        return RenderTypeLayerRegistry.WRITE_MASK.get();
    }
}
