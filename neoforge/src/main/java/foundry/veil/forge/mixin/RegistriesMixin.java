package foundry.veil.forge.mixin;

import foundry.veil.api.resource.VeilDynamicRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Registries.class)
public class RegistriesMixin {

    @Inject(method = "registryDirPath", at = @At("HEAD"), cancellable = true)
    private static void veilRegistryPath(ResourceKey<? extends Registry<?>> registryKey, CallbackInfoReturnable<String> cir) {
        if (VeilDynamicRegistry.isLoading(registryKey)) {
            // Keep the vanilla asset layout; tagsDirPath adds its own "tags/" prefix.
            cir.setReturnValue(registryKey.identifier().getPath());
        }
    }
}
