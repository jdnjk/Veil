package foundry.veil.mixin.necromancer.client;

import foundry.veil.api.client.necromancer.SkeletonParent;
import foundry.veil.api.client.necromancer.animation.Animator;
import foundry.veil.api.client.necromancer.render.NecromancerEntityRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class NecromancerClientLevelMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    public abstract Iterable<Entity> entitiesForRendering();

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Inject(method = "addEntity", at = @At("TAIL"))
    private void addEntity(Entity entity, CallbackInfo ci) {
        Object renderer = this.minecraft.getEntityRenderDispatcher().getRenderer(entity);
        if (renderer instanceof NecromancerEntityRenderer necromancerRenderer) {
            necromancerRenderer.setupEntity(entity);
        }
    }

    // 26.3: LevelRenderer#tick no longer exists, so animators are ticked alongside client entities
    @SuppressWarnings("rawtypes")
    @Inject(method = "tickEntities", at = @At("HEAD"))
    private void veil$tickAnimators(CallbackInfo ci) {
        // TODO separate list
        for (Entity entity : this.entitiesForRendering()) {
            if (entity instanceof SkeletonParent parent) {
                Animator animator = parent.getAnimator();
                if (animator != null) {
                    animator.tick();
                }
            }
        }
    }
}
