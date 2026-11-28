package foundry.veil.mixin.gpu;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.backend.opengl.FrameBufferCache;
import com.mojang.renderpearl.backend.opengl.GlTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GlTexture.class)
public interface GlTextureAccessor {
    @Invoker("<init>")
    static GlTexture veil$create(int usage, String label, GpuFormat format, int width, int height, int layers, int mipLevels, int id,
                                 FrameBufferCache framebufferCache) {
        throw new AssertionError();
    }
}
