package foundry.veil.mixin.debug.client.profiler;

import foundry.veil.api.client.render.profiler.RenderProfilerCounter;
import foundry.veil.api.client.render.profiler.VeilRenderProfiler;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class GameRendererMixin {

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel()V"))
    public void preRenderLevel(CallbackInfo ci) {
        VeilRenderProfiler.get().push("level", RenderProfilerCounter.STANDARD_GEOMETRY);
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;blitEntityOutline()V"))
    public void preRenderOutline(CallbackInfo ci) {
        VeilRenderProfiler.get().popPush("entity_outline", RenderProfilerCounter.FRAGMENT_SHADER_INVOCATIONS);
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;applyPostEffects()V"))
    public void preRunPostEffect(CallbackInfo ci) {
        VeilRenderProfiler.get().popPush("post", RenderProfilerCounter.FRAGMENT_SHADER_INVOCATIONS);
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;applyPostEffects()V", shift = At.Shift.AFTER))
    public void postRender(CallbackInfo ci) {
        VeilRenderProfiler.get().pop();
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"))
    public void preRenderGui(CallbackInfo ci) {
        VeilRenderProfiler.get().push("hud", RenderProfilerCounter.STANDARD_GEOMETRY);
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V", shift = At.Shift.AFTER))
    public void postRenderGui(CallbackInfo ci) {
        VeilRenderProfiler.get().pop();
    }
}
