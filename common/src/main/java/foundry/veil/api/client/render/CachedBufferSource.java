package foundry.veil.api.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import foundry.veil.api.client.render.vertex.VertexArray;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.NativeResource;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/** Immediate Veil batches, flushed to the active framebuffer; no global VAO or implicit shader binding. */
public class CachedBufferSource implements Function<RenderType, VertexConsumer>, NativeResource {
    private final Map<RenderType, Batch> batches = new LinkedHashMap<>();
    private @Nullable RenderType lastType;
    private @Nullable VertexArray mesh;

    @Override
    public VertexConsumer apply(RenderType type) {
        return this.getBuffer(type);
    }

    public VertexConsumer getBuffer(RenderType type) {
        Batch batch = this.batches.get(type);
        if (batch != null && !type.canConsolidateConsecutiveGeometry()) {
            this.endBatch(type);
            batch = null;
        }
        if (batch == null) {
            ByteBufferBuilder storage = new ByteBufferBuilder(RenderType.TRANSIENT_BUFFER_SIZE);
            try {
                batch = new Batch(storage, new BufferBuilder(storage, type.primitiveTopology(), type.format()));
                this.batches.put(type, batch);
            } catch (RuntimeException | Error e) {
                storage.close();
                throw e;
            }
        }
        this.lastType = type;
        return batch.builder;
    }

    public void endLastBatch() {
        if (this.lastType != null) this.endBatch(this.lastType);
    }

    public void endBatch() {
        // Flush in first-use order. A failing draw must not leak the remaining native builders.
        try {
            while (!this.batches.isEmpty()) this.endBatch(this.batches.keySet().iterator().next());
        } finally {
            this.discardBatches();
        }
    }

    public void endBatch(RenderType type) {
        Batch batch = this.batches.remove(type);
        if (batch == null) return;
        if (type == this.lastType) this.lastType = null;
        try (ByteBufferBuilder storage = batch.storage) {
            if (this.mesh == null) this.mesh = VertexArray.create();
            MeshData data = batch.builder.build();
            if (data == null) return;
            try {
                if (type.sortOnUpload()) data.sortQuads(storage, RenderSystem.getProjectionType().vertexSorting());
            } catch (RuntimeException | Error e) {
                data.close();
                throw e;
            }
            this.mesh.upload(data, VertexArray.DrawUsage.DYNAMIC); // Consumes data even on failure.
            this.mesh.drawWithRenderType(type);
        }
    }

    private void discardBatches() {
        this.batches.values().forEach(batch -> batch.storage.close());
        this.batches.clear();
        this.lastType = null;
    }

    @Override
    public void free() {
        this.discardBatches();
        if (this.mesh != null) {
            this.mesh.free();
            this.mesh = null;
        }
    }

    private record Batch(ByteBufferBuilder storage, BufferBuilder builder) {}
}
