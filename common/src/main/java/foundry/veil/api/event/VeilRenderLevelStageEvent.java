package foundry.veil.api.event;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import foundry.veil.api.client.render.CachedBufferSource;
import foundry.veil.api.client.render.MatrixStack;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4fc;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Fired for each render stage to draw arbitrarily to the screen. This is available as a last-resort if {@link VeilRegisterFixedBuffersEvent} doesn't fit the use case.
 *
 * @author Ocelot
 * @see VeilRegisterFixedBuffersEvent
 */
@FunctionalInterface
public interface VeilRenderLevelStageEvent {

    /**
     * Called at a safe boundary after the specified level stage.
     *
     * @param stage            The stage rendering
     * @param levelRenderer    The level renderer instance
     * @param bufferSource     A Veil buffer source that draws to the active framebuffer. The dispatcher flushes
     *                         pending draws at the end of the stage.
     * @param matrixStack      The current render transformations
     * @param frustumMatrix    The current state of view matrix transformations
     * @param projectionMatrix The current projection matrix being used to render
     * @param renderTick       The current tick of rendering
     * @param deltaTracker     The delta time tracker for rendering
     * @param camera           The camera the level is rendered from
     * @param frustum          The view frustum instance
     */
    void onRenderLevelStage(Stage stage, LevelRenderer levelRenderer, CachedBufferSource bufferSource, MatrixStack matrixStack, Matrix4fc frustumMatrix, Matrix4fc projectionMatrix, int renderTick, DeltaTracker deltaTracker, Camera camera, Frustum frustum);

    /**
     * <p>Stages for rendering specific render types.</p>
     *
     * <p>Since Minecraft 26.3 the level is drawn by a frame graph: entities, block entities and particles are
     * <em>submitted</em> up front and drawn by the feature render dispatcher inside the {@code main} pass, which renders
     * the {@code OPAQUE} chunk layer group (solid + cutout) followed by the solid features, then the {@code TRANSLUCENT}
     * group with the translucent features. Listeners always run outside an open vanilla render pass, so the stages map
     * onto 26.3 as follows:</p>
     * <ul>
     *     <li>{@link #AFTER_SKY}: after the {@code sky} pass, before {@code main}</li>
     *     <li>From {@link #AFTER_SOLID_BLOCKS} through {@link #AFTER_WEATHER}: fired in enum order after the
     *         main frame-graph pass closes. Classic transparency and OIT both draw several legacy groups
     *         in one GPU pass and cannot run immediate Veil draws between those groups.</li>
     *     <li>{@link #AFTER_LEVEL}: after the frame graph has executed</li>
     * </ul>
     *
     * @author Ocelot
     */
    enum Stage {
        AFTER_SKY,
        AFTER_SOLID_BLOCKS,
        /**
         * @deprecated Minecraft 26.3 merged cutout-mipped into {@link ChunkSectionLayer#CUTOUT}. This fires together with
         * {@link #AFTER_CUTOUT_BLOCKS} and only exists so existing data files still parse.
         */
        @Deprecated
        AFTER_CUTOUT_MIPPED_BLOCKS,
        AFTER_CUTOUT_BLOCKS,
        AFTER_ENTITIES,
        AFTER_BLOCK_ENTITIES,
        AFTER_TRANSLUCENT_BLOCKS,
        AFTER_TRIPWIRE_BLOCKS,
        AFTER_PARTICLES,
        AFTER_WEATHER,
        AFTER_LEVEL;

        private static final Stage[] VALUES = values();

        public static final Codec<Stage> CODEC = Codec.STRING.flatXmap(name -> {
            for (Stage stage : VALUES) {
                if (stage.getName().equals(name)) {
                    return DataResult.success(stage);
                }
            }
            return DataResult.error(() -> "Unknown render stage: " + name + ". Valid stages: " + Arrays.stream(VALUES).map(Stage::getName).collect(Collectors.joining(", ")));
        }, stage -> DataResult.success(stage.getName()));

        private final String name;

        Stage() {
            this.name = this.name().toLowerCase(Locale.ROOT);
        }

        /**
         * @return The name of this render stage
         */
        public String getName() {
            return this.name;
        }
    }
}
