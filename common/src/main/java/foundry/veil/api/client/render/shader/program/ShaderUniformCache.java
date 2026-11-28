package foundry.veil.api.client.render.shader.program;

import foundry.veil.api.client.render.shader.uniform.VeilUniformSource;
import it.unimi.dsi.fastutil.ints.Int2ObjectArrayMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.IntSet;
import org.jetbrains.annotations.Nullable;


import java.util.*;

import static org.lwjgl.opengl.GL20C.*;
import static org.lwjgl.opengl.GL31C.*;
import static org.lwjgl.opengl.GL32C.*;
import static org.lwjgl.opengl.GL42C.*;

/**
 * Immutable descriptor metadata derived from the compiled source, not from backend reflection.
 *
 * @author Ocelot
 * @since 1.0.0
 */
public class ShaderUniformCache {

    private static final IntSet SAMPLERS = IntSet.of(
            // Samplers
            GL_SAMPLER_1D,
            GL_SAMPLER_2D,
            GL_SAMPLER_3D,
            GL_SAMPLER_CUBE,
            GL_SAMPLER_1D_SHADOW,
            GL_SAMPLER_2D_SHADOW,
            GL_SAMPLER_1D_ARRAY,
            GL_SAMPLER_2D_ARRAY,
            GL_SAMPLER_1D_ARRAY_SHADOW,
            GL_SAMPLER_2D_ARRAY_SHADOW,
            GL_SAMPLER_2D_MULTISAMPLE,
            GL_SAMPLER_2D_MULTISAMPLE_ARRAY,
            GL_SAMPLER_CUBE_SHADOW,
            GL_SAMPLER_BUFFER,
            GL_SAMPLER_2D_RECT,
            GL_SAMPLER_2D_RECT_SHADOW,
            GL_INT_SAMPLER_1D,
            GL_INT_SAMPLER_2D,
            GL_INT_SAMPLER_3D,
            GL_INT_SAMPLER_CUBE,
            GL_INT_SAMPLER_1D_ARRAY,
            GL_INT_SAMPLER_2D_ARRAY,
            GL_INT_SAMPLER_2D_MULTISAMPLE,
            GL_INT_SAMPLER_2D_MULTISAMPLE_ARRAY,
            GL_INT_SAMPLER_BUFFER,
            GL_INT_SAMPLER_2D_RECT,
            GL_UNSIGNED_INT_SAMPLER_1D,
            GL_UNSIGNED_INT_SAMPLER_2D,
            GL_UNSIGNED_INT_SAMPLER_3D,
            GL_UNSIGNED_INT_SAMPLER_CUBE,
            GL_UNSIGNED_INT_SAMPLER_1D_ARRAY,
            GL_UNSIGNED_INT_SAMPLER_2D_ARRAY,
            GL_UNSIGNED_INT_SAMPLER_2D_MULTISAMPLE,
            GL_UNSIGNED_INT_SAMPLER_2D_MULTISAMPLE_ARRAY,
            GL_UNSIGNED_INT_SAMPLER_BUFFER,
            GL_UNSIGNED_INT_SAMPLER_2D_RECT,
            // Images
            GL_IMAGE_1D,
            GL_IMAGE_2D,
            GL_IMAGE_3D,
            GL_IMAGE_2D_RECT,
            GL_IMAGE_CUBE,
            GL_IMAGE_BUFFER,
            GL_IMAGE_1D_ARRAY,
            GL_IMAGE_2D_ARRAY,
            GL_IMAGE_2D_MULTISAMPLE,
            GL_IMAGE_2D_MULTISAMPLE_ARRAY,
            GL_INT_IMAGE_1D,
            GL_INT_IMAGE_2D,
            GL_INT_IMAGE_3D,
            GL_INT_IMAGE_2D_RECT,
            GL_INT_IMAGE_CUBE,
            GL_INT_IMAGE_BUFFER,
            GL_INT_IMAGE_1D_ARRAY,
            GL_INT_IMAGE_2D_ARRAY,
            GL_INT_IMAGE_2D_MULTISAMPLE,
            GL_INT_IMAGE_2D_MULTISAMPLE_ARRAY,
            GL_UNSIGNED_INT_IMAGE_1D,
            GL_UNSIGNED_INT_IMAGE_2D,
            GL_UNSIGNED_INT_IMAGE_3D,
            GL_UNSIGNED_INT_IMAGE_2D_RECT,
            GL_UNSIGNED_INT_IMAGE_CUBE,
            GL_UNSIGNED_INT_IMAGE_BUFFER,
            GL_UNSIGNED_INT_IMAGE_1D_ARRAY,
            GL_UNSIGNED_INT_IMAGE_2D_ARRAY,
            GL_UNSIGNED_INT_IMAGE_2D_MULTISAMPLE,
            GL_UNSIGNED_INT_IMAGE_2D_MULTISAMPLE_ARRAY);

    private static final Int2ObjectMap<String> NAMES;

    static {
        Int2ObjectMap<String> names = new Int2ObjectArrayMap<>(105);
        names.put(GL_FLOAT, "float");
        names.put(GL_FLOAT_VEC2, "vec2");
        names.put(GL_FLOAT_VEC3, "vec3");
        names.put(GL_FLOAT_VEC4, "vec4");
        names.put(GL_DOUBLE, "double");
        names.put(GL_DOUBLE_VEC2, "dvec2");
        names.put(GL_DOUBLE_VEC3, "dvec3");
        names.put(GL_DOUBLE_VEC4, "dvec4");
        names.put(GL_INT, "int");
        names.put(GL_INT_VEC2, "ivec2");
        names.put(GL_INT_VEC3, "ivec3");
        names.put(GL_INT_VEC4, "ivec4");
        names.put(GL_UNSIGNED_INT, "unsigned int");
        names.put(GL_UNSIGNED_INT_VEC2, "uvec2");
        names.put(GL_UNSIGNED_INT_VEC3, "uvec3");
        names.put(GL_UNSIGNED_INT_VEC4, "uvec4");
        names.put(GL_BOOL, "bool");
        names.put(GL_BOOL_VEC2, "bvec2");
        names.put(GL_BOOL_VEC3, "bvec3");
        names.put(GL_BOOL_VEC4, "bvec4");
        names.put(GL_FLOAT_MAT2, "mat2");
        names.put(GL_FLOAT_MAT3, "mat3");
        names.put(GL_FLOAT_MAT4, "mat4");
        names.put(GL_FLOAT_MAT2x3, "mat2x3");
        names.put(GL_FLOAT_MAT2x4, "mat2x4");
        names.put(GL_FLOAT_MAT3x2, "mat3x2");
        names.put(GL_FLOAT_MAT3x4, "mat3x4");
        names.put(GL_FLOAT_MAT4x2, "mat4x2");
        names.put(GL_FLOAT_MAT4x3, "mat4x3");
        names.put(GL_DOUBLE_MAT2, "dmat2");
        names.put(GL_DOUBLE_MAT3, "dmat3");
        names.put(GL_DOUBLE_MAT4, "dmat4");
        names.put(GL_DOUBLE_MAT2x3, "dmat2x3");
        names.put(GL_DOUBLE_MAT2x4, "dmat2x4");
        names.put(GL_DOUBLE_MAT3x2, "dmat3x2");
        names.put(GL_DOUBLE_MAT3x4, "dmat3x4");
        names.put(GL_DOUBLE_MAT4x2, "dmat4x2");
        names.put(GL_DOUBLE_MAT4x3, "dmat4x3");
        names.put(GL_SAMPLER_1D, "sampler1D");
        names.put(GL_SAMPLER_2D, "sampler2D");
        names.put(GL_SAMPLER_3D, "sampler3D");
        names.put(GL_SAMPLER_CUBE, "samplerCube");
        names.put(GL_SAMPLER_1D_SHADOW, "sampler1DShadow");
        names.put(GL_SAMPLER_2D_SHADOW, "sampler2DShadow");
        names.put(GL_SAMPLER_1D_ARRAY, "sampler1DArray");
        names.put(GL_SAMPLER_2D_ARRAY, "sampler2DArray");
        names.put(GL_SAMPLER_1D_ARRAY_SHADOW, "sampler1DArrayShadow");
        names.put(GL_SAMPLER_2D_ARRAY_SHADOW, "sampler2DArrayShadow");
        names.put(GL_SAMPLER_2D_MULTISAMPLE, "sampler2DMS");
        names.put(GL_SAMPLER_2D_MULTISAMPLE_ARRAY, "sampler2DMSArray");
        names.put(GL_SAMPLER_CUBE_SHADOW, "samplerCubeShadow");
        names.put(GL_SAMPLER_BUFFER, "samplerBuffer");
        names.put(GL_SAMPLER_2D_RECT, "sampler2DRect");
        names.put(GL_SAMPLER_2D_RECT_SHADOW, "sampler2DRectShadow");
        names.put(GL_INT_SAMPLER_1D, "isampler1D");
        names.put(GL_INT_SAMPLER_2D, "isampler2D");
        names.put(GL_INT_SAMPLER_3D, "isampler3D");
        names.put(GL_INT_SAMPLER_CUBE, "isamplerCube");
        names.put(GL_INT_SAMPLER_1D_ARRAY, "isampler1DArray");
        names.put(GL_INT_SAMPLER_2D_ARRAY, "isampler2DArray");
        names.put(GL_INT_SAMPLER_2D_MULTISAMPLE, "isampler2DMS");
        names.put(GL_INT_SAMPLER_2D_MULTISAMPLE_ARRAY, "isampler2DMSArray");
        names.put(GL_INT_SAMPLER_BUFFER, "isamplerBuffer");
        names.put(GL_INT_SAMPLER_2D_RECT, "isampler2DRect");
        names.put(GL_UNSIGNED_INT_SAMPLER_1D, "usampler1D");
        names.put(GL_UNSIGNED_INT_SAMPLER_2D, "usampler2D");
        names.put(GL_UNSIGNED_INT_SAMPLER_3D, "usampler3D");
        names.put(GL_UNSIGNED_INT_SAMPLER_CUBE, "usamplerCube");
        names.put(GL_UNSIGNED_INT_SAMPLER_1D_ARRAY, "usampler2DArray");
        names.put(GL_UNSIGNED_INT_SAMPLER_2D_ARRAY, "usampler2DArray");
        names.put(GL_UNSIGNED_INT_SAMPLER_2D_MULTISAMPLE, "usampler2DMS");
        names.put(GL_UNSIGNED_INT_SAMPLER_2D_MULTISAMPLE_ARRAY, "usampler2DMSArray");
        names.put(GL_UNSIGNED_INT_SAMPLER_BUFFER, "usamplerBuffer");
        names.put(GL_UNSIGNED_INT_SAMPLER_2D_RECT, "usampler2DRect");
        names.put(GL_IMAGE_1D, "image1D");
        names.put(GL_IMAGE_2D, "image2D");
        names.put(GL_IMAGE_3D, "image3D");
        names.put(GL_IMAGE_2D_RECT, "image2DRect");
        names.put(GL_IMAGE_CUBE, "imageCube");
        names.put(GL_IMAGE_BUFFER, "imageBuffer");
        names.put(GL_IMAGE_1D_ARRAY, "image1DArray");
        names.put(GL_IMAGE_2D_ARRAY, "image2DArray");
        names.put(GL_IMAGE_2D_MULTISAMPLE, "image2DMS");
        names.put(GL_IMAGE_2D_MULTISAMPLE_ARRAY, "image2DMSArray");
        names.put(GL_INT_IMAGE_1D, "iimage1D");
        names.put(GL_INT_IMAGE_2D, "iimage2D");
        names.put(GL_INT_IMAGE_3D, "iimage3D");
        names.put(GL_INT_IMAGE_2D_RECT, "iimage2DRect");
        names.put(GL_INT_IMAGE_CUBE, "iimageCube");
        names.put(GL_INT_IMAGE_BUFFER, "iimageBuffer");
        names.put(GL_INT_IMAGE_1D_ARRAY, "iimage1DArray");
        names.put(GL_INT_IMAGE_2D_ARRAY, "iimage2DArray");
        names.put(GL_INT_IMAGE_2D_MULTISAMPLE, "iimage2DMS");
        names.put(GL_INT_IMAGE_2D_MULTISAMPLE_ARRAY, "iimage2DMSArray");
        names.put(GL_UNSIGNED_INT_IMAGE_1D, "uimage1D");
        names.put(GL_UNSIGNED_INT_IMAGE_2D, "uimage2D");
        names.put(GL_UNSIGNED_INT_IMAGE_3D, "uimage3D");
        names.put(GL_UNSIGNED_INT_IMAGE_2D_RECT, "uimage2DRect");
        names.put(GL_UNSIGNED_INT_IMAGE_CUBE, "uimageCube");
        names.put(GL_UNSIGNED_INT_IMAGE_BUFFER, "uimageBuffer");
        names.put(GL_UNSIGNED_INT_IMAGE_1D_ARRAY, "uimage1DArray");
        names.put(GL_UNSIGNED_INT_IMAGE_2D_ARRAY, "uimage2DArray");
        names.put(GL_UNSIGNED_INT_IMAGE_2D_MULTISAMPLE, "uimage2DMS");
        names.put(GL_UNSIGNED_INT_IMAGE_2D_MULTISAMPLE_ARRAY, "uimage2DMSArray");
        names.put(GL_UNSIGNED_INT_ATOMIC_COUNTER, "atomic_uint");
        NAMES = Int2ObjectMaps.unmodifiable(names);
    }

    private final Map<String, Uniform> samplers;
    private final Map<String, Uniform> uniforms;
    private final Map<String, UniformBlock> blocks;

    public ShaderUniformCache(List<VeilUniformSource.UniformDef> definitions) {
        this(definitions, List.of());
    }

    public ShaderUniformCache(List<VeilUniformSource.UniformDef> definitions, Collection<String> externalBlocks) {
        Map<String, Uniform> uniforms = new LinkedHashMap<>();
        Map<String, Uniform> samplers = new LinkedHashMap<>();
        Map<String, UniformBlock> blocks = new LinkedHashMap<>();
        List<Uniform> fields = new ArrayList<>();
        int size = 0;
        int alignment = 16;
        for (var def : definitions) {
            Uniform uniform = new Uniform(def.name(), -1, def.offset(), def.typeId(), def.arrayLength());
            uniforms.put(def.name(), uniform);
            if (def.sampler()) {
                samplers.put(def.name(), uniform);
            } else {
                fields.add(uniform);
                size = Math.max(size, def.offset() + def.size());
                alignment = Math.max(alignment, def.alignment());
            }
        }
        if (!fields.isEmpty()) {
            size = Math.ceilDiv(size, alignment) * alignment;
            blocks.put(VeilUniformSource.BLOCK_NAME, new UniformBlock(VeilUniformSource.BLOCK_NAME, 0, size, fields.toArray(Uniform[]::new)));
        }
        for (String name : externalBlocks) {
            // External UBO member offsets are defined by the buffer's author, not exposed by RenderPearl.
            blocks.putIfAbsent(name, new UniformBlock(name, blocks.size(), -1, new Uniform[0]));
        }
        this.uniforms = Collections.unmodifiableMap(uniforms);
        this.samplers = Collections.unmodifiableMap(samplers);
        this.blocks = Collections.unmodifiableMap(blocks);
    }

    public @Nullable Uniform getUniform(CharSequence name) { return this.uniforms.get(name.toString()); }
    public boolean hasUniform(String name) { return this.uniforms.containsKey(name); }
    public boolean hasSampler(String name) { return this.samplers.containsKey(name); }
    public boolean hasUniformBlock(String name) { return this.blocks.containsKey(name); }
    public @Nullable UniformBlock getUniformBlock(String name) { return this.blocks.get(name); }
    public Map<String, Uniform> getSamplers() { return this.samplers; }
    public Map<String, Uniform> getUniforms() { return this.uniforms; }
    public Map<String, UniformBlock> getUniformBlocks() { return this.blocks; }
    public Map<String, StorageBlock> getStorageBlocks() { return Map.of(); }

    /**
     * Checks if the specified GL shader type is a sampler.
     *
     * @param type The type to check
     * @return Whether that GL type is a sampler
     */
    public static boolean isSampler(int type) {
        return SAMPLERS.contains(type);
    }

    /**
     * Retrieves the human-readable name of the specified GL shader type.
     *
     * @param type The type to get the name of
     * @return The human-readable name
     */
    public static String getName(int type) {
        return NAMES.getOrDefault(type, "0x%04X".formatted(type));
    }

    /**
     * A single uniform in a shader program.
     *
     * @param name        The name of the uniform
     * @param location    The uniform location
     * @param offset      The offset of this uniform relative to a containing block
     * @param type        The GL variable type
     * @param arrayLength The number of elements in the array if an array type
     */
    public record Uniform(String name, int location, int offset, int type, int arrayLength) {
    }

    /**
     * A single uniform block in a shader program.
     *
     * @param name   The name of the uniform block
     * @param index  The block index
     * @param size   The size in bytes
     * @param fields All fields in the block
     */
    public record UniformBlock(String name, int index, int size, Uniform[] fields) {
    }

    /**
     * A single uniform block in a shader program.
     *
     * @param name        The name of the uniform block
     * @param index       The block index
     * @param size        The size in bytes
     * @param arrayStride The stride between array elements
     * @param fields      All fields in the block
     */
    public record StorageBlock(String name, int index, int size, int arrayStride, Uniform[] fields) {
        public boolean array() {
            return this.arrayStride > 0;
        }
    }
}
