package foundry.veil.impl.client.render.framebuffer;

import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import foundry.veil.api.client.render.framebuffer.AdvancedFboAttachment;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Direct-state implementation of {@link AdvancedFbo}.
 *
 * <p>All framebuffer state is handled by RenderPearl in 26.3, so this is now identical to the legacy implementation and
 * only exists to keep the builder API stable.</p>
 *
 * @author Ocelot
 */
@ApiStatus.Internal
public class DSAAdvancedFboImpl extends AdvancedFboImpl {

    public DSAAdvancedFboImpl(int width, int height, AdvancedFboAttachment[] colorAttachments, @Nullable AdvancedFboAttachment depthAttachment, @Nullable String debugLabel) {
        super(width, height, colorAttachments, depthAttachment, debugLabel);
    }
}
