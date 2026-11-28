package foundry.veil.forge.event;

import foundry.veil.api.event.VeilRegisterFixedBuffersEvent;
import foundry.veil.api.event.VeilRenderLevelStageEvent;
import foundry.veil.platform.VeilEventPlatform;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.neoforged.bus.api.Event;
import net.neoforged.fml.event.IModBusEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;

/**
 * <p>Registers custom fixed render operand buffers.</p>
 * <p>Use {@link RenderLevelStageEvent} or {@link VeilEventPlatform#onVeilRenderLevelStage(VeilRenderLevelStageEvent)}  to listen to level stage render events on Forge.</p>
 *
 * @author Ocelot
 * @see VeilRegisterFixedBuffersEvent
 */
public class ForgeVeilRegisterFixedBuffersEvent extends Event implements IModBusEvent {

    private final VeilRegisterFixedBuffersEvent.Registry registry;

    public ForgeVeilRegisterFixedBuffersEvent(VeilRegisterFixedBuffersEvent.Registry registry) {
        this.registry = registry;
    }

    /**
     * Registers a fixed render operand.
     *
     * @param stage      The stage the buffer should be finished after or <code>null</code> to do it manually
     * @param renderType The render operand to finish
     */
    public void register(@Nullable VeilRenderLevelStageEvent.Stage stage, RenderType renderType) {
        this.registry.registerFixedBuffer(stage, renderType);
    }
}
