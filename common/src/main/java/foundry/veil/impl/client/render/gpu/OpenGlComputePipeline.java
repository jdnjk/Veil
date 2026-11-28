package foundry.veil.impl.client.render.gpu;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.backend.opengl.GlBuffer;
import com.mojang.renderpearl.backend.opengl.GlConst;
import com.mojang.renderpearl.backend.opengl.GlTextureView;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import foundry.veil.api.client.render.shader.compiler.ShaderException;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.List;

import static org.lwjgl.opengl.GL43C.*;

final class OpenGlComputePipeline extends NativeComputePipeline {
    private final int program;

    private OpenGlComputePipeline(FrontendCommandEncoder encoder, List<BindingType> layout, Limits limits, int program) {
        super(encoder, layout, limits);
        this.program = program;
    }

    static OpenGlComputePipeline compile(FrontendCommandEncoder encoder, Identifier name, String source, List<BindingType> layout) throws ShaderException {
        int uniforms = glGetInteger(GL_MAX_UNIFORM_BUFFER_BINDINGS);
        int storageBuffers = glGetInteger(GL_MAX_SHADER_STORAGE_BUFFER_BINDINGS);
        int storageImages = glGetInteger(GL_MAX_IMAGE_UNITS);
        for (int i = 0; i < layout.size(); i++) {
            int limit = switch (layout.get(i)) {
                case UNIFORM_BUFFER -> uniforms;
                case STORAGE_BUFFER -> storageBuffers;
                case STORAGE_IMAGE -> storageImages;
            };
            if (i >= limit) {
                throw new ShaderException("Binding " + i + " exceeds the OpenGL limit for " + layout.get(i));
            }
        }
        int shader = glCreateShader(GL_COMPUTE_SHADER);
        try {
            glShaderSource(shader, source);
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
                throw new ShaderException("Failed to compile " + name, glGetShaderInfoLog(shader));
            }
            int program = glCreateProgram();
            glAttachShader(program, shader);
            glLinkProgram(program);
            glDetachShader(program, shader);
            if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) {
                String log = glGetProgramInfoLog(program);
                glDeleteProgram(program);
                throw new ShaderException("Failed to link " + name, log);
            }
            var limits = new Limits(glGetIntegeri(GL_MAX_COMPUTE_WORK_GROUP_COUNT, 0),
                    glGetIntegeri(GL_MAX_COMPUTE_WORK_GROUP_COUNT, 1), glGetIntegeri(GL_MAX_COMPUTE_WORK_GROUP_COUNT, 2),
                    glGetInteger(GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT), glGetInteger(GL_SHADER_STORAGE_BUFFER_OFFSET_ALIGNMENT));
            return new OpenGlComputePipeline(encoder, layout, limits, program);
        } finally {
            glDeleteShader(shader);
        }
    }

    @Override
    protected void execute(int x, int y, int z, @Nullable GpuBufferSlice indirect, List<? extends Binding> bindings) {
        int previousProgram = glGetInteger(GL_CURRENT_PROGRAM);
        int previousIndirect = indirect != null ? glGetInteger(GL_DISPATCH_INDIRECT_BUFFER_BINDING) : 0;
        glUseProgram(this.program);
        try {
            for (int i = 0; i < bindings.size(); i++) {
                switch (bindings.get(i)) {
                    case Buffer buffer -> {
                        var slice = buffer.slice();
                        int target = this.layout.get(i) == BindingType.STORAGE_BUFFER ? GL_SHADER_STORAGE_BUFFER : GL_UNIFORM_BUFFER;
                        glBindBufferRange(target, i, ((GlBuffer) slice.buffer()).handle(), slice.offset(), slice.length());
                    }
                    case Image image -> {
                        var view = (GlTextureView) image.view();
                        int access = switch (image.access()) {
                            case READ_ONLY -> GL_READ_ONLY;
                            case WRITE_ONLY -> GL_WRITE_ONLY;
                            case READ_WRITE -> GL_READ_WRITE;
                        };
                        glBindImageTexture(i, view.glId(), view.baseMipLevel(), false, 0, access, GlConst.toGlInternalId(view.texture().getFormat()));
                    }
                }
            }
            if (indirect == null) {
                glDispatchCompute(x, y, z);
            } else {
                glBindBuffer(GL_DISPATCH_INDIRECT_BUFFER, ((GlBuffer) indirect.buffer()).handle());
                glDispatchComputeIndirect(indirect.offset());
            }
            glMemoryBarrier(GL_ALL_BARRIER_BITS);
        } finally {
            if (indirect != null) {
                glBindBuffer(GL_DISPATCH_INDIRECT_BUFFER, previousIndirect);
            }
            for (int i = 0; i < this.layout.size(); i++) {
                switch (this.layout.get(i)) {
                    case UNIFORM_BUFFER -> glBindBufferBase(GL_UNIFORM_BUFFER, i, 0);
                    case STORAGE_BUFFER -> glBindBufferBase(GL_SHADER_STORAGE_BUFFER, i, 0);
                    case STORAGE_IMAGE -> glBindImageTexture(i, 0, 0, false, 0, GL_READ_ONLY, GL_R8);
                }
            }
            glUseProgram(previousProgram);
        }
    }

    @Override
    protected void destroy() {
        glDeleteProgram(this.program);
    }
}
