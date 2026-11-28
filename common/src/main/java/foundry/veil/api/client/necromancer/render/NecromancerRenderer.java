package foundry.veil.api.client.necromancer.render;

import foundry.veil.api.client.necromancer.Skeleton;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4fc;

/**
 * Draws necromancer skins and arbitrary geometry.
 *
 * <p>Minecraft 26.3 removed {@code MultiBufferSource}. Geometry written into {@link #getBuffer(RenderType)} is buffered
 * and drawn together with the skins when the renderer is flushed.</p>
 */
public interface NecromancerRenderer {

    /**
     * Retrieves a buffer to draw arbitrary geometry into with the specified render type.
     *
     * @param renderType The render type to draw with
     * @return A vertex consumer for that render type
     */
    VertexConsumer getBuffer(RenderType renderType);

    void setUv1(int u, int v);

    void setUv2(int u, int v);

    void setColor(float r, float g, float b, float a);

    void setColor(int color);

    void setTransform(Matrix4fc transform);

    default void setLight(int packedLight) {
        this.setUv2(packedLight >> 4 & 65535, packedLight >> 20 & 65535);
    }

    default void setOverlay(int packedOverlay) {
        this.setUv1(packedOverlay & 65535, packedOverlay >>> 16);
    }

    /**
     * Fully resets the renderer state to default.
     */
    void reset();

    /**
     * Queues the specified skeleton with the specified skin to be rendered.
     *
     * @param skeleton The skeleton to draw the skin with
     * @param skin     The skin to draw
     */
    void draw(RenderType renderType, Skeleton skeleton, Skin skin, float partialTicks);
}
