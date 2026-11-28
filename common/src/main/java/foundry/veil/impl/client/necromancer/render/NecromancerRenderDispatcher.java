package foundry.veil.impl.client.necromancer.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import foundry.veil.api.client.necromancer.Skeleton;
import foundry.veil.api.client.necromancer.render.NecromancerRenderer;
import foundry.veil.api.client.necromancer.render.Skin;
import foundry.veil.api.client.render.CachedBufferSource;
import foundry.veil.api.client.render.profiler.VeilRenderProfiler;
import foundry.veil.api.client.render.rendertype.VeilRenderType;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.floats.FloatList;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Matrix4x3f;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * <p>Collects and draws necromancer skins.</p>
 *
 * <p>Since 26.3 entities are <em>submitted</em> before the level frame graph executes, so skins drawn from an entity
 * renderer are always batched and drawn when {@link #end()} is called from the render stage event. Bone and instance
 * data is uploaded into transient GPU memory per draw, so no persistent GPU buffers are owned here.</p>
 */
@ApiStatus.Internal
public class NecromancerRenderDispatcher {

    private static final Batched BATCHED = new Batched();
    private static final Immediate IMMEDIATE = new Immediate();
    private static final int BASE_INSTANCES = 100;

    private static @Nullable ByteBuffer boneData;
    private static @Nullable ByteBuffer immediateInstanceData;

    /**
     * Draws all batched skins and geometry.
     */
    public static void end() {
        BATCHED.end();
        IMMEDIATE.flush();
    }

    public static void delete() {
        BATCHED.clear();
        IMMEDIATE.free();
        if (boneData != null) {
            MemoryUtil.memFree(boneData);
            boneData = null;
        }
        if (immediateInstanceData != null) {
            MemoryUtil.memFree(immediateInstanceData);
            immediateInstanceData = null;
        }
    }

    /**
     * @return The renderer to use from entity renderers. This is always batched in 26.3
     */
    public static NecromancerRenderer getRenderer() {
        return BATCHED;
    }

    /**
     * @return A renderer that draws immediately into the current draw framebuffer. This must not be used while a
     * vanilla render pass is open or before the level frame graph has executed
     */
    public static NecromancerRenderer getImmediateRenderer() {
        return IMMEDIATE;
    }

    private static ByteBuffer getBoneData() {
        if (boneData == null) {
            boneData = MemoryUtil.memCalloc(Skin.BONE_BUFFER_SIZE);
        }
        return boneData;
    }

    private static abstract class RendererImpl implements NecromancerRenderer {

        protected int overlay;
        protected int light;
        protected int r;
        protected int g;
        protected int b;
        protected int a;
        protected final Matrix4f transform = new Matrix4f();
        protected @Nullable CachedBufferSource bufferSource;

        protected RendererImpl() {
            this.reset();
        }

        @Override
        public void setUv1(int u, int v) {
            this.overlay = (v & 15) << 4 | u & 15;
        }

        @Override
        public void setUv2(int u, int v) {
            this.light = (v & 15) << 4 | u & 15;
        }

        @Override
        public void setColor(float r, float g, float b, float a) {
            this.r = (int) (r * 255.0) & 0xFF;
            this.g = (int) (g * 255.0) & 0xFF;
            this.b = (int) (b * 255.0) & 0xFF;
            this.a = (int) (a * 255.0) & 0xFF;
        }

        @Override
        public void setColor(int color) {
            this.r = (color >> 16) & 0xFF;
            this.g = (color >> 8) & 0xFF;
            this.b = color & 0xFF;
            this.a = (color >> 24) & 0xFF;
        }

        @Override
        public void reset() {
            this.overlay = 160;
            this.light = 255;
            this.r = 255;
            this.g = 255;
            this.b = 255;
            this.a = 255;
            this.transform.identity();
        }

        @Override
        public void setTransform(Matrix4fc transform) {
            this.transform.set(transform);
        }

        @Override
        public @NotNull VertexConsumer getBuffer(@NotNull RenderType renderType) {
            if (this.bufferSource == null) {
                this.bufferSource = new CachedBufferSource();
            }
            return this.bufferSource.getBuffer(renderType);
        }

        public void flush() {
            if (this.bufferSource != null) {
                this.bufferSource.endBatch();
            }
        }

        public void free() {
            if (this.bufferSource != null) {
                this.bufferSource.free();
                this.bufferSource = null;
            }
        }

        protected static void putInstance(ByteBuffer buffer, int index, int overlay, int light, int r, int g, int b, int a) {
            int offset = index * Skin.INSTANCE_SIZE;
            buffer.put(offset, (byte) overlay);
            buffer.put(offset + 1, (byte) light);
            buffer.put(offset + 2, (byte) r);
            buffer.put(offset + 3, (byte) g);
            buffer.put(offset + 4, (byte) b);
            buffer.put(offset + 5, (byte) a);
            buffer.put(offset + 6, (byte) 0);
            buffer.put(offset + 7, (byte) 0);
        }
    }

    public static class Immediate extends RendererImpl {

        private final Matrix4x3f affineTransform;

        private Immediate() {
            this.affineTransform = new Matrix4x3f();
        }

        @Override
        public void draw(RenderType renderType, Skeleton skeleton, Skin skin, float partialTicks) {
            RenderSystem.assertOnRenderThread();
            // Keep draw order: anything written into the buffers before this skin is drawn first
            this.flush();

            VeilRenderProfiler profiler = VeilRenderProfiler.get();
            profiler.push("necromancer_draw_immediate_" + VeilRenderType.getName(renderType));
            if (immediateInstanceData == null) {
                immediateInstanceData = MemoryUtil.memAlloc(Skin.INSTANCE_SIZE);
            }
            putInstance(immediateInstanceData, 0, this.overlay, this.light, this.r, this.g, this.b, this.a);
            this.affineTransform.set(this.transform);
            skin.render(renderType, List.of(this.affineTransform), List.of(skeleton), immediateInstanceData, getBoneData(), FloatList.of(partialTicks));
            profiler.pop();
        }
    }

    public static class Batched extends RendererImpl {

        private final Map<BatchKey, SkeletonBatch> skeletonBatches;

        public Batched() {
            this.skeletonBatches = new Object2ObjectLinkedOpenHashMap<>();
        }

        @Override
        public void draw(RenderType renderType, Skeleton skeleton, Skin skin, float partialTicks) {
            SkeletonBatch batch = this.skeletonBatches.computeIfAbsent(new BatchKey(skin, renderType), key -> new SkeletonBatch(key.renderType, key.skin));
            batch.add(this.transform, skeleton, this.overlay, this.light, this.r, this.g, this.b, this.a, partialTicks);
        }

        public void end() {
            RenderSystem.assertOnRenderThread();
            VeilRenderProfiler profiler = VeilRenderProfiler.get();
            try {
                for (SkeletonBatch batch : this.skeletonBatches.values()) {
                    profiler.push("necromancer_draw_batched_" + VeilRenderType.getName(batch.renderType));
                    batch.render();
                    profiler.pop();
                }
            } finally {
                this.clear();
            }
            this.flush();
            this.reset();
        }

        public void clear() {
            this.skeletonBatches.values().forEach(SkeletonBatch::free);
            this.skeletonBatches.clear();
        }
    }

    /**
     * Skins and render types are compared by identity.
     */
    private record BatchKey(Skin skin, RenderType renderType) {
        @Override
        public boolean equals(Object o) {
            return o instanceof BatchKey(Skin otherSkin, RenderType otherType) && this.skin == otherSkin && this.renderType == otherType;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this.skin) * 31 + System.identityHashCode(this.renderType);
        }
    }

    private static class SkeletonBatch {

        private final RenderType renderType;
        private final Skin skin;
        private final List<Matrix4x3f> transforms;
        private final List<Skeleton> skeletons;
        private final FloatList partialTicks;

        private ByteBuffer instancedData;

        private SkeletonBatch(RenderType renderType, Skin skin) {
            this.renderType = renderType;
            this.skin = skin;
            this.transforms = new ObjectArrayList<>();
            this.skeletons = new ObjectArrayList<>();
            this.partialTicks = new FloatArrayList();

            this.instancedData = MemoryUtil.memAlloc(BASE_INSTANCES * Skin.INSTANCE_SIZE); // Save space for 100 instances
        }

        public void add(Matrix4fc transform, Skeleton skeleton, int overlay, int light, int r, int g, int b, int a, float partialTicks) {
            int index = this.skeletons.size();
            if (this.instancedData.capacity() < (index + 1) * Skin.INSTANCE_SIZE) {
                this.instancedData = MemoryUtil.memRealloc(this.instancedData, (int) (this.instancedData.capacity() * 1.5) + Skin.INSTANCE_SIZE);
            }
            RendererImpl.putInstance(this.instancedData, index, overlay, light, r, g, b, a);
            this.transforms.add(new Matrix4x3f().set(transform));
            this.skeletons.add(skeleton);
            this.partialTicks.add(partialTicks);
        }

        public void render() {
            this.skin.render(this.renderType, this.transforms, this.skeletons, Objects.requireNonNull(this.instancedData), getBoneData(), this.partialTicks);
        }

        public void free() {
            if (this.instancedData != null) {
                MemoryUtil.memFree(this.instancedData);
                this.instancedData = null;
            }
        }
    }
}
