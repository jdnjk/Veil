package foundry.veil.api.client.render.gpu;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.api.client.render.shader.compiler.ShaderException;
import foundry.veil.impl.client.render.gpu.NativeComputePipeline;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.lwjgl.system.NativeResource;

import java.util.List;

/** A native compute pipeline on the active Minecraft graphics backend. */
@ApiStatus.NonExtendable
public interface ComputePipeline extends NativeResource {
    /** Extra RenderPearl buffer usage flag for storage block bindings. */
    int STORAGE_BUFFER_USAGE = 1 << 16;
    /** Extra RenderPearl texture usage flag for storage image bindings. */
    int STORAGE_IMAGE_USAGE = 1 << 16;

    static boolean isSupported() {
        return NativeComputePipeline.isSupported();
    }

    /**
     * Compiles a complete GLSL compute stage (GLSL 430 or later). Each resource has an explicit {@code binding}
     * matching its zero-based index in {@code layout}. Vulkan resources must use descriptor set zero;
     * omit the set qualifier for portability to OpenGL. Storage images require a format qualifier.
     */
    static ComputePipeline compile(Identifier name, String source, List<BindingType> layout) throws ShaderException {
        return NativeComputePipeline.compile(name, source, layout);
    }

    /** Dispatches outside a render pass. Writes are made visible to subsequent RenderPearl commands. */
    void dispatch(int groupsX, int groupsY, int groupsZ, List<? extends Binding> bindings);

    /** Dispatches using the three consecutive unsigned work-group counts in an indirect buffer. */
    void dispatchIndirect(GpuBufferSlice command, List<? extends Binding> bindings);

    enum BindingType {
        UNIFORM_BUFFER,
        STORAGE_BUFFER,
        STORAGE_IMAGE
    }

    sealed interface Binding permits Buffer, Image {
    }

    record Buffer(GpuBufferSlice slice) implements Binding {
    }

    /** A single-mip, non-array color view matching the format declared in the shader. */
    record Image(GpuTextureView view, ImageAccess access) implements Binding {
    }

    enum ImageAccess {
        READ_ONLY, WRITE_ONLY, READ_WRITE
    }
}
