package foundry.veil.api.client.render.light.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import foundry.veil.Veil;
import foundry.veil.api.client.render.CullFrustum;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.gpu.ComputePipeline;
import foundry.veil.api.client.render.light.IndirectLightData;
import foundry.veil.api.client.render.light.data.LightData;
import foundry.veil.api.client.render.shader.program.ShaderProgram;
import foundry.veil.api.client.render.vertex.VertexArray;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4fc;

/** Culls large light batches on the GPU without synchronously reading back the indirect draw count. */
public abstract class IndirectLightRenderer<T extends LightData & IndirectLightData> extends InstancedLightRenderer<T> {
    private static final Identifier CULL_SHADER = Veil.veilPath("light/indirect_sphere");
    private static final int MIN_LIGHTS = 128;
    private static final int GROUP_SIZE = 64;
    private static final int MINIMUM_MAX_GROUPS_X = 65535;
    private static final int COMMAND_SIZE = RenderPass.INDIRECT_INDEXED_DRAW_SIZE;

    private final int positionOffset;
    private final int radiusOffset;
    private final boolean supported;
    private final float[] frustumPlanes = new float[24];
    private @Nullable GpuBuffer commands;
    private @Nullable GpuBufferSlice preparedCommands;

    /** Position and radius offsets are byte offsets into the per-light vertex stream. */
    protected IndirectLightRenderer(VertexFormat format, int positionOffset, int radiusOffset) {
        super(format);
        this.positionOffset = positionOffset / Float.BYTES;
        this.radiusOffset = radiusOffset / Float.BYTES;
        var features = RenderSystem.getDevice().getDeviceInfo().features();
        this.supported = ComputePipeline.isSupported() && features.multiDrawIndirect() && features.nonZeroFirstInstance();
    }

    @Override
    public void prepareLights(LightRenderer renderer, CullFrustum frustum) {
        this.preparedCommands = null;
        int count = this.getLights().size();
        ShaderProgram shader = this.supported && count >= MIN_LIGHTS && count <= MINIMUM_MAX_GROUPS_X * GROUP_SIZE && !this.hasVisibleGuides()
                ? VeilRenderSystem.renderer().getShaderManager().getShader(CULL_SHADER) : null;
        if (shader == null || !shader.isCompute()) {
            super.prepareLights(renderer, frustum);
            return;
        }
        this.useAllLights();
        GpuBufferSlice instances = this.updateInstancedData();
        long size = (long) count * COMMAND_SIZE;
        if (this.commands == null || this.commands.size() < size) {
            long capacity = Math.max(size, this.commands == null ? 0L : this.commands.size() * 3L / 2L);
            var next = RenderSystem.getDevice().createBuffer(() -> "Veil indirect light commands",
                    ComputePipeline.STORAGE_BUFFER_USAGE | GpuBuffer.USAGE_INDIRECT_PARAMETERS, capacity);
            if (this.commands != null) this.commands.close();
            this.commands = next;
        }
        var output = this.commands.slice(0, size);
        Vector4fc[] planes = frustum.getPlanes();
        for (int i = 0; i < 6; i++) {
            var plane = planes[i];
            int offset = i * 4;
            this.frustumPlanes[offset] = plane.x();
            this.frustumPlanes[offset + 1] = plane.y();
            this.frustumPlanes[offset + 2] = plane.z();
            this.frustumPlanes[offset + 3] = plane.w();
        }
        var camera = frustum.getPosition();
        shader.getUniformSafe("CameraPosition").setVector((float) camera.x(), (float) camera.y(), (float) camera.z());
        shader.getUniformSafe("FrustumPlanes").setFloats(this.frustumPlanes);
        shader.getUniformSafe("LightCount").setInt(count);
        shader.getUniformSafe("IndexCount").setInt(this.mesh().getIndexCount());
        shader.getUniformSafe("LightStride").setInt(this.lightSize / Float.BYTES);
        shader.getUniformSafe("PositionOffset").setInt(this.positionOffset);
        shader.getUniformSafe("RadiusOffset").setInt(this.radiusOffset);
        shader.setStorageBlock("VeilLightInstanced", instances);
        shader.setStorageBlock("VeilLightIndirect", output);
        try {
            shader.dispatchCompute((count + GROUP_SIZE - 1) / GROUP_SIZE, 1, 1);
        } finally {
            shader.setStorageBlock("VeilLightInstanced", null);
            shader.setStorageBlock("VeilLightIndirect", null);
        }
        this.preparedCommands = output;
    }

    @Override
    protected int instanceUsage() {
        return this.supported ? ComputePipeline.STORAGE_BUFFER_USAGE : 0;
    }

    @Override
    protected void drawInstances(RenderType type, int count) {
        if (this.preparedCommands != null) {
            this.mesh().drawIndirectWithRenderType(type, this.preparedCommands, count, COMMAND_SIZE);
        } else {
            super.drawInstances(type, count);
        }
    }

    /** On the GPU path this reports candidate lights; the precise count never leaves the GPU. */
    @Override
    public int getVisibleLights() {
        return super.getVisibleLights();
    }

    @Override
    public void free() {
        super.free();
        if (this.commands != null) {
            this.commands.close();
            this.commands = null;
        }
        this.preparedCommands = null;
    }
}
