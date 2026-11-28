package foundry.veil.impl.client.render.light;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.Veil;
import foundry.veil.api.client.render.light.data.AreaLightData;
import foundry.veil.api.client.render.light.renderer.DDALightRenderer;
import foundry.veil.api.client.render.light.renderer.InstancedLightRenderer;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import foundry.veil.api.client.render.rendertype.VeilRenderType;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;

import java.util.List;

@ApiStatus.Internal
public class AreaLightRenderer extends InstancedLightRenderer<AreaLightData> implements DDALightRenderer<AreaLightData> {

    private static final Identifier RENDER_TYPE = Veil.veilPath("light/area");
    private static final Identifier INSCATTERING_RENDER_TYPE = Veil.veilPath("light/inscattering/area");

    public AreaLightRenderer() {
        super(VertexFormat.builder(1).addAttribute("LightMatrix", GpuFormat.RGBA32_FLOAT, 4)
                .addAttribute("Color", GpuFormat.RGB32_FLOAT)
                .addAttribute("Size", GpuFormat.RG32_FLOAT)
                .addAttribute("NormalizedAngle", 4, GpuFormat.R16_UNORM)
                .addAttribute("Settings", GpuFormat.RGB32_FLOAT).build());
    }

    @Override
    protected @Nullable RenderType getRenderType(List<? extends LightRenderHandle<AreaLightData>> lights) {
        return VeilRenderType.get(RENDER_TYPE);
    }

    @Override
    protected @Nullable RenderType getInscatteringRenderType(List<? extends LightRenderHandle<AreaLightData>> lights) {
        return VeilRenderType.get(INSCATTERING_RENDER_TYPE);
    }

    @Override
    public void uploadVoxelGridUniforms(GpuTextureView voxelGridTexture, Vector3fc voxelGridOrigin) {
        for (Identifier id : List.of(RENDER_TYPE, INSCATTERING_RENDER_TYPE)) {
            RenderType type = VeilRenderType.get(id);
            if (type != null) DDALightRenderer.uploadVoxelGridUniforms(VeilRenderType.getShader(type), voxelGridTexture, voxelGridOrigin);
        }
    }
}
