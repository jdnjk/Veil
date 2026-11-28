package foundry.veil.impl.client.render.gpu;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.backend.opengl.GlBuffer;
import com.mojang.renderpearl.backend.opengl.GlConst;
import com.mojang.renderpearl.backend.opengl.GlTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuBuffer;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.gpu.ComputePipeline;
import foundry.veil.mixin.gpu.FrontendRenderPassAccessor;
import foundry.veil.mixin.gpu.VulkanRenderPassAccessor;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkDescriptorBufferInfo;
import org.lwjgl.vulkan.VkDescriptorImageInfo;
import org.lwjgl.vulkan.VkWriteDescriptorSet;

import java.util.List;

import static org.lwjgl.opengl.GL43C.*;
import static org.lwjgl.vulkan.KHRPushDescriptor.vkCmdPushDescriptorSetKHR;
import static org.lwjgl.vulkan.VK10.*;

/** Graphics-only descriptors, kept separate from the regular RenderPearl uniforms. */
public final class GraphicsStorageBindings {
    private GraphicsStorageBindings() {}

    public enum Type {
        BUFFER(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER), IMAGE(VK_DESCRIPTOR_TYPE_STORAGE_IMAGE);

        private final int vkType;
        Type(int vkType) { this.vkType = vkType; }
        public int vkType() { return this.vkType; }
    }

    public record Slot(String name, Type type, int vkBinding, int glBinding, int stageFlags) {}

    public record Value(Slot slot, ComputePipeline.Binding resource) {
        public Value {
            if (slot.type() == Type.IMAGE && resource instanceof ComputePipeline.Image image) {
                NativeComputePipeline.validateStorageImage(image);
            } else if (slot.type() == Type.BUFFER && resource instanceof ComputePipeline.Buffer buffer) {
                NativeComputePipeline.validateBuffer(buffer.slice(), ComputePipeline.STORAGE_BUFFER_USAGE, storageOffsetAlignment(), 1);
            } else {
                throw new IllegalArgumentException("Invalid graphics resource " + slot.name());
            }
        }
    }

    private static long storageOffsetAlignment() {
        return ALIGNMENT.get();
    }

    private static final java.util.function.Supplier<Long> ALIGNMENT = com.google.common.base.Suppliers.memoize(() -> {
        RenderSystem.assertOnRenderThread();
        return VeilRenderSystem.isOpenGl() ? (long) glGetInteger(GL_SHADER_STORAGE_BUFFER_OFFSET_ALIGNMENT)
                : ExtendedGraphicsPipeline.vulkanStorageAlignment();
    });

    public static void bind(RenderPass pass, List<Value> bindings) {
        if (bindings.isEmpty()) return;
        var frontend = (FrontendRenderPassAccessor) pass;
        if (frontend.veil$getBackend() instanceof VulkanRenderPass vulkan) {
            var state = (VulkanRenderPassAccessor) vulkan;
            try (var stack = MemoryStack.stackPush()) {
                var writes = VkWriteDescriptorSet.calloc(bindings.size(), stack);
                for (int i = 0; i < bindings.size(); i++) {
                    var binding = bindings.get(i);
                    var write = writes.get(i).sType$Default().dstBinding(binding.slot().vkBinding()).descriptorCount(1).descriptorType(binding.slot().type().vkType());
                    switch (binding.resource()) {
                        case ComputePipeline.Buffer buffer -> {
                            GpuBufferSlice slice = buffer.slice();
                            var info = VkDescriptorBufferInfo.calloc(1, stack);
                            info.get(0).buffer(((VulkanGpuBuffer) slice.buffer()).vkBuffer()).offset(slice.offset()).range(slice.length());
                            write.pBufferInfo(info);
                        }
                        case ComputePipeline.Image image -> {
                            var info = VkDescriptorImageInfo.calloc(1, stack);
                            info.get(0).imageLayout(VK_IMAGE_LAYOUT_GENERAL).imageView(((VulkanGpuTextureView) image.view()).vkImageView());
                            write.pImageInfo(info);
                        }
                    }
                }
                vkCmdPushDescriptorSetKHR(state.veil$getCommandBuffer(), VK_PIPELINE_BIND_POINT_GRAPHICS,
                        state.veil$getPipeline().pipelineLayout(), 0, writes);
            }
        } else {
            for (var binding : bindings) {
                int slot = binding.slot().glBinding();
                switch (binding.resource()) {
                    case ComputePipeline.Buffer buffer -> {
                        var slice = buffer.slice();
                        glBindBufferRange(GL_SHADER_STORAGE_BUFFER, slot, ((GlBuffer) slice.buffer()).handle(), slice.offset(), slice.length());
                    }
                    case ComputePipeline.Image image -> {
                        var view = (GlTextureView) image.view();
                        int access = switch (image.access()) {
                            case READ_ONLY -> GL_READ_ONLY;
                            case WRITE_ONLY -> GL_WRITE_ONLY;
                            case READ_WRITE -> GL_READ_WRITE;
                        };
                        glBindImageTexture(slot, view.glId(), view.baseMipLevel(), false, 0, access, GlConst.toGlInternalId(view.texture().getFormat()));
                    }
                }
            }
            ((StorageRenderPass) pass).veil$usesStorage();
        }
    }

    public interface StorageRenderPass {
        void veil$usesStorage();
    }
}
