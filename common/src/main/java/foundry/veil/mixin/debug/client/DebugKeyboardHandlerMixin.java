package foundry.veil.mixin.debug.client;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Enables the vanilla chunk debug hotkeys (F3 + E/F/M/O/U/V/W) in debug builds. 26.3 removed the F3 + Q help screen,
 * so the hotkeys are no longer listed there.
 */
@Mixin(KeyboardHandler.class)
public abstract class DebugKeyboardHandlerMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    protected abstract boolean handleChunkDebugKeys(KeyEvent event);

    @Inject(method = "handleDebugKeys", at = @At("HEAD"), cancellable = true)
    public void handleChunkDebugKeys(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        Options options = this.minecraft.options;
        // 'l' (smart cull) collides with F3 + L profiling, and V collides with F3 + V dump version
        if (event.shortcutKey() == 108 || options.keyDebugProfiling.matches(event) || options.keyDebugDumpVersion.matches(event)) {
            return;
        }
        if (this.handleChunkDebugKeys(event)) {
            cir.setReturnValue(true);
        }
    }
}
