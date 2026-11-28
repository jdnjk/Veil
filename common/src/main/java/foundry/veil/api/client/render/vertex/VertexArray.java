package foundry.veil.api.client.render.vertex;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import foundry.veil.api.client.render.shader.program.ShaderProgram;
import foundry.veil.impl.client.render.vertex.MeshRenderTypeDraw;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.NativeResource;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** An indexed mesh with per-vertex and per-instance streams. Nothing is bound globally. */
public final class VertexArray implements NativeResource {
    public static final int VERTEX_BUFFER = 0;
    public static final int INSTANCE_BUFFER = 1;

    private final List<Binding> vertices = new ArrayList<>();
    private @Nullable GpuBuffer indices;
    private boolean ownsIndices;
    private @Nullable RenderSystem.AutoStorageIndexBuffer sequential;
    private IndexType indexType = IndexType.SHORT;
    private int indexCount;
    private PrimitiveTopology topology = PrimitiveTopology.TRIANGLES;
    private boolean closed;

    private VertexArray() {
    }

    public static VertexArray create() {
        RenderSystem.assertOnRenderThread();
        return new VertexArray();
    }

    public static VertexArray[] create(int count) {
        VertexArray[] meshes = new VertexArray[count];
        create(meshes);
        return meshes;
    }

    public static void create(VertexArray[] fill) {
        Arrays.setAll(fill, i -> create());
    }

    /** Consumes the mesh (including its CPU buffers). Other vertex streams are preserved. */
    public void upload(MeshData meshData, DrawUsage usage) {
        try (meshData) {
            MeshData.DrawState state = meshData.drawState();
            this.uploadVertexBuffer(VERTEX_BUFFER, state.format(), meshData.vertexBuffer(), usage);
            ByteBuffer custom = meshData.indexBuffer();
            if (custom != null) {
                this.uploadIndexBuffer(custom, state.indexType());
            } else {
                // Grow outside the render pass. Other meshes can grow this buffer again: resolve both
                // buffer and type at draw time instead of caching a potentially closed GpuBuffer.
                var shared = RenderSystem.getSequentialBuffer(state.primitiveTopology());
                if (state.indexCount() > 0) shared.getBuffer(state.indexCount());
                this.replaceIndices(null, state.indexType(), state.indexCount(), false);
                this.sequential = shared;
            }
            this.topology = state.primitiveTopology();
        }
    }

    /** Copies vertices into a mesh-owned buffer; dynamic/stream allocations can be reused on later uploads. */
    public void uploadVertexBuffer(int slot, VertexFormat format, ByteBuffer data, DrawUsage usage) {
        this.checkSlot(slot);
        Objects.requireNonNull(format);
        int size = data.remaining();
        if (format.getVertexSize() <= 0 || size == 0 || size % format.getVertexSize() != 0) {
            throw new IllegalArgumentException("Vertex stream must contain whole vertices: " + size + " bytes for " + format);
        }
        Binding old = slot < this.vertices.size() ? this.vertices.get(slot) : null;
        int flags = GpuBuffer.USAGE_VERTEX | (usage == DrawUsage.STATIC ? 0 : GpuBuffer.USAGE_COPY_DST);
        GpuBuffer buffer;
        if (old != null && old.owned && usage != DrawUsage.STATIC && old.slice.buffer().usage() == flags && old.slice.buffer().size() >= size) {
            buffer = old.slice.buffer();
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(buffer.slice(0, size), data);
        } else {
            buffer = RenderSystem.getDevice().createBuffer(() -> "Veil mesh vertex stream " + slot, flags, data);
        }
        this.replaceBinding(slot, new Binding(format, buffer.slice(0, size), true));
    }

    /** Attaches a borrowed buffer. The caller retains ownership and must keep it alive until the last draw. */
    public void setVertexBuffer(int slot, VertexFormat format, GpuBufferSlice slice) {
        this.checkSlot(slot);
        Objects.requireNonNull(format);
        if (slice.buffer().isClosed() || (slice.buffer().usage() & GpuBuffer.USAGE_VERTEX) == 0) {
            throw new IllegalArgumentException("Expected an open vertex buffer");
        }
        this.replaceBinding(slot, new Binding(format, slice, false));
    }

    private void checkSlot(int slot) {
        this.checkOpen();
        if (slot < 0 || slot >= RenderPass.MAX_VERTEX_BUFFERS || slot > this.vertices.size()) {
            throw new IllegalArgumentException("Vertex streams must occupy consecutive slots from zero; got " + slot);
        }
    }

    private void replaceBinding(int slot, Binding next) {
        if (slot == this.vertices.size()) {
            this.vertices.add(next);
        } else {
            Binding previous = this.vertices.set(slot, next);
            if (previous.owned && previous.slice.buffer() != next.slice.buffer()) previous.slice.buffer().close();
        }
    }

    /** Copies the indices (native-endian unsigned shorts or ints) into a mesh-owned buffer. */
    public void uploadIndexBuffer(ByteBuffer data, IndexType type) {
        this.checkOpen();
        int size = data.remaining();
        if (size % type.bytes != 0) throw new IllegalArgumentException("Truncated " + type + " index");
        GpuBuffer next = size == 0 ? null : RenderSystem.getDevice().createBuffer(() -> "Veil mesh indices", GpuBuffer.USAGE_INDEX, data);
        this.replaceIndices(next, type, size / type.bytes, next != null);
    }

    /** Uses a caller-owned index buffer (first index at byte zero). */
    public void setIndexBuffer(GpuBuffer buffer, IndexType type, int count) {
        this.checkOpen();
        if (buffer.isClosed() || (buffer.usage() & GpuBuffer.USAGE_INDEX) == 0 || count < 0 || (long) count * type.bytes > buffer.size()) {
            throw new IllegalArgumentException("Invalid index buffer or count");
        }
        this.replaceIndices(buffer, type, count, false);
    }

    private void replaceIndices(@Nullable GpuBuffer next, IndexType type, int count, boolean owned) {
        if (this.ownsIndices && this.indices != null && this.indices != next) this.indices.close();
        this.indices = next;
        this.ownsIndices = owned;
        this.sequential = null;
        this.indexType = type;
        this.indexCount = count;
    }

    /** Pipeline bindings in slot order. VertexFormat.getStepRate() determines instancing. */
    public List<VertexFormat> getVertexFormats() {
        return this.vertices.stream().map(Binding::format).toList();
    }

    public int getIndexCount() { return this.indexCount; }
    public IndexType getIndexType() { return this.sequential != null ? this.sequential.type() : this.indexType; }
    public PrimitiveTopology getDrawMode() { return this.topology; }
    public void setDrawMode(PrimitiveTopology topology) { this.topology = Objects.requireNonNull(topology); }

    private void bindVertices(RenderPass pass) {
        for (int i = 0; i < this.vertices.size(); i++) pass.setVertexBuffer(i, this.vertices.get(i).slice);
    }

    private void bindBuffers(RenderPass pass) {
        this.bindVertices(pass);
        GpuBuffer indices = this.sequential != null ? this.sequential.getBuffer() : this.indices;
        pass.setIndexBuffer(Objects.requireNonNull(indices, "Mesh has no index buffer"), this.getIndexType());
    }

    /** Submits into an open pass with a compatible pipeline already selected. */
    public void draw(RenderPass pass) {
        this.drawInstanced(pass, 1);
    }

    public void drawInstanced(RenderPass pass, int instances) {
        this.drawIndexed(pass, this.indexCount, instances, 0, 0, 0);
    }

    private void drawMesh(RenderPass pass, int instances, boolean tessellated) {
        if (tessellated && this.sequential != null) {
            // Patch control points use the source vertices, not the sequential quad/line triangle indices.
            var stream = this.vertices.getFirst();
            this.bindVertices(pass);
            pass.draw(Math.toIntExact(stream.slice.length() / stream.format.getVertexSize()), instances, 0, 0);
        } else {
            this.drawInstanced(pass, instances);
        }
    }

    public void drawIndexed(RenderPass pass, int count, int instances, int firstIndex, int vertexOffset, int firstInstance) {
        this.checkOpen();
        if (count < 0 || instances < 0 || firstIndex < 0 || firstInstance < 0 || (long) firstIndex + count > this.indexCount) {
            throw new IllegalArgumentException("Invalid indexed draw range");
        }
        if (count == 0 || instances == 0) return;
        this.bindBuffers(pass);
        pass.drawIndexed(count, instances, firstIndex, vertexOffset, firstInstance);
    }

    /** GPU indexed indirect commands: indexCount, instanceCount, firstIndex, vertexOffset, firstInstance. */
    public void drawIndirect(RenderPass pass, GpuBufferSlice commands, int drawCount, int stride) {
        this.checkOpen();
        int size = RenderPass.INDIRECT_INDEXED_DRAW_SIZE;
        if (stride == 0) stride = size;
        if (drawCount < 0 || stride < size || stride % 4 != 0 || commands.offset() % 4 != 0 ||
                (drawCount > 0 && (long) (drawCount - 1) * stride + size > commands.length())) {
            throw new IllegalArgumentException("Invalid indexed indirect command range");
        }
        if (drawCount == 0) return;
        var device = RenderSystem.getDevice().getDeviceInfo();
        this.bindBuffers(pass);
        int batchSize = stride == size && device.features().multiDrawIndirect() ? Math.max(1, device.limits().maxDrawIndirectDrawCount()) : 1;
        for (int first = 0; first < drawCount;) {
            int count = Math.min(batchSize, drawCount - first);
            pass.drawIndexedIndirect(commands.slice((long) first * stride, (long) count * size), count);
            first += count;
        }
    }

    public void drawWithRenderType(RenderType renderType) {
        this.drawInstancedWithRenderType(renderType, 1);
    }

    public void drawInstancedWithRenderType(RenderType renderType, int instances) {
        this.drawInstancedWithRenderType(renderType, instances, null);
    }

    /** Sets Veil uniforms once per layer, after defaults and before the pass opens. */
    public void drawInstancedWithRenderType(RenderType renderType, int instances, @Nullable Consumer<ShaderProgram> uniforms) {
        this.checkOpen();
        if (instances < 0) throw new IllegalArgumentException("Negative instance count");
        if (this.indexCount == 0 || instances == 0) return;
        MeshRenderTypeDraw.draw(this, renderType, uniforms, (pass, tessellated) -> this.drawMesh(pass, instances, tessellated));
    }

    /** Draws exactly one layer (e.g. when per-layer material state must be restored after submission). */
    public void drawLayer(RenderType layer, int instances, @Nullable Consumer<ShaderProgram> uniforms) {
        this.checkOpen();
        if (instances < 0) throw new IllegalArgumentException("Negative instance count");
        if (this.indexCount == 0 || instances == 0) return;
        MeshRenderTypeDraw.drawLayer(this, layer, uniforms, (pass, tessellated) -> this.drawMesh(pass, instances, tessellated));
    }

    public void drawIndirectWithRenderType(RenderType renderType, GpuBufferSlice commands, int drawCount, int stride) {
        this.checkOpen();
        MeshRenderTypeDraw.draw(this, renderType, null, (pass, tessellated) -> this.drawIndirect(pass, commands, drawCount, stride));
    }

    private void checkOpen() {
        RenderSystem.assertOnRenderThread();
        if (this.closed) throw new IllegalStateException("Mesh has been closed");
    }

    @Override
    public void free() {
        RenderSystem.assertOnRenderThread();
        if (this.closed) return;
        this.closed = true;
        for (Binding binding : this.vertices) if (binding.owned) binding.slice.buffer().close();
        this.vertices.clear();
        this.replaceIndices(null, IndexType.SHORT, 0, false);
    }

    public enum DrawUsage { STATIC, DYNAMIC, STREAM }

    private record Binding(VertexFormat format, GpuBufferSlice slice, boolean owned) {}
}
