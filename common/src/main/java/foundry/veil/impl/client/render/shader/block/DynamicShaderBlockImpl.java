package foundry.veil.impl.client.render.shader.block;

import foundry.veil.api.client.render.shader.block.DynamicShaderBlock;
import org.jetbrains.annotations.ApiStatus;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.function.BiConsumer;

@ApiStatus.Internal
public class DynamicShaderBlockImpl<T> extends SizedShaderBlockImpl<T> implements DynamicShaderBlock<T> {
    public DynamicShaderBlockImpl(BufferBinding binding, int initialSize, BiConsumer<T, ByteBuffer> serializer) {
        super(binding, initialSize, serializer);
    }

    @Override
    public int getSize() {
        return this.upload.capacity();
    }

    @Override
    public void setSize(int size) {
        if (this.closed) throw new IllegalStateException("Uniform buffer is closed");
        if (size <= 0) throw new IllegalArgumentException("Uniform buffer size must be positive");
        if (size != this.getSize()) {
            this.upload = MemoryUtil.memRealloc(this.upload, size);
            this.dirty = true;
        }
    }
}
