package foundry.veil.mixin.gpu;

import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import foundry.veil.impl.client.render.gpu.ExtendedGraphicsPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

@Mixin(VulkanFeatureSets.class)
public abstract class VulkanFeatureSetsMixin {
    @Inject(method = "optionalFeatureSets", at = @At("RETURN"))
    private static void veil$enableGraphicsStages(CallbackInfoReturnable<Set<FeatureSet>> ci) {
        ci.getReturnValue().add(ExtendedGraphicsPipeline.GEOMETRY);
        ci.getReturnValue().add(ExtendedGraphicsPipeline.TESSELLATION);
        ci.getReturnValue().add(ExtendedGraphicsPipeline.VERTEX_STORES);
        ci.getReturnValue().add(ExtendedGraphicsPipeline.FRAGMENT_STORES);
    }
}
