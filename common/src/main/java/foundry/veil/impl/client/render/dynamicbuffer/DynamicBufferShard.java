package foundry.veil.impl.client.render.dynamicbuffer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import foundry.veil.Veil;
import foundry.veil.api.client.render.VeilLevelPerspectiveRenderer;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.framebuffer.FramebufferStack;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Supplier;

/**
 * Pushes/pops the dynamic buffer framebuffer wrapper around a section of rendering.
 * <br>
 * In 26.3 the {@code RenderStateShard} system was removed, so this is a plain callable object instead of a shard.
 * Call {@link #setupRenderState()} / {@link #clearRenderState()} around the work that should write into the wrapped
 * framebuffer.
 *
 * @author Ocelot
 */
@ApiStatus.Internal
public class DynamicBufferShard {

    private final Deque<Boolean> scopes = new ArrayDeque<>();
    private final Identifier name;
    private final Supplier<RenderTarget> targetSupplier;

    public DynamicBufferShard(String name, Supplier<RenderTarget> targetSupplier) {
        this(Veil.veilPath("dynamic_" + name), targetSupplier);
    }

    public DynamicBufferShard(Identifier name, Supplier<RenderTarget> targetSupplier) {
        this.name = name;
        this.targetSupplier = targetSupplier;
    }

    public void setupRenderState() {
        boolean active = !Veil.platform().hasErrors() && !VeilLevelPerspectiveRenderer.isRenderingPerspective()
                && VeilRenderSystem.renderer().getDynamicBufferManger().isEnabled();
        if (active) {
            FramebufferStack.push(this.name);
            try {
                VeilRenderSystem.renderer().getDynamicBufferManger().setupRenderState(this.name, this.targetSupplier.get(), true);
            } catch (RuntimeException | Error e) {
                FramebufferStack.pop(this.name);
                throw e;
            }
        }
        this.scopes.push(active);
    }

    public void clearRenderState() {
        if (!this.scopes.isEmpty() && this.scopes.pop()) FramebufferStack.pop(this.name);
    }

    public Identifier getName() {
        return this.name;
    }
}
