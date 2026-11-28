package foundry.veil.api.quasar.particle;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.serialization.Codec;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.rendertype.VeilRenderType;
import foundry.veil.api.client.render.vertex.VeilVertexFormat;
import foundry.veil.api.client.render.vertex.VertexArray;
import foundry.veil.api.quasar.registry.RenderStyleRegistry;
import foundry.veil.api.util.CodecUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.joml.*;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.NativeResource;

import java.lang.Math;
import java.nio.ByteBuffer;
import java.util.List;

/**
 * Defines how a particle emitter renders a set of particles.
 *
 * @author Ocelot, BL
 */
public abstract class RenderStyle implements NativeResource {

    public static final Codec<RenderStyle> CODEC = CodecUtil.registryOrLegacyCodec(RenderStyleRegistry.REGISTRY);

    protected VertexArray vertexArray;
    protected VertexFormat instanceFormat;
    protected final int bufferSize;

    public static final int MIN_PARTICLES = 400;

    public RenderStyle(int bufferSize) {
        this.bufferSize = bufferSize;
    }

    /**
     * Called after the Veil renderer is available, sets up anything necessary for rendering.
     *
     * @since 4.4.0
     */
    public void init() {
        if (this.bufferSize <= 0) {
            return;
        }

        this.instanceFormat = this.createInstanceFormat();
        if (this.instanceFormat.getVertexSize() != this.bufferSize) {
            throw new IllegalArgumentException("Instance stride does not match particle instance layout");
        }
        try (ByteBufferBuilder storage = new ByteBufferBuilder(RenderType.TRANSIENT_BUFFER_SIZE)) {
            this.vertexArray = VertexArray.create();
            this.vertexArray.upload(this.createMesh(storage), VertexArray.DrawUsage.STATIC);
        } catch (RuntimeException | Error failure) {
            this.free();
            throw failure;
        }
    }

    /**
     * Called before rendering any particles. This will not be fired if the emitter has no particles.
     *
     * @param particleCount The number of particles that will be rendered with {@link #render(List, Camera)}
     * @return Whether the particles are allowed to render
     * @since 1.3.0
     */
    public boolean setup(int particleCount) {
        return true;
    }

    /**
     * Called after rendering all particles.
     *
     * @since 1.3.0
     */
    public void clear() {
    }

    /**
     * Draws a list of particles using a batched VertexArray.
     *
     * @param particles A list of currently active particles
     * @param camera    The camera to use to render the particles
     * @since 4.4.0
     */
    public void render(List<QuasarParticle> particles, Camera camera) {
        if (particles.isEmpty()) {
            return;
        }

        var frustum = VeilRenderSystem.getCullingFrustum();
        List<QuasarParticle> visible = particles.stream().filter(particle ->
                frustum.testSphere(particle.getPosition(), particle.getRenderData().getRenderRadius())).toList();
        if (visible.isEmpty()) return;

        int start = 0;
        while (start < visible.size()) {
            RenderType type = visible.get(start).getRenderData().getRenderType();
            int end = start + 1;
            while (end < visible.size() && visible.get(end).getRenderData().getRenderType() == type) end++;
            if (type != null) this.drawBatch(type, visible.subList(start, end), camera);
            start = end;
        }
    }

    private void drawBatch(RenderType type, List<QuasarParticle> particles, Camera camera) {
        ByteBuffer instances = MemoryUtil.memAlloc(Math.multiplyExact(particles.size(), this.bufferSize));
        try {
            particles.forEach(particle -> this.putBufferData(particle, camera, instances));
            instances.flip();
            this.vertexArray.uploadVertexBuffer(VertexArray.INSTANCE_BUFFER, this.instanceFormat, instances, VertexArray.DrawUsage.STREAM);
            this.vertexArray.drawInstancedWithRenderType(type, particles.size());
        } finally {
            MemoryUtil.memFree(instances);
        }
    }

    /**
     * @return The render type to use for the specified particle.
     * @apiNote This is only called when the render data is marked dirty
     * @see RenderData#markDirty()
     * @since 1.3.0
     */
    public RenderType getRenderType(QuasarParticle particle, RenderData renderData) {
        boolean additive = renderData.isAdditive();
        TextureAtlasSprite atlasSprite = renderData.getAtlasSprite();
        if (atlasSprite != null) {
            return VeilRenderType.quasarParticle(atlasSprite.atlasLocation(), additive);
        }

        SpriteData spriteData = renderData.getSpriteData();
        if (spriteData != null) {
            return VeilRenderType.quasarParticle(spriteData.sprite(), additive);
        }

        return VeilRenderType.quasarParticle(RenderData.BLANK, additive);
    }

    @Override
    public void free() {
        if (this.vertexArray != null) {
            this.vertexArray.free();
            this.vertexArray = null;
        }
    }

    /**
     * @return The MeshData to use for each particle.
     * @since 4.4.0
     */
    protected abstract MeshData createMesh(ByteBufferBuilder storage);

    /** The format of the instance records written by {@link #putBufferData}. */
    protected abstract VertexFormat createInstanceFormat();

    private static final VertexFormat BUILTIN_INSTANCE_FORMAT = VertexFormat.builder(1)
            .addAttribute("ParticleMat", GpuFormat.RGBA32_FLOAT, 4)
            .addAttribute("Scale", GpuFormat.R32_FLOAT)
            .addAttribute("UV0Min", GpuFormat.RG32_FLOAT)
            .addAttribute("UV0Max", GpuFormat.RG32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA32_FLOAT)
            .addAttribute("UV2", GpuFormat.RG16_SINT)
            .build();

    /**
     * Put information about each particle into the vertex attribute array.
     *
     * @param particle The particle being loaded
     * @param camera   The camera rendering the particles
     * @param buffer   The buffer of the current VertexArray
     * @since 4.4.0
     */
    protected abstract void putBufferData(QuasarParticle particle, Camera camera, ByteBuffer buffer);

    @ApiStatus.Internal
    public static final class Cube extends RenderStyle {
        private static final Vector3fc[] CUBE_POSITIONS = {
                // TOP
                new Vector3f(1, 1, -1), new Vector3f(1, 1, 1), new Vector3f(-1, 1, 1), new Vector3f(-1, 1, -1),

                // BOTTOM
                new Vector3f(-1, -1, -1), new Vector3f(-1, -1, 1), new Vector3f(1, -1, 1), new Vector3f(1, -1, -1),

                // FRONT
                new Vector3f(-1, -1, 1), new Vector3f(-1, 1, 1), new Vector3f(1, 1, 1), new Vector3f(1, -1, 1),

                // BACK
                new Vector3f(1, -1, -1), new Vector3f(1, 1, -1), new Vector3f(-1, 1, -1), new Vector3f(-1, -1, -1),

                // LEFT
                new Vector3f(-1, -1, -1), new Vector3f(-1, 1, -1), new Vector3f(-1, 1, 1), new Vector3f(-1, -1, 1),

                // RIGHT
                new Vector3f(1, -1, 1), new Vector3f(1, 1, 1), new Vector3f(1, 1, -1), new Vector3f(1, -1, -1)
        };
        private static final float[] CUBE_NORMALS = {0, 1, 0, 0, -1, 0, 0, 0, 1, 0, 0, -1, -1, 0, 0, 1, 0, 0};

        public Cube() {
            super(Float.BYTES * 25 + Short.BYTES * 2);
        }

        @Override
        protected MeshData createMesh(ByteBufferBuilder storage) {
            BufferBuilder builder = new BufferBuilder(storage, PrimitiveTopology.QUADS, VeilVertexFormat.QUASAR_PARTICLE);

            for (int i = 0; i < 6; i++) {
                for (int j = 0; j < 4; j++) {
                    Vector3fc pos = CUBE_POSITIONS[i * 4 + j];

                    builder.addVertex(pos.x(), pos.y(), pos.z());
                    builder.setNormal(CUBE_NORMALS[i * 3], CUBE_NORMALS[i * 3 + 1], CUBE_NORMALS[i * 3 + 2]);
                }
            }

            return builder.buildOrThrow();
        }

        @Override
        protected VertexFormat createInstanceFormat() {
            return BUILTIN_INSTANCE_FORMAT;
        }

        @Override
        protected void putBufferData(QuasarParticle particle, Camera camera, ByteBuffer buffer) {
            RenderData renderData = particle.getRenderData();
            Vector3fc rotation = renderData.getRenderRotation();
            SpriteData spriteData = renderData.getSpriteData();

            Vec3 projectedView = camera.position();
            Vector3f renderOffset = new Vector3f();
            Vector3dc renderPosition = renderData.getRenderPosition();
            renderOffset.set(
                    (float) (renderPosition.x() - projectedView.x),
                    (float) (renderPosition.y() - projectedView.y),
                    (float) (renderPosition.z() - projectedView.z));

            Matrix4f transformationMatrix = new Matrix4f()
                    .translate(renderOffset.x, renderOffset.y, renderOffset.z)
                    .rotate(new Quaternionf().rotationXYZ(rotation.x(), rotation.y(), rotation.z()));
            transformationMatrix.get(buffer.position(), buffer);

            buffer.position(buffer.position() + Float.BYTES * 16);

            buffer.putFloat(renderData.getRenderRadius());

            float uMin = 0;
            float vMin = 0;
            float uMax = 1;
            float vMax = 1;
            if (spriteData != null) {
                uMin = spriteData.u(renderData.getRenderAge(), renderData.getAgePercent(), uMin);
                uMax = spriteData.u(renderData.getRenderAge(), renderData.getAgePercent(), uMax);
                vMin = spriteData.v(renderData.getRenderAge(), renderData.getAgePercent(), vMin);
                vMax = spriteData.v(renderData.getRenderAge(), renderData.getAgePercent(), vMax);
            }
            buffer.putFloat(uMin);
            buffer.putFloat(vMin);
            buffer.putFloat(uMax);
            buffer.putFloat(vMax);

            buffer.putFloat(renderData.getRed());
            buffer.putFloat(renderData.getGreen());
            buffer.putFloat(renderData.getBlue());
            buffer.putFloat(renderData.getAlpha());

            int packedLight = renderData.getPackedLight();
            buffer.putShort((short) ((packedLight & 65535)));
            buffer.putShort((short) ((packedLight >> 16 & 65535)));
        }
    }

    @ApiStatus.Internal
    public static final class Billboard extends RenderStyle {

        private static final Vector3fc[] PLANE_POSITIONS = {
                // plane from -1 to 1 on Y axis and -1 to 1 on X axis
                new Vector3f(1, -1, 0), new Vector3f(1, 1, 0), new Vector3f(-1, 1, 0), new Vector3f(-1, -1, 0),
        };

        public Billboard() {
            super(Float.BYTES * 25 + Short.BYTES * 2);
        }

        @Override
        protected MeshData createMesh(ByteBufferBuilder storage) {
            BufferBuilder builder = new BufferBuilder(storage, PrimitiveTopology.QUADS, VeilVertexFormat.QUASAR_PARTICLE);

            for (int j = 0; j < 4; j++) {
                Vector3fc pos = PLANE_POSITIONS[j];

                builder.addVertex(pos.x(), pos.y(), pos.z());
                builder.setNormal(0, 0, -1);
            }

            return builder.buildOrThrow();
        }

        @Override
        protected VertexFormat createInstanceFormat() {
            return BUILTIN_INSTANCE_FORMAT;
        }

        @Override
        protected void putBufferData(QuasarParticle particle, Camera camera, ByteBuffer buffer) {
            RenderData renderData = particle.getRenderData();
            Quaternionf faceCameraRotation = new Quaternionf(camera.rotation());
            Vector3fc rotation = renderData.getRenderRotation();
            SpriteData spriteData = renderData.getSpriteData();

            Vec3 projectedView = camera.position();
            Vector3f renderOffset = new Vector3f();
            Vector3dc renderPosition = renderData.getRenderPosition();
            renderOffset.set(
                    (float) (renderPosition.x() - projectedView.x),
                    (float) (renderPosition.y() - projectedView.y),
                    (float) (renderPosition.z() - projectedView.z));

            Matrix4f transformationMatrix = new Matrix4f()
                    .translate(renderOffset.x, renderOffset.y, renderOffset.z)
                    .rotate(faceCameraRotation.rotateXYZ(rotation.x(), rotation.y(), rotation.z()));
            transformationMatrix.get(buffer.position(), buffer);

            buffer.position(buffer.position() + Float.BYTES * 16);

            buffer.putFloat(renderData.getRenderRadius());

            float uMin = 0;
            float vMin = 0;
            float uMax = 1;
            float vMax = 1;
            if (spriteData != null) {
                uMin = spriteData.u(renderData.getRenderAge(), renderData.getAgePercent(), uMin);
                uMax = spriteData.u(renderData.getRenderAge(), renderData.getAgePercent(), uMax);
                vMin = spriteData.v(renderData.getRenderAge(), renderData.getAgePercent(), vMin);
                vMax = spriteData.v(renderData.getRenderAge(), renderData.getAgePercent(), vMax);
            }
            buffer.putFloat(uMin);
            buffer.putFloat(vMin);
            buffer.putFloat(uMax);
            buffer.putFloat(vMax);

            buffer.putFloat(renderData.getRed());
            buffer.putFloat(renderData.getGreen());
            buffer.putFloat(renderData.getBlue());
            buffer.putFloat(renderData.getAlpha());

            int packedLight = renderData.getPackedLight();
            buffer.putShort((short) ((packedLight & 65535)));
            buffer.putShort((short) ((packedLight >> 16 & 65535)));
        }
    }
}
