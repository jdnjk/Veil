package foundry.veil.mixin.screenshake.client;

import foundry.veil.api.client.render.VeilRenderSystem;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ticks the screen shake. The camera offset itself is applied in {@link ScreenShakeCameraMixin}.
 */
@Mixin(GameRenderer.class)
public class ScreenShakeGameRendererMixin {

    @Inject(method = "tick", at = @At("HEAD"))
    private void veil$tickScreenShake(CallbackInfo ci) {
        VeilRenderSystem.renderer().getScreenShakeManager().tick();
    }
}
