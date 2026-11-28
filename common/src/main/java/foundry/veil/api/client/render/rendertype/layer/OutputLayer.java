package foundry.veil.api.client.render.rendertype.layer;

import com.mojang.serialization.MapCodec;
import foundry.veil.api.client.registry.RenderTypeLayerRegistry;
import foundry.veil.api.client.render.VeilRenderBridge;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.framebuffer.VeilFramebuffers;
import foundry.veil.api.client.render.rendertype.VeilRenderTypeBuilder;
import net.minecraft.resources.Identifier;

public record OutputLayer(LayerTemplateValue<Identifier> framebufferId) implements RenderTypeLayer {

    public static final MapCodec<OutputLayer> CODEC = LayerTemplateValue.LOCATION_CODEC
            .fieldOf("framebuffer")
            .xmap(OutputLayer::new, OutputLayer::framebufferId);

    @Override
    public void addShard(VeilRenderTypeBuilder builder, Object... params) {
        // Render targets are selected by the render pass in Minecraft 26.3, so the framebuffer id is not part of the
        // render type any more.
    }

    @Override
    public RenderTypeLayerRegistry.LayerType<?> getType() {
        return RenderTypeLayerRegistry.OUTPUT.get();
    }
}
