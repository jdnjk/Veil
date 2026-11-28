package foundry.veil.api.client.necromancer.constraint;

import com.mojang.blaze3d.vertex.PoseStack;
import foundry.veil.api.client.necromancer.Skeleton;
import foundry.veil.api.client.necromancer.SkeletonParent;
import foundry.veil.api.client.render.CachedBufferSource;

public interface Constraint {

    void apply();

    /**
     * Renders debug information for this constraint.
     *
     * @param skeleton      The skeleton the constraint is applied to
     * @param parent        The parent of the skeleton
     * @param pPartialTicks The percentage from last tick to this tick
     * @param poseStack     The current transform
     * @param pBuffer       The buffer source to draw into. Minecraft 26.3 removed {@code MultiBufferSource}, so this is
     *                      Veil's immediate buffer source
     */
    default void renderDebugInfo(Skeleton skeleton, SkeletonParent<?, ?> parent, float pPartialTicks, PoseStack poseStack, CachedBufferSource pBuffer) {
    }
}
