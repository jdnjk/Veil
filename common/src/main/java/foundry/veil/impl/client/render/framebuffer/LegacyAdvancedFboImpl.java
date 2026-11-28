package foundry.veil.impl.client.render.framebuffer;

import foundry.veil.api.client.render.framebuffer.AdvancedFboAttachment;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Compatibility name for the render-pass implementation; no GL backend is selected by this class.
 */
@Deprecated
@ApiStatus.Internal
public class LegacyAdvancedFboImpl extends AdvancedFboImpl {
    public LegacyAdvancedFboImpl(int width, int height, AdvancedFboAttachment[] colorAttachments, @Nullable AdvancedFboAttachment depthAttachment, @Nullable String debugLabel) {
        super(width, height, colorAttachments, depthAttachment, debugLabel);
    }
}
