package foundry.veil.mixin.pipeline.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.framegraph.FramePass;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import foundry.veil.api.client.render.CullFrustum;
import foundry.veil.api.client.render.VeilLevelPerspectiveRenderer;
import foundry.veil.api.client.render.VeilRenderBridge;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.compat.SodiumCompat;
import foundry.veil.api.event.VeilRenderLevelStageEvent.Stage;
import foundry.veil.ext.LevelRendererExtension;
import foundry.veil.impl.client.render.pipeline.RenderStageDispatcher;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.SectionPos;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 26.3 port notes:
 * <ul>
 *     <li>The fabulous transparency targets, the world border shader and the rain blend function hooks no longer
 *     exist and were removed.</li>
 *     <li>Block change and level change hooks moved to {@link LevelExtractor}, see {@link PipelineLevelExtractorMixin}.</li>
 * </ul>
 */
@Mixin(value = LevelRenderer.class, priority = 800)
public abstract class PipelineLevelRendererMixin implements LevelRendererExtension {

    @Shadow
    @Final
    private LevelRenderState levelRenderState;

    @Shadow
    @Final
    private ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections;

    @Inject(method = "render", at = @At("HEAD"))
    public void veil$setupLevelCamera(GraphicsResourceAllocator resourceAllocator, boolean renderOutline, CameraRenderState cameraState, GpuBufferSlice terrainFog, Vector4f fogColor, boolean shouldRenderSky, boolean consistentDepthRequired, CallbackInfo ci) {
        Vec3 pos = cameraState.pos;
        VeilRenderSystem.renderer().getCameraMatrices().update(cameraState.projectionMatrix, cameraState.viewRotationMatrix, pos.x, pos.y, pos.z);
    }

    @WrapOperation(method = "addSkyPass", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/framegraph/FramePass;executes(Ljava/lang/Runnable;)V"))
    private void veil$afterSky(FramePass pass, Runnable render, Operation<Void> original) {
        original.call(pass, (Runnable) () -> {
            render.run();
            RenderStageDispatcher.dispatch(Stage.AFTER_SKY, Stage.AFTER_SKY, (LevelRenderer) (Object) this, this.levelRenderState);
        });
    }

    @WrapOperation(method = "addMainPass", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/framegraph/FramePass;executes(Ljava/lang/Runnable;)V"))
    private void veil$afterMain(FramePass pass, Runnable render, Operation<Void> original) {
        original.call(pass, (Runnable) () -> {
            render.run();
            RenderStageDispatcher.dispatch(Stage.AFTER_SOLID_BLOCKS, Stage.AFTER_WEATHER, (LevelRenderer) (Object) this, this.levelRenderState);
        });
    }

    // The frame graph has finished executing, so no vanilla render pass is open here
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;execute(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder$Inspector;)V", shift = At.Shift.AFTER))
    public void veil$drawLights(CallbackInfo ci) {
        if (!VeilLevelPerspectiveRenderer.isRenderingPerspective()) {
            RenderStageDispatcher.dispatch(Stage.AFTER_LEVEL, Stage.AFTER_LEVEL, (LevelRenderer) (Object) this, this.levelRenderState);
            ProfilerFiller profiler = Profiler.get();
            profiler.push("veil_lights");
            if (VeilRenderSystem.drawLights(profiler, VeilRenderSystem.getCullingFrustum(), true)) {
                VeilRenderSystem.compositeLights(profiler);
            }
            profiler.pop();
        }
    }

    @Override
    public CullFrustum veil$getCullFrustum() {
        // Camera#extractRenderState already resolves the captured frustum into the camera cull frustum
        return VeilRenderBridge.create(this.levelRenderState.cameraRenderState.cullFrustum);
    }

    /**
     * 26.3: chunk sections are drawn through {@code ChunkSectionLayer} pipelines inside the level frame graph and can
     * no longer be drawn with an arbitrary {@link RenderType}. This is a documented no-op.
     */
    @Override
    public void veil$drawBlockLayer(RenderType renderType, double x, double y, double z, Matrix4fc frustum, Matrix4fc projection) {
    }

    @Override
    public void veil$markChunksDirty() {
        SodiumCompat sodiumCompat = SodiumCompat.INSTANCE;

        if (sodiumCompat != null) {
            sodiumCompat.markChunksDirty();
        } else {
            LevelExtractor extractor = Minecraft.getInstance().levelExtractor;
            for (SectionRenderDispatcher.RenderSection section : this.visibleSections) {
                long node = section.getSectionNode();
                extractor.setSectionDirty(SectionPos.x(node), SectionPos.y(node), SectionPos.z(node));
            }
        }
    }
}
