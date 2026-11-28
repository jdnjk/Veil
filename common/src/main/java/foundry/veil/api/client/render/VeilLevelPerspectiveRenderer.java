package foundry.veil.api.client.render;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import foundry.veil.Veil;
import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import foundry.veil.api.client.render.framebuffer.FramebufferStack;
import foundry.veil.ext.RenderTargetExtension;
import foundry.veil.impl.client.necromancer.render.NecromancerRenderDispatcher;
import foundry.veil.impl.client.render.perspective.LevelPerspectiveCamera;
import foundry.veil.mixin.perspective.accessor.GameRendererAccessor;
import foundry.veil.mixin.perspective.accessor.LevelRendererAccessor;
import foundry.veil.mixin.perspective.accessor.LevelExtractorAccessor;
import foundry.veil.mixin.perspective.accessor.ViewAreaAccessor;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionfc;
import org.joml.Vector3dc;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Renders the level from different perspectives.
 *
 * @author Ocelot
 */
public final class VeilLevelPerspectiveRenderer {

    private static final LevelPerspectiveCamera CAMERA = new LevelPerspectiveCamera();
    private static final Identifier TARGET_SCOPE = Veil.veilPath("perspective");
    private static final LevelRenderState LEVEL_STATE = new LevelRenderState();
    private static final ObjectArrayList<SectionRenderDispatcher.RenderSection> SECTIONS = new ObjectArrayList<>();
    private static final Matrix4f VIEW = new Matrix4f();
    private static final AtomicInteger ID = new AtomicInteger();

    private static final CameraMatrices BACKUP_CAMERA_MATRICES = new CameraMatrices();
    private static final Matrix4f BACKUP_MODEL_VIEW = new Matrix4f();

    private static boolean renderingPerspective = false;

    private VeilLevelPerspectiveRenderer() {
    }

    /**
     * Renders the level from another POV, outside vanilla's level render and any open render pass.
     *
     * @param framebuffer       The framebuffer to draw into
     * @param modelView         The base modelview matrix
     * @param projection        The projection matrix
     * @param cameraPosition    The position of the camera
     * @param cameraOrientation The orientation of the camera
     * @param renderDistance    The chunk render distance
     * @param deltaTracker      The delta tracker instance
     * @param drawLights        Whether to draw lights to the scene after
     * @return The full framebuffer including dynamic buffers. This framebuffer is owned by the render system
     */
    public static AdvancedFbo render(AdvancedFbo framebuffer, Matrix4fc modelView, Matrix4fc projection, Vector3dc cameraPosition, Quaternionfc cameraOrientation, float renderDistance, DeltaTracker deltaTracker, boolean drawLights) {
        return render(framebuffer, Minecraft.getInstance().getCameraEntity(), modelView, projection, cameraPosition, cameraOrientation, renderDistance, deltaTracker, drawLights);
    }

    /**
     * Renders the level from another POV, outside vanilla's level render and any open render pass.
     *
     * @param framebuffer       The framebuffer to draw into
     * @param cameraEntity      The entity to draw the camera in relation to. If unsure use {@link #render(AdvancedFbo, Matrix4fc, Matrix4fc, Vector3dc, Quaternionfc, float, DeltaTracker, boolean)}
     * @param modelView         The base modelview matrix
     * @param projection        The projection matrix
     * @param cameraPosition    The position of the camera
     * @param cameraOrientation The orientation of the camera
     * @param renderDistance    The chunk render distance
     * @param deltaTracker      The delta tracker instance
     * @param drawLights        Whether to draw lights to the scene after
     * @return The full framebuffer including dynamic buffers. This framebuffer is owned by the render system
     */
    public static AdvancedFbo render(AdvancedFbo framebuffer, @Nullable Entity cameraEntity, Matrix4fc modelView, Matrix4fc projection, Vector3dc cameraPosition, Quaternionfc cameraOrientation, float renderDistance, DeltaTracker deltaTracker, boolean drawLights) {
        if (renderingPerspective) {
            return framebuffer;
        }
        RenderSystem.assertOnRenderThread();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return framebuffer;
        }
        if (RenderSystem.isRenderingLevel) {
            throw new IllegalStateException("Cannot render an alternate perspective while the level renderer is drawing");
        }
        var device = RenderSystem.getDevice();
        var encoder = (FrontendCommandEncoder) device.createCommandEncoder();
        if (encoder.isInRenderPass()) {
            throw new IllegalStateException("Cannot render an alternate perspective inside a render pass");
        }
        if (!framebuffer.hasColorAttachment(0) || !framebuffer.hasDepthAttachment()) {
            throw new IllegalArgumentException("A perspective framebuffer needs color and depth attachments");
        }

        var level = minecraft.level;
        GameRenderer gameRenderer = minecraft.gameRenderer;
        GameRendererAccessor game = (GameRendererAccessor) gameRenderer;
        LevelRenderer renderer = minecraft.levelRenderer;
        LevelRendererAccessor rendererAccess = (LevelRendererAccessor) renderer;
        LevelExtractorAccessor extractor = (LevelExtractorAccessor) minecraft.levelExtractor;
        var target = (RenderTargetExtension) gameRenderer.mainRenderTarget();
        var previousTarget = target.veil$getWrapper();
        var previousState = rendererAccess.veil$getLevelRenderState();
        var previousSections = renderer.visibleSections();
        boolean previousOutline = rendererAccess.veil$getCurrentFrameRendersEntityOutline();
        var previousProjection = RenderSystem.getProjectionMatrixBuffer();
        var previousProjectionType = RenderSystem.getProjectionType();
        var previousFog = RenderSystem.getShaderFog();
        var previousLights = RenderSystem.getShaderLights();
        CameraMatrices matrices = VeilRenderSystem.renderer().getCameraMatrices();
        matrices.backup(BACKUP_CAMERA_MATRICES);
        var modelViewStack = RenderSystem.getModelViewStack();
        BACKUP_MODEL_VIEW.set(modelViewStack);

        FramebufferStack.push(TARGET_SCOPE);
        renderingPerspective = true;
        ID.incrementAndGet();
        try {
            LEVEL_STATE.reset();
            Camera mainCamera = gameRenderer.mainCamera();
            int distance = Math.max(1, (int) Math.ceil(renderDistance));
            CAMERA.setup(cameraPosition, cameraEntity != null ? cameraEntity : minecraft.player, level, cameraOrientation,
                    distance * 64.0F, mainCamera.getFov(), framebuffer.getWidth(), framebuffer.getHeight());
            Vec3 pos = CAMERA.position();
            CAMERA.getViewRotationMatrix(VIEW).mulLocal(modelView);
            CameraRenderState cameraState = LEVEL_STATE.cameraRenderState;
            Frustum frustum = new Frustum(VIEW, cameraState.projectionMatrix.set(projection));
            frustum.prepare(pos.x, pos.y, pos.z);
            CAMERA.setFrustum(frustum);

            CAMERA.extractRenderState(cameraState, deltaTracker);
            cameraState.isFirstPerson = false;
            cameraState.projectionMatrix.set(projection);
            cameraState.viewRotationMatrix.set(VIEW);
            cameraState.fogType = CAMERA.getFluidInCamera();
            FogRenderer fogRenderer = game.veil$getFogRenderer();
            FogData fog = fogRenderer.setupFog(CAMERA, distance, deltaTracker, 0.0F, level);
            cameraState.fogData = fog;
            LEVEL_STATE.gameTime = level.getGameTime();
            float ticks = deltaTracker.getGameTimeDeltaPartialTick(false);
            LEVEL_STATE.worldPartialTicks = ticks;
            LEVEL_STATE.shouldUseMultiDrawIndirectForTerrain = previousState.shouldUseMultiDrawIndirectForTerrain;
            // The shared outline target belongs to the main view.
            LEVEL_STATE.shouldShowEntityOutlines = false;

            collectSections(renderer.viewArea(), frustum, pos, distance);
            rendererAccess.veil$setVisibleSections(SECTIONS);
            rendererAccess.veil$setLevelRenderState(LEVEL_STATE);
            renderer.blockEntityRenderDispatcher().prepare(pos);
            renderer.entityRenderDispatcher().prepare(CAMERA, null);
            extractor.veil$extractVisibleEntities(CAMERA, frustum, deltaTracker, LEVEL_STATE);
            extractor.veil$extractVisibleBlockEntities(CAMERA, ticks, LEVEL_STATE);
            extractor.veil$extractBlockDestroyAnimation(CAMERA, LEVEL_STATE);
            renderer.weatherEffectRenderer().extractRenderState(level, ticks, pos, LEVEL_STATE.weatherRenderState);
            var sky = renderer.skyRenderer();
            if (sky != null) {
                sky.extractRenderState(level, ticks, CAMERA, LEVEL_STATE.skyRenderState);
            }
            renderer.worldBorderRenderer().extract(level.getWorldBorder(), ticks, pos, distance * 16.0, LEVEL_STATE.worldBorderRenderState);
            minecraft.particleEngine.extract(LEVEL_STATE.particlesRenderState, new Frustum(frustum).offset(-3.0F), CAMERA, ticks);
            LEVEL_STATE.cloudColor = ARGB.colorFromVector4f(CAMERA.attributeProbe().getValue(EnvironmentAttributes.CLOUD_COLOR, ticks));
            LEVEL_STATE.cloudHeight = CAMERA.attributeProbe().getValue(EnvironmentAttributes.CLOUD_HEIGHT, ticks);

            var memory = encoder.transientMemory();
            long alignment = device.getDeviceInfo().limits().minUniformOffsetAlignment();
            GpuBufferSlice fogSlice;
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var projectionData = Std140Builder.onStack(stack, RenderSystem.PROJECTION_MATRIX_UBO_SIZE)
                        .putMat4f(projection).get();
                RenderSystem.setProjectionMatrix(memory.uploadGpu(projectionData, alignment, GpuBuffer.USAGE_UNIFORM), ProjectionType.PERSPECTIVE);
                fogSlice = fogRenderer.getBuffer(FogRenderer.FogMode.NONE);
                if (!fogSlice.equals(fogRenderer.getBuffer(FogRenderer.FogMode.WORLD))) {
                    var fogData = Std140Builder.onStack(stack, FogRenderer.FOG_UBO_SIZE)
                            .putVec4(fog.color).putFloat(fog.environmentalStart).putFloat(fog.environmentalEnd)
                            .putFloat(fog.renderDistanceStart).putFloat(fog.renderDistanceEnd).putFloat(fog.skyEnd).putFloat(fog.cloudEnd).get();
                    fogSlice = memory.uploadGpu(fogData, alignment, GpuBuffer.USAGE_UNIFORM);
                }
            }

            AdvancedFbo drawTarget = VeilRenderSystem.renderer().getDynamicBufferManger().getDynamicFbo(framebuffer);
            drawTarget.bind(true);
            target.veil$setWrapper(drawTarget);
            modelViewStack.identity();
            renderer.render(game.veil$getResourcePool(), false, cameraState, fogSlice, fog.color, sky != null, false);
            NecromancerRenderDispatcher.end();
            if (drawLights) {
                ProfilerFiller profiler = Profiler.get();
                if (VeilRenderSystem.drawLights(profiler, VeilRenderSystem.getCullingFrustum(), true)) {
                    VeilRenderSystem.compositeLights(profiler);
                }
            }
            return drawTarget;
        } finally {
            RenderSystem.isRenderingLevel = false;
            modelViewStack.set(BACKUP_MODEL_VIEW);
            RenderSystem.setProjectionMatrix(previousProjection, previousProjectionType);
            RenderSystem.setShaderFog(previousFog);
            RenderSystem.setShaderLights(previousLights);
            matrices.restore(BACKUP_CAMERA_MATRICES);
            rendererAccess.veil$setVisibleSections(previousSections);
            rendererAccess.veil$setLevelRenderState(previousState);
            rendererAccess.veil$setCurrentFrameRendersEntityOutline(previousOutline);
            renderer.blockEntityRenderDispatcher().prepare(gameRenderer.mainCamera().position());
            renderer.entityRenderDispatcher().prepare(gameRenderer.mainCamera(), minecraft.crosshairPickEntity);
            target.veil$setWrapper(previousTarget);
            FramebufferStack.pop(TARGET_SCOPE);
            SECTIONS.clear();
            CAMERA.reset();
            LEVEL_STATE.reset();
            renderingPerspective = false;
        }
    }

    private static void collectSections(@Nullable ViewArea viewArea, Frustum frustum, Vec3 pos, int distance) {
        if (viewArea == null) {
            return;
        }
        double range = distance * 16.0;
        double minX = pos.x - range, maxX = pos.x + range;
        double minZ = pos.z - range, maxZ = pos.z + range;
        ((ViewAreaAccessor) viewArea).veil$getSections().forEach(section -> {
            if (section.getSectionMesh() == CompiledSectionMesh.UNCOMPILED) {
                return;
            }
            var bounds = section.getBoundingBox();
            if (bounds.maxX >= minX && bounds.minX <= maxX && bounds.maxZ >= minZ && bounds.minZ <= maxZ && frustum.isVisible(bounds)) {
                SECTIONS.add(section);
            }
        });
    }

    /**
     * @return Whether a perspective is being rendered
     */
    public static boolean isRenderingPerspective() {
        return renderingPerspective;
    }

    @ApiStatus.Internal
    public static int getID() {
        return ID.get();
    }
}
