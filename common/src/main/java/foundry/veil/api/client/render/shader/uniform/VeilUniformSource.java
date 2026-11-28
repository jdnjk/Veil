package foundry.veil.api.client.render.shader.uniform;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.lwjgl.opengl.GL11C.*;
import static org.lwjgl.opengl.GL20C.*;
import static org.lwjgl.opengl.GL30C.*;
import static org.lwjgl.opengl.GL40C.*;

/**
 * <p>Rewrites plain GLSL uniform declarations into a single std140 block.</p>
 * <p>Minecraft 26.3 no longer allows a shader to have loose uniforms that are set one at a time. Every value
 * that is not a sampler has to live inside a uniform buffer. This class parses the declarations out of the
 * generated shader source, lays them out for std140, and injects one matching block into every stage so the
 * offsets are identical.</p>
 * <p>Samplers are left alone; they are bound as combined image samplers through the bind group layout.</p>
 *
 * @author Ocelot
 */
@ApiStatus.Internal
public record VeilUniformSource(List<UniformDef> uniforms, @Nullable String vertex, @Nullable String fragment) {

    /**
     * The name of the generated uniform block.
     */
    public static final String BLOCK_NAME = "VeilUniforms";

    // Inputs have already passed through the Veil preprocessor. Skip comments as whole tokens
    // so declarations in comments never affect reflection or the generated block.
    private static final String ARRAY = "\\s*\\[\\s*(\\d+)\\s*]";
    private static final Pattern DECLARATION = Pattern.compile(
            "//[^\\r\\n]*|/\\*[\\s\\S]*?\\*/|\\buniform\\s+(?:(?:highp|mediump|lowp)\\s+)?"
                    + "(\\w+)(?:" + ARRAY + ")?\\s+(\\w+)(?:" + ARRAY + ")?\\s*;");
    private static final Pattern HEADER = Pattern.compile("\\A(?:\\s|//[^\\r\\n]*|/\\*[\\s\\S]*?\\*/|#(?:version|extension)\\b[^\\n]*\\n)*");

    public static VeilUniformSource process(@Nullable String vertex, @Nullable String fragment) {
        var stages = new LinkedHashMap<Integer, String>();
        if (vertex != null) stages.put(0, vertex);
        if (fragment != null) stages.put(1, fragment);
        var uniforms = processStages(stages);
        return new VeilUniformSource(uniforms.uniforms, stages.get(0), stages.get(1));
    }

    /** Rewrites the supplied stages in place using one shared std140 layout. */
    public static VeilUniformSource processStages(Map<Integer, String> stages) {
        Map<String, UniformDef> found = new LinkedHashMap<>();
        stages.replaceAll((type, source) -> extract(source, found));
        List<UniformDef> ordered = new ArrayList<>(found.size());
        int offset = 0;
        for (UniformDef uniform : found.values()) {
            if (uniform.sampler()) {
                ordered.add(uniform);
            } else {
                offset = align(offset, uniform.alignment());
                ordered.add(new UniformDef(uniform.name(), uniform.glslType(), uniform.arrayLength(), offset, uniform.array()));
                offset = Math.addExact(offset, uniform.size());
            }
        }
        String block = buildBlock(ordered);
        stages.replaceAll((type, source) -> inject(source, block));
        return new VeilUniformSource(List.copyOf(ordered), null, null);
    }

    private static @Nullable String extract(@Nullable String source, Map<String, UniformDef> uniforms) {
        if (source == null) return null;
        Matcher matcher = DECLARATION.matcher(source);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            if (matcher.group(1) == null) continue; // Comment
            String name = matcher.group(3);
            String length = matcher.group(2) != null ? matcher.group(2) : matcher.group(4);
            if (matcher.group(2) != null && matcher.group(4) != null) {
                throw new IllegalArgumentException("Unsupported multidimensional uniform: " + name);
            }
            UniformDef uniform = new UniformDef(name, matcher.group(1), length == null ? 1 : Integer.parseInt(length), -1, length != null);
            if (uniform.arrayLength() == 0) throw new IllegalArgumentException("Empty uniform array: " + name);
            if (uniform.type() == null) continue; // Keep unrecognized GLSL declarations for the compiler to diagnose.
            UniformDef other = uniforms.putIfAbsent(name, uniform);
            if (other != null && !other.equals(uniform)) {
                throw new IllegalArgumentException("Conflicting shader uniform declarations: " + name);
            }
            if (!uniform.sampler()) matcher.appendReplacement(result, "");
        }
        return matcher.appendTail(result).toString();
    }

    public VeilUniformBlock createBlock() {
        VeilUniformBlock block = new VeilUniformBlock();
        for (UniformDef uniform : this.uniforms) {
            if (!uniform.sampler()) block.declare(uniform.name(), uniform.size(), uniform.alignment());
        }
        return block;
    }

    private static String buildBlock(List<UniformDef> uniforms) {
        StringBuilder builder = new StringBuilder("layout(std140) uniform ").append(BLOCK_NAME).append(" {\n");
        boolean empty = true;
        for (UniformDef uniform : uniforms) {
            if (uniform.type() == null || uniform.sampler()) {
                continue;
            }
            builder.append("    ").append(uniform.glslType()).append(' ').append(uniform.name());
            if (uniform.array()) {
                builder.append('[').append(uniform.arrayLength()).append(']');
            }
            builder.append(";\n");
            empty = false;
        }
        builder.append("};\n");

        return empty ? "" : builder.toString();
    }

    private static @Nullable String inject(@Nullable String source, String block) {
        if (source == null || block.isEmpty()) return source;
        Matcher header = HEADER.matcher(source);
        header.lookingAt();
        int end = header.end();
        return source.substring(0, end) + block + source.substring(end);
    }

    private static int align(int value, int alignment) {
        int remainder = value % alignment;
        return remainder == 0 ? value : value + alignment - remainder;
    }

    /**
     * A single uniform exposed by a shader after {@link #process(String, String)}.
     *
     * @param name        The name of the uniform
     * @param glslType    The GLSL type name, e.g. <code>vec4</code>
     * @param arrayLength The number of elements, or <code>1</code> if this is not an array
     * @param offset      The std140 byte offset in the uniform block, or <code>-1</code> for samplers
     */
    public record UniformDef(String name, String glslType, int arrayLength, int offset, boolean array) {

        public int alignment() {
            return array ? Math.max(16, type().std140Alignment()) : type().std140Alignment();
        }

        public int size() {
            return array ? type().std140Size(arrayLength) : type().std140Size();
        }

        /**
         * @return Whether this uniform is a sampler and therefore bound outside the block
         */
        public boolean sampler() {
            return this.glslType.startsWith("sampler") || this.glslType.startsWith("usampler") || this.glslType.startsWith("isampler");
        }

        /**
         * @return The uniform type or <code>null</code> if the GLSL type is unsupported
         */
        public @Nullable ShaderUniform.Type type() {
            return sampler() ? ShaderUniform.Type.SAMPLER : GLSL_TYPES.get(this.glslType);
        }

        /**
         * @return The OpenGL type id of this uniform
         */
        public int typeId() {
            Integer id = GLSL_IDS.get(this.glslType);
            if (id != null) {
                return id;
            }
            return this.glslType.startsWith("sampler") || this.glslType.startsWith("image") ? GL_SAMPLER_2D : GL_FLOAT;
        }

        /**
         * Checks whether the GLSL type can be represented by this source.
         *
         * @param glslType The GLSL type name
         * @return Whether the type is supported
         */
        public static boolean isSupported(String glslType) {
            return GLSL_TYPES.containsKey(glslType);
        }
    }

    /**
     * The OpenGL ids of the matrix types, indexed by <code>[columns][rows]</code>.
     */
    private record Matrix(int floatId, ShaderUniform.Type floatType, int doubleId, ShaderUniform.Type doubleType) {
    }

    private static final Matrix[][] MATRICES = {
            {},
            {},
            {
                    null,
                    null,
                    new Matrix(GL_FLOAT_MAT2, ShaderUniform.Type.MATRIX2x2, GL_DOUBLE_MAT2, ShaderUniform.Type.DOUBLE_MATRIX2x2),
                    new Matrix(GL_FLOAT_MAT2x3, ShaderUniform.Type.MATRIX2x3, GL_DOUBLE_MAT2x3, ShaderUniform.Type.DOUBLE_MATRIX2x3),
                    new Matrix(GL_FLOAT_MAT2x4, ShaderUniform.Type.MATRIX2x4, GL_DOUBLE_MAT2x4, ShaderUniform.Type.DOUBLE_MATRIX2x4)
            },
            {
                    null,
                    null,
                    new Matrix(GL_FLOAT_MAT3x2, ShaderUniform.Type.MATRIX3x2, GL_DOUBLE_MAT3x2, ShaderUniform.Type.DOUBLE_MATRIX3x2),
                    new Matrix(GL_FLOAT_MAT3, ShaderUniform.Type.MATRIX3x3, GL_DOUBLE_MAT3, ShaderUniform.Type.DOUBLE_MATRIX3x3),
                    new Matrix(GL_FLOAT_MAT3x4, ShaderUniform.Type.MATRIX3x4, GL_DOUBLE_MAT3x4, ShaderUniform.Type.DOUBLE_MATRIX3x4)
            },
            {
                    null,
                    null,
                    new Matrix(GL_FLOAT_MAT4x2, ShaderUniform.Type.MATRIX4x2, GL_DOUBLE_MAT4x2, ShaderUniform.Type.DOUBLE_MATRIX4x2),
                    new Matrix(GL_FLOAT_MAT4x3, ShaderUniform.Type.MATRIX4x3, GL_DOUBLE_MAT4x3, ShaderUniform.Type.DOUBLE_MATRIX4x3),
                    new Matrix(GL_FLOAT_MAT4, ShaderUniform.Type.MATRIX4x4, GL_DOUBLE_MAT4, ShaderUniform.Type.DOUBLE_MATRIX4x4)
            }
    };

    /**
     * GLSL type name to uniform type. This keeps the layout logic in {@link ShaderUniform.Type} as the single
     * source of truth instead of duplicating std140 rules here.
     */
    private static final Map<String, ShaderUniform.Type> GLSL_TYPES = new LinkedHashMap<>();
    private static final Map<String, Integer> GLSL_IDS = new LinkedHashMap<>();

    static {
        types("bool", GL_BOOL, ShaderUniform.Type.INT);
        types("bvec2", GL_BOOL_VEC2, ShaderUniform.Type.INT_VEC2);
        types("bvec3", GL_BOOL_VEC3, ShaderUniform.Type.INT_VEC3);
        types("bvec4", GL_BOOL_VEC4, ShaderUniform.Type.INT_VEC4);
        types("float", GL_FLOAT, ShaderUniform.Type.FLOAT);
        types("vec2", GL_FLOAT_VEC2, ShaderUniform.Type.FLOAT_VEC2);
        types("vec3", GL_FLOAT_VEC3, ShaderUniform.Type.FLOAT_VEC3);
        types("vec4", GL_FLOAT_VEC4, ShaderUniform.Type.FLOAT_VEC4);
        types("int", GL_INT, ShaderUniform.Type.INT);
        types("ivec2", GL_INT_VEC2, ShaderUniform.Type.INT_VEC2);
        types("ivec3", GL_INT_VEC3, ShaderUniform.Type.INT_VEC3);
        types("ivec4", GL_INT_VEC4, ShaderUniform.Type.INT_VEC4);
        types("uint", GL_UNSIGNED_INT, ShaderUniform.Type.UNSIGNED_INT);
        types("uvec2", GL_UNSIGNED_INT_VEC2, ShaderUniform.Type.UNSIGNED_INT_VEC2);
        types("uvec3", GL_UNSIGNED_INT_VEC3, ShaderUniform.Type.UNSIGNED_INT_VEC3);
        types("uvec4", GL_UNSIGNED_INT_VEC4, ShaderUniform.Type.UNSIGNED_INT_VEC4);
        types("double", GL_DOUBLE, ShaderUniform.Type.DOUBLE);
        types("dvec2", GL_DOUBLE_VEC2, ShaderUniform.Type.DOUBLE_VEC2);
        types("dvec3", GL_DOUBLE_VEC3, ShaderUniform.Type.DOUBLE_VEC3);
        types("dvec4", GL_DOUBLE_VEC4, ShaderUniform.Type.DOUBLE_VEC4);

        for (int columns = 2; columns <= 4; columns++) {
            for (int rows = 2; rows <= 4; rows++) {
                Matrix matrix = MATRICES[columns][rows];
                types("mat" + columns + "x" + rows, matrix.floatId(), matrix.floatType());
                types("dmat" + columns + "x" + rows, matrix.doubleId(), matrix.doubleType());
            }
            types("mat" + columns, MATRICES[columns][columns].floatId(), MATRICES[columns][columns].floatType());
            types("dmat" + columns, MATRICES[columns][columns].doubleId(), MATRICES[columns][columns].doubleType());
        }
    }

    private static void types(String glslType, int glId, ShaderUniform.Type type) {
        GLSL_TYPES.put(glslType, type);
        GLSL_IDS.put(glslType, glId);
    }
}
