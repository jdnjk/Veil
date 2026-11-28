package foundry.veil;

import foundry.veil.api.client.registry.*;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.quasar.data.ParticleModuleTypeRegistry;
import foundry.veil.api.quasar.data.QuasarParticles;
import foundry.veil.api.quasar.registry.EmitterShapeRegistry;
import foundry.veil.api.quasar.registry.RenderStyleRegistry;
import foundry.veil.impl.client.imgui.VeilImGuiCompat;
import foundry.veil.impl.client.render.dynamicbuffer.DynamicBufferManager;
import foundry.veil.impl.client.render.dynamicbuffer.DynamicBufferShard;
import foundry.veil.impl.client.render.pipeline.RenderStageDispatcher;
import foundry.veil.impl.flare.FlareManager;
import foundry.veil.impl.quasar.QuasarParticleHandler;
import foundry.veil.impl.resource.VeilResourceManagerImpl;
import foundry.veil.platform.VeilClientPlatform;
import foundry.veil.platform.VeilEventPlatform;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.ApiStatus;

import java.util.ServiceLoader;

@ApiStatus.Internal
public class VeilClient {

    private static final VeilClientPlatform PLATFORM = ServiceLoader.load(VeilClientPlatform.class).findFirst().orElseThrow(() -> new RuntimeException("Veil expected client platform implementation"));
    private static final VeilResourceManagerImpl RESOURCE_MANAGER = new VeilResourceManagerImpl();

    public static void init() {
        VeilRenderSystem.bootstrap();
        QuasarParticleHandler.init();
        QuasarParticles.bootstrap();
        FlareManager.bootstrap();

        VeilEventPlatform.INSTANCE.onFreeNativeResources(() -> {
            RenderStageDispatcher.free();
            VeilRenderSystem.close();
            RESOURCE_MANAGER.free();
        });
        VeilEventPlatform.INSTANCE.onVeilRendererAvailable(renderer -> {
            RESOURCE_MANAGER.addVeilLoaders(renderer);
            RenderStyleRegistry.initRenderStyles();
//            glEnable(GL_DEPTH_CLAMP); // TODO add config option
        });

        if (Veil.IMGUIMC) {
            VeilImGuiCompat.load();
        }

        // Minecraft 26.3 renders every level render type into the main target (the fabulous translucent, particle,
        // weather, cloud and item entity targets were replaced by order-independent transparency), so only the main
        // dynamic buffer wrapper is left. Outline render types draw into the entity outline target instead.
        DynamicBufferShard mainShard = new DynamicBufferShard(DynamicBufferManager.MAIN_WRAPPER, () -> Minecraft.getInstance().gameRenderer.mainRenderTarget());
        RenderTypeShardRegistry.addGenericShard(renderType -> !renderType.isOutline(), RenderTypeShardRegistry.Shard.of(mainShard::setupRenderState, mainShard::clearRenderState));

        PostPipelineStageRegistry.bootstrap();
        LightTypeRegistry.bootstrap();
        RenderTypeLayerRegistry.bootstrap();
        VeilShaderBufferRegistry.bootstrap();
        VeilResourceEditorRegistry.bootstrap();
        EmitterShapeRegistry.bootstrap();
        RenderStyleRegistry.bootstrap();
        ParticleModuleTypeRegistry.bootstrap();
        PropertyRegistry.bootstrap();
        PropertyModifierRegistry.bootstrap();
    }

    public static VeilClientPlatform clientPlatform() {
        return PLATFORM;
    }

    public static VeilResourceManagerImpl resourceManager() {
        return RESOURCE_MANAGER;
    }
}
