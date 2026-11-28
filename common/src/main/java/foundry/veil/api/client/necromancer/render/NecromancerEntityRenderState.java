package foundry.veil.api.client.necromancer.render;

import foundry.veil.api.client.necromancer.Skeleton;
import foundry.veil.api.client.necromancer.SkeletonParent;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/**
 * Render state for necromancer entities.
 *
 * <p>Necromancer layers query the entity directly (for skins, render types and the animated skeleton), so unlike
 * vanilla render states this keeps a reference to the entity. It is only valid for the frame it was extracted in.</p>
 *
 * @param <P> The entity to render
 * @param <S> The skeleton for the entity
 */
public class NecromancerEntityRenderState<P extends Entity & SkeletonParent<P, S>, S extends Skeleton> extends EntityRenderState {

    /**
     * The entity being rendered.
     */
    public @Nullable P entity;
    /**
     * The skeleton of the entity at extraction time.
     */
    public @Nullable S skeleton;
    /**
     * The percentage from last tick to this tick.
     */
    public float partialTicks;
}
