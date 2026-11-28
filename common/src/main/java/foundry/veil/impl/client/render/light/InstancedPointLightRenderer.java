package foundry.veil.impl.client.render.light;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.Veil;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.*;
import foundry.veil.api.client.render.rendertype.VeilRenderType;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;

import java.util.List;

@ApiStatus.Internal
public class InstancedPointLightRenderer extends IndirectLightRenderer<PointLightData> implements DDALightRenderer<PointLightData> {

    private static final Identifier RENDER_TYPE = Veil.veilPath("light/point");
    private static final Identifier INSCATTERING_RENDER_TYPE = Veil.veilPath("light/inscattering/point");

    public InstancedPointLightRenderer() {
        super(VertexFormat.builder(1).addAttribute("LightPosition", GpuFormat.RGB32_FLOAT)
                .addAttribute("Color", GpuFormat.RGB32_FLOAT)
                .addAttribute("Settings", GpuFormat.RGB32_FLOAT).build(), 0, 6 * Float.BYTES);
    }

    @Override
    protected @Nullable RenderType getRenderType(List<? extends LightRenderHandle<PointLightData>> lights) {
        return VeilRenderType.get(RENDER_TYPE);
    }

    @Override
    protected @Nullable RenderType getInscatteringRenderType(List<? extends LightRenderHandle<PointLightData>> lights) {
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
