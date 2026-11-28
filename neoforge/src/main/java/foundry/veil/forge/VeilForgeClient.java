package foundry.veil.forge;

import foundry.veil.Veil;
import foundry.veil.VeilClient;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.forge.event.ForgeVeilRegisterFixedBuffersEvent;
import foundry.veil.forge.event.ForgeVeilRendererAvailableEvent;
import foundry.veil.impl.VeilReloadListeners;
import foundry.veil.impl.client.imgui.VeilImGuiCompat;
import foundry.veil.impl.client.render.pipeline.RenderStageDispatcher;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.resources.VanillaClientListeners;
import org.jetbrains.annotations.ApiStatus;

@ApiStatus.Internal
@Mod(value = Veil.MODID, dist = Dist.CLIENT)
public class VeilForgeClient {

    public VeilForgeClient(IEventBus modEventBus) {
        VeilClient.init();

        modEventBus.addListener(VeilForgeClient::registerKeys);
        modEventBus.addListener(VeilForgeClient::registerListeners);
    }

    private static void registerListeners(AddClientReloadListenersEvent event) {
        VeilRenderSystem.init();
        VeilRenderSystem.renderer().registerReloadListeners(event::addListener);
        event.addDependency(Veil.veilPath("shader_injections"), Veil.veilPath("shaders"));
        event.addDependency(Veil.veilPath("shaders"), VanillaClientListeners.SHADERS);
        VeilReloadListeners.registerListeners((type, id, listener) -> event.addListener(Veil.veilPath(id), listener));
        ModLoader.postEvent(new ForgeVeilRendererAvailableEvent(VeilRenderSystem.renderer()));
        ModLoader.postEvent(new ForgeVeilRegisterFixedBuffersEvent(RenderStageDispatcher::registerFixedBuffer));
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        if (Veil.IMGUIMC) {
            event.registerCategory(VeilImGuiCompat.KEY_CATEGORY);
            event.register(VeilImGuiCompat.EDITOR_KEY);
        }
    }
}
