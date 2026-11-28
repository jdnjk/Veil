package foundry.veil.impl.client.render.light;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.*;
import foundry.veil.Veil;
import foundry.veil.api.client.color.Colorc;
import foundry.veil.api.client.render.CullFrustum;
import foundry.veil.api.client.render.light.data.DirectionalLightData;
import foundry.veil.api.client.render.light.renderer.DDALightRenderer;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import foundry.veil.api.client.render.light.renderer.LightRenderer;
import foundry.veil.api.client.render.light.renderer.LightTypeRenderer;
import foundry.veil.api.client.render.rendertype.VeilRenderType;
import foundry.veil.api.client.render.vertex.VertexArray;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.Collection;
import java.util.LinkedList;
import java.util.List;

@ApiStatus.Internal
public class DirectionalLightRenderer implements DDALightRenderer<DirectionalLightData> {

    private static final Vector3f DIRECTION = new Vector3f();
    private static final Identifier RENDER_TYPE = Veil.veilPath("light/directional");

    private final List<LightHandle> lights;
    private final VertexArray vertexArray;

    private boolean freed;

    public DirectionalLightRenderer() {
        this.lights = new LinkedList<>();

        this.vertexArray = VertexArray.create();
        try (var storage = new ByteBufferBuilder(64)) {
            var builder = new BufferBuilder(storage, PrimitiveTopology.TRIANGLES, DefaultVertexFormat.POSITION);
            builder.addVertex(-1, -1, 0); builder.addVertex(3, -1, 0); builder.addVertex(-1, 3, 0);
            this.vertexArray.upload(builder.buildOrThrow(), VertexArray.DrawUsage.STATIC);
        }
    }

    @Override
    public LightRenderHandle<DirectionalLightData> addLight(DirectionalLightData light) {
        LightHandle handle = new LightHandle(light);
        this.lights.add(handle);
        return handle;
    }

    @Override
    public LightRenderHandle<DirectionalLightData> steal(LightRenderHandle<DirectionalLightData> handle) {
        if (!(handle instanceof LightHandle)) {
            handle.free();
            return this.addLight(handle.getLightData());
        }
        return handle;
    }

    @Override
    public void prepareLights(LightRenderer lightRenderer, CullFrustum frustum) {
    }

    @Override
    public void renderLights(LightRenderer lightRenderer) {
        if (this.lights.isEmpty()) {
            return;
        }

        RenderType renderType = VeilRenderType.get(RENDER_TYPE);
        if (renderType == null) {
            return;
        }

        for (LightHandle handle : this.lights) {
            DirectionalLightData light = handle.getLightData();
            this.vertexArray.drawInstancedWithRenderType(renderType, 1, shader -> {
                Colorc color = light.getColor();
                float brightness = light.getBrightness();
                shader.getUniformSafe("LightColor").setVector(color.red() * brightness, color.green() * brightness, color.blue() * brightness);
                shader.getUniformSafe("LightDirection").setVector(light.getDirection().normalize(DIRECTION));
                shader.getUniformSafe("Occluded").setFloat(light.isOcclusionEnabled() ? 1F : 0F);
            });
        }
    }

    @Override
    public Collection<? extends LightRenderHandle<DirectionalLightData>> getLights() {
        return this.lights;
    }

    @Override
    public int getVisibleLights() {
        return this.lights.size();
    }

    @Override
    public void free() {
        this.vertexArray.close();
        this.freed = true;
    }

    @Override
    public void uploadVoxelGridUniforms(GpuTextureView texture, Vector3fc origin) {
        RenderType type = VeilRenderType.get(RENDER_TYPE);
        if (type != null) DDALightRenderer.uploadVoxelGridUniforms(VeilRenderType.getShader(type), texture, origin);
    }

    private class LightHandle implements LightRenderHandle<DirectionalLightData> {

        private final DirectionalLightData data;

        private LightHandle(DirectionalLightData data) {
            this.data = data;
        }

        @Override
        public DirectionalLightData getLightData() {
            return this.data;
        }

        @Override
        public void markDirty() {
        }

        @Override
        public boolean isValid() {
            return !DirectionalLightRenderer.this.freed;
        }

        @Override
        public void free() {
            DirectionalLightRenderer.this.lights.remove(this);
        }
    }
}
