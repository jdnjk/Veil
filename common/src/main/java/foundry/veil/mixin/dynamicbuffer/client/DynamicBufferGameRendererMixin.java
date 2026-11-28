package foundry.veil.mixin.dynamicbuffer.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import foundry.veil.api.client.render.VeilRenderSystem;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
public class DynamicBufferGameRendererMixin {

    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Lorg/joml/Vector4f;ZZ)V"))
    private void veil$enableWorldDynamicBuffers(LevelRenderer renderer, GraphicsResourceAllocator allocator, boolean outline,
                                                CameraRenderState camera, GpuBufferSlice terrainFog, Vector4f fogColor,
                                                boolean sky, boolean consistentDepth, Operation<Void> original) {
        var manager = VeilRenderSystem.renderer().getDynamicBufferManger();
        manager.setEnabled(true);
        try {
            original.call(renderer, allocator, outline, camera, terrainFog, fogColor, sky, consistentDepth);
        } finally {
            manager.setEnabled(false);
        }
    }
}
