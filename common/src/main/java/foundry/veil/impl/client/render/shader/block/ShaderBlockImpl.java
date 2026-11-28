package foundry.veil.impl.client.render.shader.block;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.gpu.ComputePipeline;
import foundry.veil.api.client.render.shader.block.ShaderBlock;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

@ApiStatus.Internal
public abstract class ShaderBlockImpl<T> implements ShaderBlock<T> {
    private final BufferBinding binding;
    protected @Nullable T value;
    protected boolean dirty = true;
    protected boolean closed;

    protected ShaderBlockImpl(BufferBinding binding) {
        this.binding = binding;
    }

    @Override
    public void set(@Nullable T value) {
        this.value = value;
        this.dirty = true;
    }

    public BufferBinding getBinding() {
        return this.binding;
    }

    protected final int bufferUsage() {
        return this.binding == BufferBinding.UNIFORM ? GpuBuffer.USAGE_UNIFORM : ComputePipeline.STORAGE_BUFFER_USAGE;
    }

    @Override
    public @Nullable T getValue() {
        return this.value;
    }

    @Override
    public void free() {
        this.closed = true;
        VeilRenderSystem.unbind(this);
    }
}
