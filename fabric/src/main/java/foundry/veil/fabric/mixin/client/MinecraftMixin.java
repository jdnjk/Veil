package foundry.veil.fabric.mixin.client;

import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.Veil;
import foundry.veil.impl.VeilReloadListeners;
import foundry.veil.impl.client.render.pipeline.RenderStageDispatcher;
import foundry.veil.fabric.event.FabricVeilRenderLevelStageEvent;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.reloader.ResourceReloaderKeys;
import net.minecraft.server.packs.PackType;
import foundry.veil.fabric.event.FabricFreeNativeResourcesEvent;
import foundry.veil.fabric.event.FabricVeilRegisterFixedBuffersEvent;
import foundry.veil.fabric.event.FabricVeilRendererAvailableEvent;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftMixin {

    @Inject(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/packs/resources/ReloadableResourceManager;createReload(Ljava/util/concurrent/Executor;Ljava/util/concurrent/Executor;Ljava/util/concurrent/CompletableFuture;Ljava/util/List;)Lnet/minecraft/server/packs/resources/ReloadInstance;"))
    public void init(CallbackInfo ci) {
        VeilRenderSystem.init();
        final ResourceLoader resources = ResourceLoader.get(PackType.CLIENT_RESOURCES);
        VeilRenderSystem.renderer().registerReloadListeners(resources::registerReloadListener);
        resources.addListenerOrdering(Veil.veilPath("shader_injections"), Veil.veilPath("shaders"));
        resources.addListenerOrdering(Veil.veilPath("shaders"), ResourceReloaderKeys.BEFORE_VANILLA);
        VeilReloadListeners.registerListeners((type, id, listener) -> ResourceLoader.get(type).registerReloadListener(Veil.veilPath(id), listener));
        RenderStageDispatcher.addListener(FabricVeilRenderLevelStageEvent.EVENT.invoker());
        FabricVeilRendererAvailableEvent.EVENT.invoker().onVeilRendererAvailable(VeilRenderSystem.renderer());
        FabricVeilRegisterFixedBuffersEvent.EVENT.invoker().onRegisterFixedBuffers(RenderStageDispatcher::registerFixedBuffer);
    }

    @Inject(method = "close", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;close()V"))
    public void close(CallbackInfo ci) {
        FabricFreeNativeResourcesEvent.EVENT.invoker().onFree();
    }
}
