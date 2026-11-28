package foundry.veil.mixin.gpu;

import com.mojang.renderpearl.frontend.FrontendRenderPass;
import foundry.veil.impl.client.render.gpu.GraphicsStorageBindings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import static org.lwjgl.opengl.GL42C.GL_ALL_BARRIER_BITS;
import static org.lwjgl.opengl.GL42C.glMemoryBarrier;

@Mixin(FrontendRenderPass.class)
public abstract class FrontendRenderPassMixin implements GraphicsStorageBindings.StorageRenderPass {
    @Unique private boolean veil$usesStorage;

    @Override
    public void veil$usesStorage() {
        if (this.veil$usesStorage) glMemoryBarrier(GL_ALL_BARRIER_BITS);
        this.veil$usesStorage = true;
    }

    @Inject(method = "close", at = @At("TAIL"))
    private void veil$flushStorageWrites(CallbackInfo ci) {
        if (this.veil$usesStorage) glMemoryBarrier(GL_ALL_BARRIER_BITS);
    }
}
