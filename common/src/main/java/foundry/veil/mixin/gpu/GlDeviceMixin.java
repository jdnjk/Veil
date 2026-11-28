package foundry.veil.mixin.gpu;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuOutOfMemoryException;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.opengl.FrameBufferCache;
import com.mojang.renderpearl.backend.opengl.GlConst;
import com.mojang.renderpearl.backend.opengl.GlDebugLabel;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.mojang.renderpearl.backend.opengl.GlTexture;
import foundry.veil.api.client.render.texture.ArrayTexture;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL30C.*;

@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlDevice")
public abstract class GlDeviceMixin {
    @Shadow @Final private FrameBufferCache frameBufferCache;
    @Shadow @Final private GlDebugLabel debugLabels;

    @Inject(method = "createTexture", at = @At("HEAD"), cancellable = true)
    private void veil$allocateArray(@Nullable String label, int usage, GpuFormat format, int width, int height, int layers, int mipLevels,
                                    CallbackInfoReturnable<GpuTexture> cir) {
        if ((usage & ArrayTexture.ARRAY_USAGE) == 0) return;
        int internal = GlConst.toGlInternalId(format);
        int external = GlConst.toGlExternalId(format);
        int type = GlConst.toGlType(format);
        if (internal == 0 || external == 0 || type == 0) throw new IllegalArgumentException("Unsupported array texture format: " + format);

        GlStateManager.clearGlErrors();
        int previous = glGetInteger(GL_TEXTURE_BINDING_2D_ARRAY);
        int id = GlStateManager._genTexture();
        boolean allocated = false;
        try {
            glBindTexture(GL_TEXTURE_2D_ARRAY, id);
            glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAX_LEVEL, mipLevels - 1);
            for (int level = 0; level < mipLevels; level++) {
                glTexImage3D(GL_TEXTURE_2D_ARRAY, level, internal, Math.max(1, width >> level), Math.max(1, height >> level),
                        layers, 0, external, type, (ByteBuffer) null);
            }
            int error = glGetError();
            if (error == GL_OUT_OF_MEMORY) throw new GpuOutOfMemoryException("Could not allocate array texture " + label);
            if (error != GL_NO_ERROR) throw new IllegalStateException("OpenGL array texture allocation error: " + error);
            var texture = GlTextureAccessor.veil$create(usage, label != null ? label : Integer.toString(id), format, width, height, layers,
                    mipLevels, id, this.frameBufferCache);
            this.debugLabels.applyLabel(texture);
            allocated = true;
            cir.setReturnValue(texture);
        } finally {
            glBindTexture(GL_TEXTURE_2D_ARRAY, previous);
            if (!allocated) GlStateManager._deleteTexture(id);
        }
    }
}
