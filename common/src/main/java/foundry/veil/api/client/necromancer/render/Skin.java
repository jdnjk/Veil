package foundry.veil.api.client.necromancer.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.buffers.TransientMemory;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import foundry.veil.api.client.necromancer.Skeleton;
import foundry.veil.api.client.render.MatrixStack;
import foundry.veil.api.client.render.vertex.VertexArray;
import it.unimi.dsi.fastutil.floats.FloatList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.objects.Object2IntArrayMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.ApiStatus;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Matrix4x3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.NativeResource;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * <p>A skinned mesh that can be drawn with any {@link Skeleton} that has matching bone names.</p>
 *
 * <p>Since 26.3 the mesh is a backend agnostic {@link VertexArray}. Bone data is uploaded every draw into transient
 * uniform memory and bound as the {@code NecromancerBones} uniform block, per instance data is uploaded into transient
 * vertex memory and bound as the instanced vertex stream.</p>
 */
public class Skin implements NativeResource {

    /**
     * The number of {@code BoneData} entries in the {@code NecromancerBones} uniform block of the skinned mesh shader.
     * This must match {@code NECROMANCER_BONE_BUFFER_SIZE} in {@code veil:necromancer/skinned_mesh}. It is fixed so the
     * block stays well below common uniform block size limits, and draws are split into multiple instanced draws when
     * a batch needs more bones than this.
     */
    public static final int BONE_BUFFER_ENTRIES = Skeleton.MAX_BONES;
    /**
     * The size of the {@code NecromancerBones} uniform block in bytes.
     */
    public static final int BONE_BUFFER_SIZE = BONE_BUFFER_ENTRIES * Skeleton.UNIFORM_STRIDE;
    /**
     * The size of a single instance in the instanced vertex stream.
     */
    public static final int INSTANCE_SIZE = 8;

    /**
     * Per-vertex skin data: position, uv, signed normal and the bone index.
     */
    public static final VertexFormat VERTEX_FORMAT = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            // 3 component 8 bit formats are not universally supported as vertex inputs, so read 4 and ignore the bone index byte
            .addAttribute("Normal", 3, GpuFormat.RGBA8_SNORM)
            .addAttribute("BoneIndex", GpuFormat.R8_UINT)
            .build();
    /**
     * Per-instance data: packed overlay, packed light and the model color. The last two bytes are padding.
     */
    public static final VertexFormat INSTANCE_FORMAT = VertexFormat.builder(1)
            .addAttribute("PackedOverlay", GpuFormat.R8_UINT)
            .addAttribute("PackedLight", GpuFormat.R8_UINT)
            .addAttribute("ModelColor", 6, GpuFormat.RGBA8_UNORM)
            .build();

    private final VertexArray vertexArray;
    private final Object2IntMap<String> boneIds;
    private final Vector4f color;

    private final Matrix3f normalMatrix;
    private Matrix4x3f[] matrixStack;
    private Quaternionf[] orientationStack;

    public Skin(VertexArray vertexArray, Object2IntMap<String> boneIds) {
        this.vertexArray = vertexArray;
        this.boneIds = boneIds;
        this.color = new Vector4f();

        this.normalMatrix = new Matrix3f();
        this.matrixStack = null;
        this.orientationStack = null;
    }

    /**
     * Draws all specified skeletons with this skin.
     *
     * @param renderType    The render type to draw with. This must use a Veil shader compatible with {@link #VERTEX_FORMAT} and {@link #INSTANCE_FORMAT}
     * @param transforms    The base transform of each skeleton
     * @param skeletons     The skeletons to draw
     * @param instancedData The instance data for each skeleton, {@link #INSTANCE_SIZE} bytes each, starting at position 0
     * @param boneData      A scratch buffer of at least {@link #BONE_BUFFER_SIZE} bytes to store bone data in
     * @param partialTicks  The partial ticks for each skeleton
     */
    @ApiStatus.Internal
    public void render(RenderType renderType, List<Matrix4x3f> transforms, List<Skeleton> skeletons, ByteBuffer instancedData, ByteBuffer boneData, FloatList partialTicks) {
        if (skeletons.isEmpty() || this.boneIds.isEmpty() || this.vertexArray.getIndexCount() == 0) {
            return;
        }

        int boneCount = this.getSkeletonDataSize();
        if (boneCount > BONE_BUFFER_ENTRIES) {
            throw new IllegalStateException("Skin has too many bones: " + boneCount + " > " + BONE_BUFFER_ENTRIES);
        }

        Skeleton first = skeletons.getFirst();
        int maxDepth = first.getMaxDepth();
        if (this.matrixStack == null || this.matrixStack.length < maxDepth) {
            this.matrixStack = new Matrix4x3f[maxDepth];
            this.orientationStack = new Quaternionf[maxDepth];
            for (int i = 0; i < maxDepth; i++) {
                this.matrixStack[i] = new Matrix4x3f();
                this.orientationStack[i] = new Quaternionf();
            }
        }

        GpuDevice device = RenderSystem.getDevice();
        int uniformAlignment = device.getDeviceInfo().limits().minUniformOffsetAlignment();
        int skeletonDataSize = Skeleton.UNIFORM_STRIDE * boneCount;
        int instancesPerDraw = Math.max(1, BONE_BUFFER_ENTRIES / boneCount);

        for (int start = 0; start < skeletons.size(); start += instancesPerDraw) {
            int count = Math.min(instancesPerDraw, skeletons.size() - start);

            // Store bone data. The uniform block always has a fixed size, so zero the unused tail
            MemoryUtil.memSet(boneData.clear(), 0);
            for (int i = 0; i < count; i++) {
                Skeleton skeleton = skeletons.get(start + i);
                for (int j = 0; j < maxDepth; j++) {
                    this.matrixStack[j].identity();
                }
                boneData.position(i * skeletonDataSize);
                skeleton.storeInstancedData(
                        boneData,
                        skeleton.roots,
                        this.boneIds,
                        0,
                        this.color,
                        this.normalMatrix,
                        transforms.get(start + i),
                        this.matrixStack,
                        this.orientationStack,
                        partialTicks.getFloat(start + i)
                );
            }
            boneData.clear().limit(BONE_BUFFER_SIZE);

            // Upload into transient memory so every draw in the frame reads its own data
            TransientMemory memory = device.createCommandEncoder().transientMemory();
            GpuBufferSlice bones = memory.uploadGpu(boneData, uniformAlignment, GpuBuffer.USAGE_UNIFORM);
            GpuBufferSlice instances = memory.uploadGpu(MemoryUtil.memSlice(instancedData, start * INSTANCE_SIZE, count * INSTANCE_SIZE), 4, GpuBuffer.USAGE_VERTEX);

            this.vertexArray.setVertexBuffer(VertexArray.INSTANCE_BUFFER, INSTANCE_FORMAT, instances);
            this.vertexArray.drawInstancedWithRenderType(renderType, count, shader -> {
                shader.setUniformBlock("NecromancerBones", bones);
                shader.getUniformSafe("NecromancerBoneCount").setInt(boneCount);
            });
        }
    }

    public VertexArray getVertexArray() {
        return this.vertexArray;
    }

    public int getSkeletonDataSize() {
        return this.boneIds.size();
    }

    /**
     * @return A new empty vertex array for a skin. The vertex format is defined when the skin data is uploaded
     */
    public static VertexArray createVertexArray() {
        RenderSystem.assertOnRenderThread();
        return VertexArray.create();
    }

    @Override
    public void free() {
        this.vertexArray.free();
    }

    public static Builder builder(int textureWidth, int textureHeight) {
        return new Builder(textureWidth, textureHeight);
    }

    public static class Builder {
        private static final Vector3f POS = new Vector3f();
        private static final Vector3f NORMAL = new Vector3f();

        private final VertexArray vertexArray;
        private final ByteBufferBuilder vertices;
        private final IntList indices;
        private final List<String> boneNames;
        private final float textureWidth;
        private final float textureHeight;
        private final Matrix4f position;
        private final Matrix3f normal;

        private int nextIndex;

        private Builder(float textureWidth, float textureHeight) {
            this.vertexArray = createVertexArray();
            this.vertices = new ByteBufferBuilder(Skeleton.MAX_BONES * 24 * 24);
            this.indices = new IntArrayList();
            this.boneNames = new ArrayList<>();
            this.textureWidth = textureWidth;
            this.textureHeight = textureHeight;
            this.position = new Matrix4f();
            this.normal = new Matrix3f();

            this.nextIndex = 0;
        }

        private static byte normalIntValue(float value) {
            return (byte) ((int) (Mth.clamp(value, -1.0F, 1.0F) * 127.0F) & 0xFF);
        }

        public Builder startBone(String boneId) {
            if (this.boneNames.contains(boneId)) {
                throw new IllegalStateException("Bone '" + boneId + "' has already defined mesh data");
            }
            if (this.boneNames.size() >= Skeleton.MAX_BONES) {
                throw new IllegalStateException("Too many bones defined. Max is " + Skeleton.MAX_BONES);
            }

            this.boneNames.add(boneId);
            return this;
        }

        public Builder setTransform(MatrixStack stack) {
            return this.setTransform(stack.position());
        }

        public Builder setTransform(PoseStack stack) {
            return this.setTransform(stack.last());
        }

        public Builder setTransform(PoseStack.Pose pose) {
            return this.setTransform(pose.pose());
        }

        public Builder setTransform(Matrix4fc position) {
            this.position.set(position);
            this.position.normal(this.normal);
            return this;
        }

        public Builder addVertex(float x, float y, float z, float u, float v, float normalX, float normalY, float normalZ) {
            if (this.boneNames.isEmpty()) {
                throw new IllegalStateException("No bone specified. Call #startBone(String) to start building a mesh.");
            }

            this.position.transformPosition(x, y, z, POS);
            this.normal.transform(normalX, normalY, normalZ, NORMAL);
            long pointer = this.vertices.reserve(24);
            MemoryUtil.memPutFloat(pointer, POS.x);
            MemoryUtil.memPutFloat(pointer + 4, POS.y);
            MemoryUtil.memPutFloat(pointer + 8, POS.z);
            MemoryUtil.memPutFloat(pointer + 12, u);
            MemoryUtil.memPutFloat(pointer + 16, v);
            MemoryUtil.memPutByte(pointer + 20, normalIntValue(NORMAL.x));
            MemoryUtil.memPutByte(pointer + 21, normalIntValue(NORMAL.y));
            MemoryUtil.memPutByte(pointer + 22, normalIntValue(NORMAL.z));
            MemoryUtil.memPutByte(pointer + 23, (byte) (this.boneNames.size() - 1));
            return this;
        }

        public Builder addIndex(int index) {
            this.indices.add(index);
            if (index > this.nextIndex) {
                this.nextIndex = index + 1;
            }
            return this;
        }

        public Builder addQuadIndices(int index) {
            this.addIndex(index);
            this.addIndex(index + 1);
            this.addIndex(index + 2);
            this.addIndex(index + 2);
            this.addIndex(index + 3);
            this.addIndex(index);
            return this;
        }

        public Skin.Builder addCube(
                float xSize, float ySize, float zSize,
                float xOffset, float yOffset, float zOffset,
                float xInflate, float yInflate, float zInflate,
                float uOffset, float vOffset, boolean mirrored) {
            float minX = xOffset - xInflate, minY = yOffset - yInflate, minZ = zOffset - zInflate;
            float maxX = xOffset + xSize + xInflate, maxY = yOffset + ySize + yInflate, maxZ = zOffset + zSize + zInflate;

            float u0 = uOffset, u1 = u0 + zSize, u2 = u1 + xSize, u3 = u2 + zSize, u4 = u3 + xSize;
            u0 /= this.textureWidth;
            u1 /= this.textureWidth;
            u2 /= this.textureWidth;
            u3 /= this.textureWidth;
            u4 /= this.textureWidth;
            float topBottomU0 = uOffset + zSize, topBottomU1 = topBottomU0 + xSize, topBottomU2 = topBottomU1 + xSize;
            topBottomU0 /= this.textureWidth;
            topBottomU1 /= this.textureWidth;
            topBottomU2 /= this.textureWidth;

            float v0 = vOffset, v1 = v0 + zSize, v2 = v1 + ySize;
            v0 /= this.textureHeight;
            v1 /= this.textureHeight;
            v2 /= this.textureHeight;

            // A little gross, but should work in every case.
            if (!mirrored) {
                // Up
                this.addVertex(minX, maxY, minZ, topBottomU1, v1, 0.0F, 1.0F, 0.0F);
                this.addVertex(minX, maxY, maxZ, topBottomU1, v0, 0.0F, 1.0F, 0.0F);
                this.addVertex(maxX, maxY, maxZ, topBottomU0, v0, 0.0F, 1.0F, 0.0F);
                this.addVertex(maxX, maxY, minZ, topBottomU0, v1, 0.0F, 1.0F, 0.0F);

                // Down
                this.addVertex(maxX, minY, maxZ, topBottomU1, v0, 0.0F, -1.0F, 0.0F);
                this.addVertex(minX, minY, maxZ, topBottomU2, v0, 0.0F, -1.0F, 0.0F);
                this.addVertex(minX, minY, minZ, topBottomU2, v1, 0.0F, -1.0F, 0.0F);
                this.addVertex(maxX, minY, minZ, topBottomU1, v1, 0.0F, -1.0F, 0.0F);

                // East
                this.addVertex(maxX, minY, maxZ, u0, v2, 1.0F, 0.0F, 0.0F);
                this.addVertex(maxX, minY, minZ, u1, v2, 1.0F, 0.0F, 0.0F);
                this.addVertex(maxX, maxY, minZ, u1, v1, 1.0F, 0.0F, 0.0F);
                this.addVertex(maxX, maxY, maxZ, u0, v1, 1.0F, 0.0F, 0.0F);

                // West
                this.addVertex(minX, minY, minZ, u2, v2, -1.0F, 0.0F, 0.0F);
                this.addVertex(minX, minY, maxZ, u3, v2, -1.0F, 0.0F, 0.0F);
                this.addVertex(minX, maxY, maxZ, u3, v1, -1.0F, 0.0F, 0.0F);
                this.addVertex(minX, maxY, minZ, u2, v1, -1.0F, 0.0F, 0.0F);

                // North
                this.addVertex(maxX, minY, minZ, u1, v2, 0.0F, 0.0F, -1.0F);
                this.addVertex(minX, minY, minZ, u2, v2, 0.0F, 0.0F, -1.0F);
                this.addVertex(minX, maxY, minZ, u2, v1, 0.0F, 0.0F, -1.0F);
                this.addVertex(maxX, maxY, minZ, u1, v1, 0.0F, 0.0F, -1.0F);

                // South
                this.addVertex(minX, minY, maxZ, u3, v2, 0.0F, 0.0F, 1.0F);
                this.addVertex(maxX, minY, maxZ, u4, v2, 0.0F, 0.0F, 1.0F);
                this.addVertex(maxX, maxY, maxZ, u4, v1, 0.0F, 0.0F, 1.0F);
                this.addVertex(minX, maxY, maxZ, u3, v1, 0.0F, 0.0F, 1.0F);
            } else {
                // Up, mirrored
                this.addVertex(minX, maxY, minZ, topBottomU0, v1, 0.0F, 1.0F, 0.0F);
                this.addVertex(minX, maxY, maxZ, topBottomU0, v0, 0.0F, 1.0F, 0.0F);
                this.addVertex(maxX, maxY, maxZ, topBottomU1, v0, 0.0F, 1.0F, 0.0F);
                this.addVertex(maxX, maxY, minZ, topBottomU1, v1, 0.0F, 1.0F, 0.0F);

                // Down, mirrored
                this.addVertex(maxX, minY, maxZ, topBottomU2, v0, 0.0F, -1.0F, 0.0F);
                this.addVertex(minX, minY, maxZ, topBottomU1, v0, 0.0F, -1.0F, 0.0F);
                this.addVertex(minX, minY, minZ, topBottomU1, v1, 0.0F, -1.0F, 0.0F);
                this.addVertex(maxX, minY, minZ, topBottomU2, v1, 0.0F, -1.0F, 0.0F);

                // East, mirrored
                this.addVertex(maxX, minY, maxZ, u3, v2, 1.0F, 0.0F, 0.0F);
                this.addVertex(maxX, minY, minZ, u2, v2, 1.0F, 0.0F, 0.0F);
                this.addVertex(maxX, maxY, minZ, u2, v1, 1.0F, 0.0F, 0.0F);
                this.addVertex(maxX, maxY, maxZ, u3, v1, 1.0F, 0.0F, 0.0F);

                // West, mirrored
                this.addVertex(minX, minY, minZ, u1, v2, -1.0F, 0.0F, 0.0F);
                this.addVertex(minX, minY, maxZ, u0, v2, -1.0F, 0.0F, 0.0F);
                this.addVertex(minX, maxY, maxZ, u0, v1, -1.0F, 0.0F, 0.0F);
                this.addVertex(minX, maxY, minZ, u1, v1, -1.0F, 0.0F, 0.0F);

                // North, mirrored
                this.addVertex(maxX, minY, minZ, u2, v2, 0.0F, 0.0F, -1.0F);
                this.addVertex(minX, minY, minZ, u1, v2, 0.0F, 0.0F, -1.0F);
                this.addVertex(minX, maxY, minZ, u1, v1, 0.0F, 0.0F, -1.0F);
                this.addVertex(maxX, maxY, minZ, u2, v1, 0.0F, 0.0F, -1.0F);

                // South, mirrored
                this.addVertex(minX, minY, maxZ, u4, v2, 0.0F, 0.0F, 1.0F);
                this.addVertex(maxX, minY, maxZ, u3, v2, 0.0F, 0.0F, 1.0F);
                this.addVertex(maxX, maxY, maxZ, u3, v1, 0.0F, 0.0F, 1.0F);
                this.addVertex(minX, maxY, maxZ, u4, v1, 0.0F, 0.0F, 1.0F);
            }

            for (int i = 0; i < 6; i++) {
                this.addQuadIndices(this.nextIndex());
            }

            return this;
        }

        public Builder addTri(
                float x1, float y1, float z1, float u1, float v1,
                float x2, float y2, float z2, float u2, float v2,
                float x3, float y3, float z3, float u3, float v3,
                float normalX, float normalY, float normalZ) {
            this.vertices.reserve(72);
            this.addVertex(x1, y1, z1, u1, v1, normalX, normalY, normalZ);
            this.addVertex(x2, y2, z2, u2, v2, normalX, normalY, normalZ);
            this.addVertex(x3, y3, z3, u3, v3, normalX, normalY, normalZ);
            this.addIndex(this.nextIndex());
            this.addIndex(this.nextIndex());
            this.addIndex(this.nextIndex());
            return this;
        }

        public Builder addFace(
                float x1, float y1, float z1, float u1, float v1,
                float x2, float y2, float z2, float u2, float v2,
                float x3, float y3, float z3, float u3, float v3,
                float x4, float y4, float z4, float u4, float v4,
                float normalX, float normalY, float normalZ) {
            this.vertices.reserve(96);
            this.addVertex(x1, y1, z1, u1, v1, normalX, normalY, normalZ);
            this.addVertex(x2, y2, z2, u2, v2, normalX, normalY, normalZ);
            this.addVertex(x3, y3, z3, u3, v3, normalX, normalY, normalZ);
            this.addVertex(x4, y4, z4, u4, v4, normalX, normalY, normalZ);
            this.addQuadIndices(this.nextIndex());
            return this;
        }

        public int nextIndex() {
            return this.nextIndex;
        }

        private void storeIndices(IndexType indexType, ByteBuffer buffer) {
            for (int i = 0; i < this.indices.size(); i++) {
                int index = this.indices.getInt(i);
                switch (indexType) {
                    case SHORT -> buffer.putShort(i * 2, (short) index);
                    case INT -> buffer.putInt(i * 4, index);
                }
            }
        }

        public Skin build() {
            ByteBuffer indices = null;
            try (this.vertices; ByteBufferBuilder.Result result = this.vertices.build()) {
                if (result == null) {
                    throw new IllegalStateException("No mesh data provides to skin");
                }
                this.vertexArray.uploadVertexBuffer(VertexArray.VERTEX_BUFFER, VERTEX_FORMAT, result.byteBuffer(), VertexArray.DrawUsage.STATIC);

                // Allocate and store index buffer
                IndexType indexType = IndexType.least(Math.max(this.nextIndex - 1, 0));
                indices = MemoryUtil.memAlloc(this.indices.size() * indexType.bytes);
                this.storeIndices(indexType, indices);
                this.vertexArray.uploadIndexBuffer(indices, indexType);

                Object2IntMap<String> boneIds = new Object2IntArrayMap<>(this.boneNames.size());
                boneIds.defaultReturnValue(-1);
                for (int i = 0; i < this.boneNames.size(); i++) {
                    boneIds.put(this.boneNames.get(i), i);
                }

                return new Skin(this.vertexArray, Object2IntMaps.unmodifiable(boneIds));
            } finally {
                MemoryUtil.memFree(indices);
            }
        }
    }
}
