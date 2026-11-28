package foundry.veil.impl.client.render.shader.block;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import org.jetbrains.annotations.ApiStatus;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.Objects;
import java.util.function.BiConsumer;

@ApiStatus.Internal
public class SizedShaderBlockImpl<T> extends ShaderBlockImpl<T> {
    private final BiConsumer<T, ByteBuffer> serializer;
    protected ByteBuffer upload;
    private GpuBuffer buffer;

    public SizedShaderBlockImpl(BufferBinding binding, int size, BiConsumer<T, ByteBuffer> serializer) {
        super(binding);
        if (size <= 0) throw new IllegalArgumentException("Uniform buffer size must be positive");
        this.serializer = Objects.requireNonNull(serializer);
        this.upload = MemoryUtil.memCalloc(size);
    }

    @Override
    public GpuBufferSlice prepare() {
        if (this.closed) throw new IllegalStateException("Uniform buffer is closed");
        if (this.dirty) {
            this.upload.clear();
            MemoryUtil.memSet(this.upload, 0);
            if (this.value != null) {
                this.serializer.accept(this.value, this.upload);
                this.upload.clear();
            }
            if (this.buffer == null || this.buffer.size() != this.upload.capacity()) {
                GpuBuffer next = RenderSystem.getDevice().createBuffer(() -> "Veil shader block", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, this.upload);
                if (this.buffer != null) this.buffer.close();
                this.buffer = next;
            } else {
                RenderSystem.getDevice().createCommandEncoder().writeToBuffer(this.buffer.slice(), this.upload);
            }
            this.dirty = false;
        }
        return this.buffer.slice();
    }

    @Override
    public void free() {
        if (this.closed) return;
        super.free();
        MemoryUtil.memFree(this.upload);
        if (this.buffer != null) this.buffer.close();
    }
}
