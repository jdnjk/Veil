package foundry.veil.api.client.render.shader.uniform;

import org.joml.*;

import java.lang.Math;
import java.nio.ByteBuffer;

import static org.lwjgl.opengl.ARBGPUShaderFP64.*;
import static org.lwjgl.opengl.ARBGPUShaderInt64.*;
import static org.lwjgl.opengl.GL20C.*;
import static org.lwjgl.opengl.GL30C.*;

/**
 * A single uniform in a shader program.
 */
public interface ShaderUniform extends ShaderUniformAccess {

    /**
     * Invalidates the uniform cache.
     */
    void invalidateCache();

    /**
     * @return The name assigned to this uniform in the shader
     */
    String getName();

    /**
     * @return The offset of this uniform inside the uniform block, or <code>-1</code> if it is not part of it
     * @deprecated Uniforms no longer have a GL location. This is now the byte offset inside the uniform block.
     */
    @Deprecated
    int getLocation();

    /**
     * @return The data type of this uniform in the shader
     */
    Type getType();

    /**
     * @return The number of array elements in the uniform
     */
    int getArrayLength();

    /**
     * Retrieves the value of this uniform as a float.
     *
     * @return The float value of this uniform
     */
    float getFloat();

    /**
     * Retrieves the values of this uniform as a float array.
     *
     * @return A new array with the values of this uniform
     */
    default float[] getFloats() {
        float[] values = new float[this.getArrayLength()];
        this.getFloats(values, 0, values.length);
        return values;
    }

    /**
     * Retrieves the values of this uniform as a float array and stores them in the specified array.
     *
     * @param fill The array to fill
     */
    default void getFloats(float[] fill) {
        this.getFloats(fill, 0, fill.length);
    }

    /**
     * Retrieves the values of this uniform as a float array and stores them in the specified array.
     *
     * @param dst    The array to fill
     * @param offset The position to start filling the array at
     * @param length The number of values to read
     */
    void getFloats(float[] dst, int offset, int length);

    /**
     * Retrieves the value of this uniform as an integer.
     *
     * @return The int value of this uniform
     */
    int getInt();

    /**
     * Retrieves the values of this uniform as an int array.
     *
     * @return A new array with the values of this uniform
     */
    default int[] getInts() {
        int[] values = new int[this.getArrayLength()];
        this.getInts(values, 0, values.length);
        return values;
    }

    /**
     * Retrieves the values of this uniform as an int array and stores them in the specified array.
     *
     * @param fill The array to fill
     */
    default void getInts(int[] fill) {
        this.getInts(fill, 0, fill.length);
    }

    /**
     * Retrieves the values of this uniform as an int array and stores them in the specified array.
     *
     * @param dst    The array to fill
     * @param offset The position to start filling the array at
     * @param length The number of values to read
     */
    void getInts(int[] dst, int offset, int length);

    /**
     * Retrieves the value of this uniform as a double.
     *
     * @return The int value of this uniform
     */
    double getDouble();

    /**
     * Retrieves the values of this uniform as a double array.
     *
     * @return A new array with the values of this uniform
     */
    default double[] getDoubles() {
        double[] values = new double[this.getArrayLength()];
        this.getDoubles(values, 0, values.length);
        return values;
    }

    /**
     * Retrieves the values of this uniform as a double array and stores them in the specified array.
     *
     * @param fill The array to fill
     */
    default void getDoubles(double[] fill) {
        this.getDoubles(fill, 0, fill.length);
    }

    /**
     * Retrieves the values of this uniform as a double array and stores them in the specified array.
     *
     * @param dst    The array to fill
     * @param offset The position to start filling the array at
     * @param length The number of values to read
     */
    void getDoubles(double[] dst, int offset, int length);

    /**
     * Retrieves the value of this uniform as a long.
     *
     * @return The int value of this uniform
     */
    long getLong();

    /**
     * Retrieves the values of this uniform as a long array.
     *
     * @return A new array with the values of this uniform
     */
    default long[] getLongs() {
        long[] values = new long[this.getArrayLength()];
        this.getLongs(values, 0, values.length);
        return values;
    }

    /**
     * Retrieves the values of this uniform as a long array and stores them in the specified array.
     *
     * @param fill The array to fill
     */
    default void getLongs(long[] fill) {
        this.getLongs(fill, 0, fill.length);
    }

    /**
     * Retrieves the values of this uniform as a long array and stores them in the specified array.
     *
     * @param dst    The array to fill
     * @param offset The position to start filling the array at
     * @param length The number of values to read
     */
    void getLongs(long[] dst, int offset, int length);

    /**
     * Retrieves an array of vectors by the specified name.
     *
     * @param name   The name of the uniform to get
     * @param values The values to set
     */
    void getVector(CharSequence name, Vector2f... values);

    /**
     * Retrieves an array of vectors by the specified name.
     *
     * @param name   The name of the uniform to get
     * @param values The values to set
     */
    void getVector(CharSequence name, Vector3f... values);

    /**
     * Retrieves an array of vectors by the specified name.
     *
     * @param name   The name of the uniform to get
     * @param values The values to set
     */
    void getVector(CharSequence name, Vector4f... values);

    /**
     * Retrieves an array of vectors by the specified name.
     *
     * @param name   The name of the uniform to get
     * @param values The values to set
     */
    void getVectori(CharSequence name, Vector2i... values);

    /**
     * Retrieves an array of vectors by the specified name.
     *
     * @param name   The name of the uniform to get
     * @param values The values to set
     */
    void getVectori(CharSequence name, Vector3i... values);

    /**
     * Retrieves an array of vectors by the specified name.
     *
     * @param name   The name of the uniform to get
     * @param values The values to set
     */
    void getVectori(CharSequence name, Vector4i... values);

    /**
     * Retrieves a matrix2x2 by the specified name
     *
     * @param name  The name of the uniform to get
     * @param value The value to set
     */
    void getMatrix(CharSequence name, Matrix2f value);

    /**
     * Retrieves a matrix3x3 by the specified name
     *
     * @param name  The name of the uniform to get
     * @param value The value to set
     */
    void getMatrix(CharSequence name, Matrix3f value);

    /**
     * Retrieves a matrix4x4 by the specified name
     *
     * @param name  The name of the uniform to get
     * @param value The value to set
     */
    void getMatrix(CharSequence name, Matrix4f value);

    /**
     * Retrieves a matrix3x2 by the specified name
     *
     * @param name  The name of the uniform to get
     * @param value The value to set
     */
    void getMatrix(CharSequence name, Matrix3x2f value);

    /**
     * Retrieves a matrix4x3 by the specified name
     *
     * @param name  The name of the uniform to get
     * @param value The value to set
     */
    void getMatrix(CharSequence name, Matrix4x3f value);

    /**
     * Possible uniform types that can be used.
     */
    enum Type {
        /**
         * @since 2.0.0
         */
        SAMPLER(Integer.BYTES, 1, 0, 1),
        FLOAT(Float.BYTES, 1, 4, 4),
        FLOAT_VEC2(Float.BYTES * 2, 1, 8, 8),
        FLOAT_VEC3(Float.BYTES * 3, 1, 12, 16),
        FLOAT_VEC4(Float.BYTES * 4, 1, 16, 16),
        INT(Integer.BYTES, 1, 4, 4),
        INT_VEC2(Integer.BYTES * 2, 1, 8, 8),
        INT_VEC3(Integer.BYTES * 3, 1, 12, 16),
        INT_VEC4(Integer.BYTES * 4, 1, 16, 16),
        UNSIGNED_INT(Integer.BYTES, 1, 4, 4),
        UNSIGNED_INT_VEC2(Integer.BYTES * 2, 1, 8, 8),
        UNSIGNED_INT_VEC3(Integer.BYTES * 3, 1, 12, 16),
        UNSIGNED_INT_VEC4(Integer.BYTES * 4, 1, 16, 16),
        MATRIX2x2(Float.BYTES * 2 * 2, 2, 32, 16),
        MATRIX3x3(Float.BYTES * 3 * 3, 3, 48, 16),
        MATRIX4x4(Float.BYTES * 4 * 4, 4, 64, 16),
        MATRIX2x3(Float.BYTES * 2 * 3, 2, 32, 16),
        MATRIX3x2(Float.BYTES * 3 * 2, 3, 48, 16),
        MATRIX2x4(Float.BYTES * 2 * 4, 2, 32, 16),
        MATRIX4x2(Float.BYTES * 4 * 2, 4, 64, 16),
        MATRIX3x4(Float.BYTES * 3 * 4, 3, 48, 16),
        MATRIX4x3(Float.BYTES * 4 * 3, 4, 64, 16),

        DOUBLE(Double.BYTES, 1, 8, 8),
        DOUBLE_VEC2(Double.BYTES * 2, 1, 16, 16),
        DOUBLE_VEC3(Double.BYTES * 3, 1, 24, 32),
        DOUBLE_VEC4(Double.BYTES * 4, 1, 32, 32),
        LONG(Long.BYTES, 1, 8, 8),
        LONG_VEC2(Long.BYTES * 2, 1, 16, 16),
        LONG_VEC3(Long.BYTES * 3, 1, 24, 32),
        LONG_VEC4(Long.BYTES * 4, 1, 32, 32),
        UNSIGNED_LONG(Long.BYTES, 1, 8, 8),
        UNSIGNED_LONG_VEC2(Long.BYTES * 2, 1, 16, 16),
        UNSIGNED_LONG_VEC3(Long.BYTES * 3, 1, 24, 32),
        UNSIGNED_LONG_VEC4(Long.BYTES * 4, 1, 32, 32),
        DOUBLE_MATRIX2x2(Double.BYTES * 2 * 2, 2, 32, 16),
        DOUBLE_MATRIX3x3(Double.BYTES * 3 * 3, 3, 96, 32),
        DOUBLE_MATRIX4x4(Double.BYTES * 4 * 4, 4, 128, 32),
        DOUBLE_MATRIX2x3(Double.BYTES * 2 * 3, 2, 64, 32),
        DOUBLE_MATRIX3x2(Double.BYTES * 3 * 2, 3, 48, 16),
        DOUBLE_MATRIX2x4(Double.BYTES * 2 * 4, 2, 64, 32),
        DOUBLE_MATRIX4x2(Double.BYTES * 4 * 2, 4, 64, 16),
        DOUBLE_MATRIX3x4(Double.BYTES * 3 * 4, 3, 96, 32),
        DOUBLE_MATRIX4x3(Double.BYTES * 4 * 3, 4, 96, 32);

        private final int bytes;
        private final int columns;
        private final int std140Size;
        private final int std140Alignment;

        Type(int bytes, int columns, int std140Size, int std140Alignment) {
            this.bytes = bytes;
            this.columns = columns;
            this.std140Size = std140Size;
            this.std140Alignment = std140Alignment;
        }

        public static Type byId(int type) {
            return switch (type) {
                case GL_FLOAT -> FLOAT;
                case GL_FLOAT_VEC2 -> FLOAT_VEC2;
                case GL_FLOAT_VEC3 -> FLOAT_VEC3;
                case GL_FLOAT_VEC4 -> FLOAT_VEC4;
                case GL_BOOL, GL_INT -> INT;
                case GL_BOOL_VEC2, GL_INT_VEC2 -> INT_VEC2;
                case GL_BOOL_VEC3, GL_INT_VEC3 -> INT_VEC3;
                case GL_BOOL_VEC4, GL_INT_VEC4 -> INT_VEC4;
                case GL_UNSIGNED_INT -> UNSIGNED_INT;
                case GL_UNSIGNED_INT_VEC2 -> UNSIGNED_INT_VEC2;
                case GL_UNSIGNED_INT_VEC3 -> UNSIGNED_INT_VEC3;
                case GL_UNSIGNED_INT_VEC4 -> UNSIGNED_INT_VEC4;
                case GL_FLOAT_MAT2 -> MATRIX2x2;
                case GL_FLOAT_MAT3 -> MATRIX3x3;
                case GL_FLOAT_MAT4 -> MATRIX4x4;
                case GL_FLOAT_MAT2x3 -> MATRIX2x3;
                case GL_FLOAT_MAT3x2 -> MATRIX3x2;
                case GL_FLOAT_MAT2x4 -> MATRIX2x4;
                case GL_FLOAT_MAT4x2 -> MATRIX4x2;
                case GL_FLOAT_MAT4x3 -> MATRIX4x3;
                case GL_FLOAT_MAT3x4 -> MATRIX3x4;

                case GL_DOUBLE -> DOUBLE;
                case GL_DOUBLE_VEC2 -> DOUBLE_VEC2;
                case GL_DOUBLE_VEC3 -> DOUBLE_VEC3;
                case GL_DOUBLE_VEC4 -> DOUBLE_VEC4;
                case GL_INT64_ARB -> LONG;
                case GL_INT64_VEC2_ARB -> LONG_VEC2;
                case GL_INT64_VEC3_ARB -> LONG_VEC3;
                case GL_INT64_VEC4_ARB -> LONG_VEC4;
                case GL_UNSIGNED_INT64_ARB -> UNSIGNED_LONG;
                case GL_UNSIGNED_INT64_VEC2_ARB -> UNSIGNED_LONG_VEC2;
                case GL_UNSIGNED_INT64_VEC3_ARB -> UNSIGNED_LONG_VEC3;
                case GL_UNSIGNED_INT64_VEC4_ARB -> UNSIGNED_LONG_VEC4;
                case GL_DOUBLE_MAT2 -> DOUBLE_MATRIX2x2;
                case GL_DOUBLE_MAT3 -> DOUBLE_MATRIX3x3;
                case GL_DOUBLE_MAT4 -> DOUBLE_MATRIX4x4;
                case GL_DOUBLE_MAT2x3 -> DOUBLE_MATRIX2x3;
                case GL_DOUBLE_MAT3x2 -> DOUBLE_MATRIX3x2;
                case GL_DOUBLE_MAT2x4 -> DOUBLE_MATRIX2x4;
                case GL_DOUBLE_MAT4x2 -> DOUBLE_MATRIX4x2;
                case GL_DOUBLE_MAT4x3 -> DOUBLE_MATRIX4x3;
                case GL_DOUBLE_MAT3x4 -> DOUBLE_MATRIX3x4;
                // Every other type is a handle: samplers, images, and any other opaque type
                default -> SAMPLER;
            };
        }

        /**
         * @return The size of a single element of this uniform in bytes, according to the std140 layout rules
         */
        public int std140Size() {
            return this.std140Size;
        }

        /**
         * @return The required byte alignment of this uniform, according to the std140 layout rules
         */
        public int std140Alignment() {
            return this.std140Alignment;
        }

        /**
         * @return The number of bytes a single element of this uniform occupies in an array
         */
        public int std140Stride() {
            return align(this.std140Size, Math.max(16, this.std140Alignment));
        }

        /**
         * @param arrayLength The number of elements in the uniform
         * @return The number of bytes the uniform array occupies in the block
         */
        public int std140Size(int arrayLength) {
            return Math.multiplyExact(this.std140Stride(), arrayLength);
        }

        /**
         * Writes the packed values in <code>src</code> into the std140 block <code>dst</code>, starting at <code>offset</code>.
         *
         * @param dst    The block to write to
         * @param offset The byte offset inside the block to start writing at
         * @param src    The packed values to write. The element count is derived from the limit of this buffer
         */
        public void writeTo(ByteBuffer dst, int offset, ByteBuffer src) {
            if (this == SAMPLER || this.bytes <= 0) {
                return;
            }

            int columnBytes = this.bytes / this.columns;
            int columnStride = this.std140Size / this.columns;
            int elements = src.remaining() / this.bytes;
            for (int element = 0; element < elements; element++) {
                for (int column = 0; column < this.columns; column++) {
                    int from = src.position() + element * this.bytes + column * columnBytes;
                    int to = offset + element * this.std140Stride() + column * columnStride;
                    dst.put(to, src, from, columnBytes);
                }
            }
        }

        /**
         * @param size      The size to align
         * @param alignment The alignment to use
         * @return The size rounded up to the specified alignment
         */
        private static int align(int size, int alignment) {
            int remainder = size % alignment;
            return remainder == 0 ? size : size + alignment - remainder;
        }

        public int getBytes() {
            return this.bytes;
        }
    }
}
