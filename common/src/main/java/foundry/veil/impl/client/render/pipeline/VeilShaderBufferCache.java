package foundry.veil.impl.client.render.pipeline;

import foundry.veil.api.client.registry.VeilShaderBufferRegistry;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.VeilShaderBufferLayout;
import foundry.veil.api.client.render.shader.block.ShaderBlock;
import foundry.veil.api.client.render.shader.program.ShaderProgram;
import foundry.veil.impl.client.render.LayoutSerializer;
import foundry.veil.impl.client.render.shader.block.LayoutShaderBlockImpl;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.NativeResource;

import java.util.HashMap;
import java.util.Map;

/** Owns buffer storage for registered layouts. Draws resolve a live buffer by name. */
@ApiStatus.Internal
public final class VeilShaderBufferCache implements NativeResource {
    private final Map<VeilShaderBufferLayout<?>, LayoutShaderBlockImpl<?>> blocks = new HashMap<>();

    public void onShaderCompile(Map<Identifier, ShaderProgram> updatedPrograms) {
        VeilShaderBufferRegistry.REGISTRY.stream().forEach(layout -> {
            LayoutShaderBlockImpl<?> existing = this.blocks.get(layout);
            boolean usedByUpdates = updatedPrograms.values().stream().anyMatch(program -> program.hasUniformBlock(layout.name()));
            if (existing == null && !usedByUpdates) return;

            LayoutShaderBlockImpl<?> block = this.blocks.computeIfAbsent(layout, LayoutSerializer::create);
            var references = block.getReferencedShaders();
            references.removeAll(updatedPrograms.keySet());
            updatedPrograms.forEach((id, program) -> {
                if (program.hasUniformBlock(layout.name())) references.add(id);
            });
            if (references.isEmpty()) {
                this.blocks.remove(layout);
                block.free();
            } else {
                VeilRenderSystem.bind(layout.name(), block);
            }
        });
    }

    public void bind() {
        this.blocks.forEach((layout, block) -> VeilRenderSystem.bind(layout.name(), block));
    }

    @SuppressWarnings("unchecked")
    public <T> @Nullable ShaderBlock<T> getBlock(VeilShaderBufferLayout<T> layout) {
        if (VeilShaderBufferRegistry.REGISTRY.getId(layout) < 0) {
            throw new IllegalArgumentException("Unregistered shader block layout: " + layout.name());
        }
        return (ShaderBlock<T>) this.blocks.get(layout);
    }

    public void bind(VeilShaderBufferLayout<?> layout) {
        ShaderBlock<?> block = this.getBlock(layout);
        if (block != null) VeilRenderSystem.bind(layout.name(), block);
    }

    public void unbind(VeilShaderBufferLayout<?> layout) {
        ShaderBlock<?> block = this.getBlock(layout);
        if (block != null) VeilRenderSystem.unbind(block);
    }

    @Override
    public void free() {
        this.blocks.values().forEach(LayoutShaderBlockImpl::free);
        this.blocks.clear();
    }
}
