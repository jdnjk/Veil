package foundry.veil.impl.client.render.shader.block;

import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.shader.block.ShaderBlock;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

@ApiStatus.Internal
public abstract class ShaderBlockImpl<T> implements ShaderBlock<T> {
    protected @Nullable T value;
    protected boolean dirty = true;
    protected boolean closed;

    protected ShaderBlockImpl(BufferBinding binding) {
        if (binding != BufferBinding.UNIFORM) {
            throw new UnsupportedOperationException("RenderPearl does not expose shader storage buffer bindings");
        }
    }

    @Override
    public void set(@Nullable T value) {
        this.value = value;
        this.dirty = true;
    }

    public BufferBinding getBinding() {
        return BufferBinding.UNIFORM;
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
