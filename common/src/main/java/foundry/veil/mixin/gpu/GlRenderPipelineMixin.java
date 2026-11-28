package foundry.veil.mixin.gpu;

import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import com.mojang.renderpearl.backend.opengl.GlProgram;
import com.mojang.renderpearl.backend.opengl.GlRenderPipeline;
import foundry.veil.impl.client.render.gpu.ExtendedGraphicsPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import static org.lwjgl.opengl.GL40C.*;

@Mixin(GlRenderPipeline.class)
public abstract class GlRenderPipelineMixin {
    @Unique private int veil$patchVertices;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void veil$recordPatchSize(@Coerce Object device, BackendRenderPipeline.CreateInfo info, GlProgram program, @Coerce Object vao, CallbackInfo ci) {
        this.veil$patchVertices = ExtendedGraphicsPipeline.patchVertices(info);
    }

    @Inject(method = "bind", at = @At("TAIL"))
    private void veil$bindPatchSize(CallbackInfo ci) {
        if (this.veil$patchVertices > 0) glPatchParameteri(GL_PATCH_VERTICES, this.veil$patchVertices);
    }

    @Inject(method = "primitiveTopology", at = @At("HEAD"), cancellable = true)
    private void veil$usePatchTopology(CallbackInfoReturnable<Integer> cir) {
        if (this.veil$patchVertices > 0) cir.setReturnValue(GL_PATCHES);
    }
}
