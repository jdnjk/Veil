package foundry.veil.api.client.render.shader.uniform;

import org.jetbrains.annotations.ApiStatus;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;

/**
 * <p>A CPU side uniform block using the std140 layout rules.</p>
 *
 * <p>Minecraft 26.3 removed the old shader uniform API: there is no shader object to query uniform locations from and no
 * per uniform setters. Uniforms are declared through a {@code BindGroupLayout} and uploaded as one buffer, so Veil now
 * stores uniform values in this block and uploads it when the pipeline is bound.</p>
 *
 * <p>Values set through this block take effect the next time the program is bound, not immediately.</p>
 *
 * @author Ocelot
 */
public final class VeilUniformBlock {

    private static final int FLOAT_SIZE = 4;
    private static final int INT_SIZE = 4;
    private static final int VEC3_ALIGNMENT = 16;
    private static final int MAT4_SIZE = 64;

    private final Map<String, Integer> offsets;
    private ByteBuffer data;
    private int cursor;
    private int blockAlignment = 16;

    public VeilUniformBlock() {
        this.offsets = new HashMap<>();
        this.data = ByteBuffer.allocateDirect(256).order(ByteOrder.nativeOrder());
    }

    /**
     * Declares a uniform of the specified size at the current end of the block.
     *
     * @param name The name of the uniform
     * @param size The size of the uniform in bytes, already aligned for std140
     * @return The byte offset of the uniform
     */
    @ApiStatus.Internal
    public int declare(String name, int size) {
        return this.declare(name, size, VEC3_ALIGNMENT);
    }

    /**
     * Declares a uniform of the specified size at the current end of the block.
     *
     * @param name      The name of the uniform
     * @param size      The size of the uniform in bytes, already aligned for std140
     * @param alignment The required byte alignment of the uniform
     * @return The byte offset of the uniform
     */
    @ApiStatus.Internal
    public int declare(String name, int size, int alignment) {
        this.blockAlignment = Math.max(this.blockAlignment, alignment);
        int offset = Math.ceilDiv(this.cursor, alignment) * alignment;
        this.cursor = offset + size;
        this.ensureCapacity(this.size());
        this.offsets.put(name, offset);
        return offset;
    }

    /**
     * @param name The name of the uniform
     * @return The byte offset of the uniform, or <code>-1</code> if it is not declared
     */
    public int offsetOf(String name) {
        Integer offset = this.offsets.get(name);
        return offset != null ? offset : -1;
    }

    public void set(String name, float value) {
        this.data.putFloat(this.requireOffset(name), value);
    }

    public void set(String name, int value) {
        this.data.putInt(this.requireOffset(name), value);
    }

    public void set(String name, boolean value) {
        this.set(name, value ? 1 : 0);
    }

    public void set(String name, Vector2f value) {
        int offset = this.requireOffset(name);
        this.data.putFloat(offset, value.x);
        this.data.putFloat(offset + 4, value.y);
    }

    public void set(String name, Vector3f value) {
        int offset = this.requireOffset(name);
        this.data.putFloat(offset, value.x);
        this.data.putFloat(offset + 4, value.y);
        this.data.putFloat(offset + 8, value.z);
    }

    public void set(String name, Vector4f value) {
        int offset = this.requireOffset(name);
        this.data.putFloat(offset, value.x);
        this.data.putFloat(offset + 4, value.y);
        this.data.putFloat(offset + 8, value.z);
        this.data.putFloat(offset + 12, value.w);
    }

    /**
     * Writes a mat3 as three std140 aligned columns.
     *
     * @param name  The name of the uniform
     * @param value The matrix to write
     */
    public void set(String name, Matrix3f value) {
        int offset = this.requireOffset(name);
        for (int column = 0; column < 3; column++) {
            int base = offset + column * 16;
            this.data.putFloat(base, value.get(column, 0));
            this.data.putFloat(base + 4, value.get(column, 1));
            this.data.putFloat(base + 8, value.get(column, 2));
            this.data.putFloat(base + 12, 0.0F);
        }
    }

    public void set(String name, Matrix4f value) {
        int offset = this.requireOffset(name);
        for (int column = 0; column < 4; column++) {
            int base = offset + column * 16;
            this.data.putFloat(base, value.get(column, 0));
            this.data.putFloat(base + 4, value.get(column, 1));
            this.data.putFloat(base + 8, value.get(column, 2));
            this.data.putFloat(base + 12, value.get(column, 3));
        }
    }

    /**
     * @return The size of the block in bytes
     */
    public int size() {
        return Math.ceilDiv(this.cursor, this.blockAlignment) * this.blockAlignment;
    }

    /**
     * @return A read-only view of the block data
     */
    public ByteBuffer data() {
        ByteBuffer view = this.data.duplicate().order(ByteOrder.nativeOrder());
        view.position(0);
        view.limit(this.size());
        return view.asReadOnlyBuffer().order(this.data.order());
    }

    /**
     * @return The internal buffer of this block, for writing already laid out std140 data
     */
    @ApiStatus.Internal
    public ByteBuffer writableData() {
        return this.data;
    }

    /**
     * Clears all declared uniforms and resets the block.
     */
    public void clear() {
        this.offsets.clear();
        this.cursor = 0;
        this.blockAlignment = 16;
        this.data.clear();
    }

    /**
     * @return The required size of a float uniform
     */
    public static int floatSize() {
        return FLOAT_SIZE;
    }

    /**
     * @return The required size of an int uniform
     */
    public static int intSize() {
        return INT_SIZE;
    }

    /**
     * @return The required size of a vec3 uniform, including std140 padding
     */
    public static int vec3Size() {
        return VEC3_ALIGNMENT;
    }

    /**
     * @return The required size of a mat4 uniform
     */
    public static int mat4Size() {
        return MAT4_SIZE;
    }

    /**
     * @param size The raw size
     * @return The size rounded up to the std140 alignment
     */
    public static int align(int size) {
        return (size + 15) & ~15;
    }

    private int requireOffset(String name) {
        Integer offset = this.offsets.get(name);
        if (offset == null) {
            throw new IllegalArgumentException("Unknown uniform: " + name);
        }
        return offset;
    }

    private void ensureCapacity(int capacity) {
        if (capacity <= this.data.capacity()) {
            return;
        }
        ByteBuffer grown = ByteBuffer.allocateDirect(Math.max(capacity, this.data.capacity() * 2)).order(ByteOrder.nativeOrder());
        this.data.rewind();
        grown.put(this.data);
        this.data = grown;
    }
}
