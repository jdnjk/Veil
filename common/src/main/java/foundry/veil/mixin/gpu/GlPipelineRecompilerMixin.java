package foundry.veil.mixin.gpu;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import com.mojang.renderpearl.backend.opengl.GlPipelineRecompiler;
import com.mojang.renderpearl.backend.opengl.GlShaderModule;
import com.mojang.renderpearl.util.ShaderCompileException;
import foundry.veil.impl.client.render.gpu.ExtendedShaderModule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import static org.lwjgl.opengl.GL20C.*;

@Mixin(GlPipelineRecompiler.class)
public abstract class GlPipelineRecompilerMixin {
    @Inject(method = "decompileShader", at = @At("HEAD"), cancellable = true)
    private void veil$decompileExtendedStage(BackendRenderPipeline.CreateInfo.Shader shader, CallbackInfoReturnable<String> cir) throws ShaderCompileException {
        if (shader.module() instanceof ExtendedShaderModule extended) cir.setReturnValue(extended.toOpenGl());
    }

    @WrapOperation(method = "compileProgram", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/opengl/GlPipelineRecompiler;compileShader(Ljava/lang/String;Lcom/mojang/renderpearl/api/pipeline/ShaderType;Ljava/lang/String;)Lcom/mojang/renderpearl/backend/opengl/GlShaderModule;"))
    private GlShaderModule veil$compileExtendedStage(GlPipelineRecompiler self, String name, ShaderType type, String source,
                                                       Operation<GlShaderModule> original, @Local BackendRenderPipeline.CreateInfo.Shader shader) throws ShaderCompileException {
        if (!(shader.module() instanceof ExtendedShaderModule extended)) return original.call(self, name, type, source);
        int handle = glCreateShader(extended.glStage());
        glShaderSource(handle, source);
        glCompileShader(handle);
        if (glGetShaderi(handle, GL_COMPILE_STATUS) == GL_FALSE) {
            String log = glGetShaderInfoLog(handle);
            glDeleteShader(handle);
            throw new ShaderCompileException(name + ": " + log + "\n" + source);
        }
        return new GlShaderModule(handle, name, type);
    }
}
