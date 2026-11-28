package foundry.veil.impl.client.render.pipeline;

import com.mojang.blaze3d.vertex.PoseStack;
import foundry.veil.api.client.render.CachedBufferSource;
import foundry.veil.api.client.render.VeilLevelPerspectiveRenderer;
import foundry.veil.api.client.render.VeilRenderBridge;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.event.VeilRenderLevelStageEvent;
import foundry.veil.api.event.VeilRenderLevelStageEvent.Stage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.util.profiling.Profiler;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

@ApiStatus.Internal
public final class RenderStageDispatcher {
    private static final Stage[] STAGES = Stage.values();
    private static final CopyOnWriteArrayList<VeilRenderLevelStageEvent> LISTENERS = new CopyOnWriteArrayList<>();
    private static final EnumMap<Stage, Set<RenderType>> FIXED_TYPES = new EnumMap<>(Stage.class);
    private static final CachedBufferSource EVENT_BUFFERS = new CachedBufferSource();
    private static final CachedBufferSource FIXED_BUFFERS = new CachedBufferSource();

    private RenderStageDispatcher() {
    }

    public static void addListener(VeilRenderLevelStageEvent listener) {
        LISTENERS.add(listener);
    }

    public static void registerFixedBuffer(@Nullable Stage stage, RenderType type) {
        if (stage != null) {
            FIXED_TYPES.computeIfAbsent(stage, key -> new LinkedHashSet<>()).add(type);
        }
    }

    public static CachedBufferSource fixedBuffers() {
        return FIXED_BUFFERS;
    }

    public static void free() {
        EVENT_BUFFERS.free();
        FIXED_BUFFERS.free();
    }

    public static void dispatch(Stage first, Stage last, LevelRenderer renderer, LevelRenderState state) {
        if (VeilLevelPerspectiveRenderer.isRenderingPerspective()) {
            return; // Do not consume queued batches or post-process the main scene from an offscreen view.
        }
        var minecraft = Minecraft.getInstance();
        var camera = minecraft.gameRenderer.mainCamera();
        var cameraState = state.cameraRenderState;
        var deltaTracker = minecraft.getDeltaTracker();
        var profiler = Profiler.get();
        for (int i = first.ordinal(); i <= last.ordinal(); i++) {
            Stage stage = STAGES[i];
            profiler.push(stage.getName());
            try {
                var matrices = VeilRenderBridge.create(new PoseStack());
                for (var listener : LISTENERS) {
                    listener.onRenderLevelStage(stage, renderer, EVENT_BUFFERS, matrices, cameraState.viewRotationMatrix,
                            cameraState.projectionMatrix, (int) state.gameTime, deltaTracker, camera, cameraState.cullFrustum);
                }
                EVENT_BUFFERS.endBatch();
                Set<RenderType> types = FIXED_TYPES.get(stage);
                if (types != null) {
                    for (RenderType type : types) {
                        FIXED_BUFFERS.endBatch(type);
                    }
                }
                VeilRenderSystem.renderPost(stage);
            } catch (RuntimeException | Error e) {
                EVENT_BUFFERS.free();
                FIXED_BUFFERS.free();
                throw e;
            } finally {
                profiler.pop();
            }
        }
    }
}
