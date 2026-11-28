package foundry.veil.mixin.gpu;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.opengl.GlBuffer;
import com.mojang.renderpearl.backend.opengl.GlConst;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.mojang.renderpearl.backend.opengl.GlTexture;
import foundry.veil.api.client.render.texture.ArrayTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL30C.*;

@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlCommandEncoder")
public abstract class GlCommandEncoderMixin {
    @Inject(method = "writeToTexture", at = @At("HEAD"), cancellable = true)
    private void veil$writeArrayLayer(GpuTexture texture, ByteBuffer data, int mipLevel, int layer, int x, int y, int width, int height, CallbackInfo ci) {
        if ((texture.usage() & ArrayTexture.ARRAY_USAGE) == 0) return;
        int previous = glGetInteger(GL_TEXTURE_BINDING_2D_ARRAY);
        try {
            glBindTexture(GL_TEXTURE_2D_ARRAY, ((GlTexture) texture).glId());
            GlStateManager._pixelStore(GL_UNPACK_ROW_LENGTH, width);
            GlStateManager._pixelStore(GL_UNPACK_SKIP_PIXELS, 0);
            GlStateManager._pixelStore(GL_UNPACK_SKIP_ROWS, 0);
            GlStateManager._pixelStore(GL_UNPACK_ALIGNMENT, texture.getFormat().byteAlignment());
            glTexSubImage3D(GL_TEXTURE_2D_ARRAY, mipLevel, x, y, layer, width, height, 1,
                    GlConst.toGlExternalId(texture.getFormat()), GlConst.toGlType(texture.getFormat()), data);
        } finally {
            glBindTexture(GL_TEXTURE_2D_ARRAY, previous);
        }
        ci.cancel();
    }

    @Inject(method = "copyBufferToTexture", at = @At("HEAD"), cancellable = true)
    private void veil$copyArrayLayer(GpuBufferSlice source, int sourceX, int sourceY, int sourceWidth, int sourceHeight,
                                     GpuTexture texture, int x, int y, int width, int height, int mipLevel, int layer, CallbackInfo ci) {
        if ((texture.usage() & ArrayTexture.ARRAY_USAGE) == 0) return;
        int previous = glGetInteger(GL_TEXTURE_BINDING_2D_ARRAY);
        long offset = source.offset() + (sourceX + (long) sourceY * sourceWidth) * texture.getFormat().blockSize();
        try {
            glBindTexture(GL_TEXTURE_2D_ARRAY, ((GlTexture) texture).glId());
            GlStateManager._glBindBuffer(GL_PIXEL_UNPACK_BUFFER, ((GlBuffer) source.buffer()).handle());
            GlStateManager._pixelStore(GL_UNPACK_ROW_LENGTH, sourceWidth);
            GlStateManager._pixelStore(GL_UNPACK_IMAGE_HEIGHT, sourceHeight);
            GlStateManager._pixelStore(GL_UNPACK_SKIP_PIXELS, 0);
            GlStateManager._pixelStore(GL_UNPACK_SKIP_ROWS, 0);
            GlStateManager._pixelStore(GL_UNPACK_ALIGNMENT, texture.getFormat().byteAlignment());
            glTexSubImage3D(GL_TEXTURE_2D_ARRAY, mipLevel, x, y, layer, width, height, 1,
                    GlConst.toGlExternalId(texture.getFormat()), GlConst.toGlType(texture.getFormat()), offset);
        } finally {
            GlStateManager._glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glBindTexture(GL_TEXTURE_2D_ARRAY, previous);
        }
        ci.cancel();
    }

    @WrapOperation(method = "setupDraw", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/opengl/GlStateManager;_bindTexture(I)V"))
    private void veil$bindSampledArray(int id, Operation<Void> original, @Local GlTexture texture) {
        if ((texture.usage() & ArrayTexture.ARRAY_USAGE) != 0) glBindTexture(GL_TEXTURE_2D_ARRAY, id);
        else original.call(id);
    }

    @WrapOperation(method = "setupDraw", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/opengl/GlStateManager;_texParameter(III)V"))
    private void veil$setArrayViewLevels(int target, int parameter, int value, Operation<Void> original, @Local GlTexture texture) {
        original.call((texture.usage() & ArrayTexture.ARRAY_USAGE) != 0 ? GL_TEXTURE_2D_ARRAY : target, parameter, value);
    }
}
