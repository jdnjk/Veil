package foundry.veil.api.client.render.light.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import foundry.veil.Veil;
import foundry.veil.api.client.render.CullFrustum;
import foundry.veil.api.client.render.MatrixStack;
import foundry.veil.api.client.render.VeilRenderBridge;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.InstancedLightData;
import foundry.veil.api.client.render.light.LightGuideProvider;
import foundry.veil.api.client.render.light.data.LightData;
import foundry.veil.api.client.render.vertex.VertexArray;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import foundry.veil.impl.client.editor.LightInspector;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;


/**
 * Draws lights as instanced quads in the scene.
 *
 * @param <T> The type of lights to render
 * @author Ocelot
 */
public abstract class InstancedLightRenderer<T extends LightData & InstancedLightData> implements InscatteringLightRenderer<T> {

    protected final int lightSize;
    protected int maxLights;

    private final List<LightHandle> lights;
    private final List<LightHandle> culledLights;
    private List<LightHandle> visibleLights;
    private final List<LightHandle> lastVisibleLights;
    private final VertexArray vertexArray;
    private final VertexFormat instanceFormat;
    private ByteBuffer instances;
    private @Nullable GpuBuffer instanceBuffer;
    private @Nullable GpuBufferSlice instanceSlice;

    private boolean freed;

    /**
     * Creates a new instanced light renderer with a resizeable light buffer.
     *
     * @param instanceFormat The packed per-light vertex stream
     */
    public InstancedLightRenderer(VertexFormat instanceFormat) {
        if (instanceFormat.getStepRate() != 1) throw new IllegalArgumentException("Expected a per-instance vertex format");
        this.instanceFormat = instanceFormat;
        this.lightSize = instanceFormat.getVertexSize();
        this.lights = new ArrayList<>();
        this.culledLights = new ArrayList<>();
        this.visibleLights = this.culledLights;
        this.lastVisibleLights = new ArrayList<>();
        this.vertexArray = VertexArray.create();
        try (var storage = new ByteBufferBuilder(256)) {
            var builder = new BufferBuilder(storage, PrimitiveTopology.TRIANGLE_STRIP, DefaultVertexFormat.POSITION);
            this.createMesh(builder);
            this.vertexArray.upload(builder.buildOrThrow(), VertexArray.DrawUsage.STATIC);
        }
    }

    protected void createMesh(VertexConsumer builder) { LightTypeRenderer.createInvertedCube(builder); }

    /**
     * Calculates the render type to use for the specified lights.
     *
     * @param lights All lights in the order they are in the instanced buffer
     * @return The render type to use
     */
    protected abstract @Nullable RenderType getRenderType(List<? extends LightRenderHandle<T>> lights);

    /**
     * Calculates the render type to use for the specified lights' in-scattering.
     *
     * @param lights All lights in the order they are in the instanced buffer
     * @return The render type to use for in-scattering
     */
    protected abstract @Nullable RenderType getInscatteringRenderType(List<? extends LightRenderHandle<T>> lights);

    @Override
    public LightRenderHandle<T> addLight(T light) {
        LightHandle handle = new LightHandle(light);
        this.lights.add(handle);
        return handle;
    }

    @Override
    public LightRenderHandle<T> steal(LightRenderHandle<T> handle) {
        if (!(handle instanceof LightHandle)) {
            handle.free();
            return this.addLight(handle.getLightData());
        }
        return handle;
    }

    @Override
    public void prepareLights(LightRenderer lightRenderer, CullFrustum frustum) {
        this.visibleLights = this.culledLights;
        this.visibleLights.clear();
        for (LightHandle light : this.lights) {
            if (light.data.isVisible(frustum)) {
                this.visibleLights.add(light);
            }
        }
        if (!this.visibleLights.isEmpty()) this.updateInstancedData();
    }

    protected final void useAllLights() {
        this.visibleLights = this.lights;
    }

    protected final VertexArray mesh() {
        return this.vertexArray;
    }

    protected final boolean hasVisibleGuides() {
        return Veil.IMGUIMC && VeilRenderSystem.renderer().getEditorManager().isVisible(i -> i instanceof LightInspector);
    }

    protected int instanceUsage() {
        return 0;
    }

    protected void drawInstances(RenderType type, int count) {
        this.vertexArray.drawInstancedWithRenderType(type, count);
    }

    protected final GpuBufferSlice updateInstancedData() {
        int count = this.visibleLights.size();
        boolean reordered = !this.lastVisibleLights.equals(this.visibleLights);
        if (count > this.maxLights) {
            this.maxLights = Math.max(count, Math.max(32, this.maxLights + this.maxLights / 2));
            this.instances = MemoryUtil.memRealloc(this.instances, Math.multiplyExact(this.maxLights, this.lightSize));
            reordered = true;
        }
        boolean dirty = reordered;
        for (int i = 0; i < count; i++) {
            LightHandle light = this.visibleLights.get(i);
            long revision = light.data.getRevision();
            if (reordered || revision != light.uploadedRevision) {
                this.instances.position(i * this.lightSize);
                light.data.store(this.instances);
                light.uploadedRevision = revision;
                dirty = true;
            }
        }
        if (dirty) {
            var device = RenderSystem.getDevice();
            int capacity = this.instances.capacity();
            if (this.instanceBuffer == null || this.instanceBuffer.size() < capacity) {
                var buffer = device.createBuffer(() -> "Veil light instances",
                        GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST | this.instanceUsage(), capacity);
                if (this.instanceBuffer != null) this.instanceBuffer.close();
                this.instanceBuffer = buffer;
            }
            this.instanceSlice = this.instanceBuffer.slice(0, count * this.lightSize);
            device.createCommandEncoder().writeToBuffer(this.instanceSlice, this.instances.slice(0, count * this.lightSize));
            this.vertexArray.setVertexBuffer(VertexArray.INSTANCE_BUFFER, this.instanceFormat, this.instanceSlice);
        }
        if (reordered) {
            this.lastVisibleLights.clear();
            this.lastVisibleLights.addAll(this.visibleLights);
        }
        return this.instanceSlice;
    }

    @Override
    public void renderLights(LightRenderer lightRenderer) {
        if (this.visibleLights.isEmpty()) return;
        RenderType type = this.getRenderType(this.visibleLights);
        if (type == null) return;
        this.drawInstances(type, this.visibleLights.size());
        if (this.hasVisibleGuides()) this.renderGuides();
    }

    private void renderGuides() {
        Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
        MatrixStack pose = VeilRenderBridge.create(new PoseStack());
        pose.translate(-camera.position().x, -camera.position().y, -camera.position().z);
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix().set(VeilRenderSystem.renderer().getCameraMatrices().getViewMatrix());
        try (var storage = new ByteBufferBuilder(2048); var mesh = VertexArray.create()) {
            for (LightHandle handle : this.visibleLights) {
                if (!(handle.data instanceof LightGuideProvider guide)) continue;
                var builder = new BufferBuilder(storage, PrimitiveTopology.DEBUG_LINE_STRIP, DefaultVertexFormat.POSITION_COLOR);
                guide.renderLightGuide(pose, builder);
                MeshData data = builder.build();
                if (data != null) {
                    mesh.upload(data, VertexArray.DrawUsage.STREAM);
                    mesh.drawWithRenderType(RenderTypes.debugFilledBox());
                }
            }
        } finally { modelView.popMatrix(); }
    }

    @Override
    public void renderLightInscattering(LightRenderer lightRenderer) {
        if (this.visibleLights.isEmpty()) return;
        RenderType type = this.getInscatteringRenderType(this.visibleLights);
        if (type == null) return;
        this.drawInstances(type, this.visibleLights.size());
    }

    @Override
    public List<? extends LightRenderHandle<T>> getLights() {
        return this.lights;
    }

    @Override
    public int getVisibleLights() {
        return this.visibleLights.size();
    }

    @Override
    public void free() {
        if (this.freed) return;
        this.vertexArray.free();
        if (this.instanceBuffer != null) this.instanceBuffer.close();
        MemoryUtil.memFree(this.instances);
        this.freed = true;
    }

    private class LightHandle implements LightRenderHandle<T> {

        private final T data;
        private long uploadedRevision;

        private LightHandle(T data) {
            this.data = data;
            this.uploadedRevision = data.getRevision() - 1;
        }

        @Override
        public T getLightData() {
            return this.data;
        }

        @Override
        public void markDirty() {
            this.data.markDirty();
        }

        @Override
        public boolean isValid() {
            return !InstancedLightRenderer.this.freed;
        }

        @Override
        public void free() {
            InstancedLightRenderer.this.lights.remove(this);
            // Keep the previous upload order until updateInstancedData has compared it.
        }
    }
}
