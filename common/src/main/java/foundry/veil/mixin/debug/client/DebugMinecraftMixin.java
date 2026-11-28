package foundry.veil.mixin.debug.client;

import foundry.veil.Veil;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(Minecraft.class)
public class DebugMinecraftMixin {

    private static final String GPU_DEBUG_OPTIONS = "Lcom/mojang/renderpearl/api/device/GpuDebugOptions;<init>(IZZZ)V";

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = GPU_DEBUG_OPTIONS), index = 0)
    private int modifyDebugVerbosity(int debugVerbosity) {
        return Veil.DEBUG ? 100 : debugVerbosity;
    }

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = GPU_DEBUG_OPTIONS), index = 1)
    private boolean modifySynchronousDebug(boolean synchronous) {
        return synchronous || Veil.DEBUG;
    }

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = GPU_DEBUG_OPTIONS), index = 2)
    private boolean modifyDebugLabels(boolean labels) {
        return labels || Veil.DEBUG;
    }
}
