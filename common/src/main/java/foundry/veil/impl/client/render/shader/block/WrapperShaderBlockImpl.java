package foundry.veil.impl.client.render.shader.block;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import foundry.veil.api.client.render.shader.block.DynamicShaderBlock;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

@ApiStatus.Internal
public class WrapperShaderBlockImpl extends ShaderBlockImpl<Object> implements DynamicShaderBlock<Object> {
    private final GpuBufferSlice source;
    private int size;

    public WrapperShaderBlockImpl(BufferBinding binding, GpuBufferSlice source) {
        super(binding);
        if ((source.buffer().usage() & GpuBuffer.USAGE_UNIFORM) == 0) throw new IllegalArgumentException("Buffer lacks USAGE_UNIFORM");
        this.source = source;
        this.size = Math.toIntExact(source.length());
    }

    @Override
    public GpuBufferSlice prepare() {
        if (this.closed) throw new IllegalStateException("Uniform buffer wrapper is closed");
        return this.source.slice(0, this.size);
    }

    @Override
    public void set(@Nullable Object value) {
        throw new UnsupportedOperationException("Cannot write a Java value into an externally managed buffer");
    }

    @Override
    public int getSize() {
        return this.size;
    }

    @Override
    public void setSize(int size) {
        if (size <= 0 || size > this.source.length()) throw new IllegalArgumentException("Range outside wrapped buffer");
        this.size = size;
    }
}
