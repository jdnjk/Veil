package foundry.veil.impl.client.render.gpu;

import com.google.common.base.Suppliers;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.gpu.ComputePipeline;
import foundry.veil.api.client.render.shader.compiler.ShaderException;
import foundry.veil.api.client.render.texture.ArrayTexture;
import foundry.veil.mixin.gpu.VulkanCommandEncoderAccessor;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3i;
import org.joml.Vector3ic;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;

import java.util.List;
import java.util.Objects;

@ApiStatus.Internal
public abstract class NativeComputePipeline implements ComputePipeline {
    private static final java.util.function.Supplier<WorkGroupLimits> VULKAN_WORK_GROUPS = Suppliers.memoize(() -> {
        var encoder = (VulkanCommandEncoder) encoder().backend();
        var device = ((VulkanCommandEncoderAccessor) encoder).veil$getDevice().vkDevice();
        try (var stack = MemoryStack.stackPush()) {
            var properties = VkPhysicalDeviceProperties.calloc(stack);
            VK10.vkGetPhysicalDeviceProperties(device.getPhysicalDevice(), properties);
            var limits = properties.limits();
            return new WorkGroupLimits(new Vector3i(limits.maxComputeWorkGroupCount(0), limits.maxComputeWorkGroupCount(1), limits.maxComputeWorkGroupCount(2)),
                    new Vector3i(limits.maxComputeWorkGroupSize(0), limits.maxComputeWorkGroupSize(1), limits.maxComputeWorkGroupSize(2)),
                    limits.maxComputeWorkGroupInvocations());
        }
    });

    public static Vector3ic vulkanWorkGroupCount() {
        return VULKAN_WORK_GROUPS.get().count();
    }

    public static Vector3ic vulkanWorkGroupSize() {
        return VULKAN_WORK_GROUPS.get().size();
    }

    public static int vulkanWorkGroupInvocations() {
        return VULKAN_WORK_GROUPS.get().invocations();
    }

    private record WorkGroupLimits(Vector3ic count, Vector3ic size, int invocations) {
    }

    protected final List<BindingType> layout;
    private final FrontendCommandEncoder encoder;
    private final Limits limits;
    private boolean closed;

    protected NativeComputePipeline(FrontendCommandEncoder encoder, List<BindingType> layout, Limits limits) {
        this.encoder = encoder;
        this.layout = layout;
        this.limits = limits;
    }

    public static boolean isSupported() {
        RenderSystem.assertOnRenderThread();
        var device = RenderSystem.tryGetDevice();
        if (device == null) {
            return false;
        }
        if (VeilRenderSystem.isOpenGl()) {
            return GL.getCapabilities().OpenGL43;
        }
        return encoder().backend() instanceof VulkanCommandEncoder;
    }

    public static ComputePipeline compile(Identifier name, String source, List<BindingType> layout) throws ShaderException {
        RenderSystem.assertOnRenderThread();
        if (!isSupported()) {
            throw new ShaderException("Native compute is not supported by the active graphics device");
        }
        FrontendCommandEncoder encoder = encoder();
        if (encoder.isInRenderPass()) {
            throw new IllegalStateException("Cannot create a compute pipeline inside a render pass");
        }
        List<BindingType> bindings = List.copyOf(layout);
        if (encoder.backend() instanceof VulkanCommandEncoder vulkan) {
            return VulkanComputePipeline.compile(encoder, vulkan, name, source, bindings);
        }
        return OpenGlComputePipeline.compile(encoder, name, source, bindings);
    }

    private static FrontendCommandEncoder encoder() {
        return (FrontendCommandEncoder) RenderSystem.getDevice().createCommandEncoder();
    }

    @Override
    public final void dispatch(int x, int y, int z, List<? extends Binding> bindings) {
        this.validateState(bindings);
        if (x < 0 || y < 0 || z < 0 || x > this.limits.x || y > this.limits.y || z > this.limits.z) {
            throw new IllegalArgumentException("Compute work-group counts exceed the device limits: " + x + ", " + y + ", " + z);
        }
        if (x != 0 && y != 0 && z != 0) {
            this.execute(x, y, z, null, bindings);
        }
    }

    @Override
    public final void dispatchIndirect(GpuBufferSlice command, List<? extends Binding> bindings) {
        this.validateState(bindings);
        validateBuffer(command, GpuBuffer.USAGE_INDIRECT_PARAMETERS, 4, 12);
        this.execute(0, 0, 0, command, bindings);
    }

    private void validateState(List<? extends Binding> bindings) {
        RenderSystem.assertOnRenderThread();
        if (this.closed) {
            throw new IllegalStateException("Compute pipeline is closed");
        }
        if (this.encoder.isInRenderPass()) {
            throw new IllegalStateException("Cannot dispatch compute inside a render pass");
        }
        if (bindings.size() != this.layout.size()) {
            throw new IllegalArgumentException("Expected " + this.layout.size() + " compute bindings, got " + bindings.size());
        }
        for (int i = 0; i < bindings.size(); i++) {
            BindingType type = this.layout.get(i);
            if (type == BindingType.STORAGE_IMAGE && bindings.get(i) instanceof Image image) {
                validateStorageImage(image);
            } else if (type != BindingType.STORAGE_IMAGE && bindings.get(i) instanceof Buffer buffer) {
                boolean storage = type == BindingType.STORAGE_BUFFER;
                validateBuffer(buffer.slice(), storage ? STORAGE_BUFFER_USAGE : GpuBuffer.USAGE_UNIFORM,
                        storage ? this.limits.storageAlignment : this.limits.uniformAlignment, 1);
            } else {
                throw new IllegalArgumentException("Binding " + i + " must be " + type);
            }
        }
    }

    static void validateStorageImage(Image image) {
        var view = image.view();
        var texture = view.texture();
        Objects.requireNonNull(image.access(), "Storage image access");
        if (view.isClosed() || texture.isClosed() || (texture.usage() & STORAGE_IMAGE_USAGE) == 0
                || !texture.getFormat().hasColorAspect() || (texture.usage() & ArrayTexture.ARRAY_USAGE) != 0
                || texture.getDepthOrLayers() != 1 || view.mipLevels() != 1) {
            throw new IllegalArgumentException("Invalid storage image view");
        }
    }

    static void validateBuffer(GpuBufferSlice slice, int usage, long alignment, int minimumSize) {
        GpuBuffer buffer = slice.buffer();
        if (buffer.isClosed() || (buffer.usage() & usage) == 0 || slice.offset() < 0 || slice.offset() % alignment != 0
                || slice.length() < minimumSize || slice.length() > buffer.size() - slice.offset()) {
            throw new IllegalArgumentException("Invalid compute buffer slice: " + slice);
        }
    }

    protected abstract void execute(int x, int y, int z, @Nullable GpuBufferSlice indirect, List<? extends Binding> bindings);

    protected abstract void destroy();

    @Override
    public final void free() {
        RenderSystem.assertOnRenderThread();
        if (!this.closed) {
            this.closed = true;
            this.destroy();
        }
    }

    protected record Limits(long x, long y, long z, long uniformAlignment, long storageAlignment) {
    }
}
