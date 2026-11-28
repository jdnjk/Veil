package foundry.veil.api.client.render.rendertype;

import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import foundry.veil.Veil;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.shader.program.ShaderProgram;
import foundry.veil.api.client.render.vertex.VeilVertexFormat;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * <p>Veil's own render types plus the state vocabulary used to build them.</p>
 *
 * <p>Minecraft 26.3 removed {@code RenderStateShard} and {@code RenderType.CompositeState}. Render state is now split
 * between an immutable render pipeline (blend, depth, cull, write mask) and a {@link net.minecraft.client.renderer.rendertype.RenderSetup}
 * (textures, lightmap/overlay, transforms). The enums below replace the old shards and are translated to those values by
 * {@link VeilRenderTypeBuilder}.</p>
 *
 * @author Ocelot
 */
public final class VeilRenderType {

    private static final Map<RenderType, Identifier> SHADERS = new WeakHashMap<>();
    private static final Map<RenderType, Integer> PATCH_VERTICES = new WeakHashMap<>();
    private static final Map<RenderType, List<RenderType>> ADDITIONAL_LAYERS = new WeakHashMap<>();

    private static final BiFunction<Identifier, Boolean, RenderType> QUASAR_PARTICLE = Util.memoize((texture, additive) ->
            builder(Veil.MODID + ":quasar_particle", VeilVertexFormat.QUASAR_PARTICLE, PrimitiveTopology.QUADS, RenderType.SMALL_BUFFER_SIZE, false, true)
                    .withShader(Veil.veilPath("quasar/particle"))
                    .texture(texture)
                    .transparency(additive ? Transparency.ADDITIVE : Transparency.TRANSLUCENT)
                    .lightmap(true)
                    .writeMask(WriteMask.COLOR_DEPTH)
                    .create());

    private static final BiFunction<Identifier, Boolean, RenderType> QUASAR_TRAIL = Util.memoize((texture, additive) ->
            builder(Veil.MODID + ":quasar_trail", RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE.getVertexFormatBinding(0), PrimitiveTopology.TRIANGLE_STRIP, RenderType.TRANSIENT_BUFFER_SIZE, false, false)
                    .withPipeline(RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE)
                    .texture(texture)
                    .transparency(additive ? Transparency.ADDITIVE : Transparency.TRANSLUCENT)
                    .writeMask(WriteMask.COLOR_DEPTH)
                    .cull(Cull.NONE)
                    .create());

    private static final Function<Boolean, RenderType> NO_TEXTURE_QUASAR_TRAIL = Util.memoize(additive ->
            builder(Veil.MODID + ":quasar_trail", RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE.getVertexFormatBinding(0), PrimitiveTopology.TRIANGLE_STRIP, RenderType.TRANSIENT_BUFFER_SIZE, false, false)
                    .withPipeline(RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE)
                    .transparency(additive ? Transparency.ADDITIVE : Transparency.TRANSLUCENT)
                    .writeMask(WriteMask.COLOR_DEPTH)
                    .cull(Cull.NONE)
                    .create());

    private VeilRenderType() {
    }

    /**
     * Creates a new builder for a render type.
     *
     * @param name            The name of the render type
     * @param format          The vertex format
     * @param topology        The primitive topology
     * @param bufferSize      The size of the buffer to use
     * @param affectsCrumbling Whether this render type affects crumbling
     * @param sortOnUpload    Whether to sort this render type on upload
     * @return A new render type builder
     */
    public static VeilRenderTypeBuilder builder(String name, VertexFormat format, PrimitiveTopology topology, int bufferSize, boolean affectsCrumbling, boolean sortOnUpload) {
        return new VeilRenderTypeBuilder(name, format, topology, bufferSize, affectsCrumbling, sortOnUpload);
    }

    public static RenderType quasarParticle(Identifier texture, boolean additive) {
        return QUASAR_PARTICLE.apply(texture, additive);
    }

    public static RenderType quasarTrail(@Nullable Identifier texture) {
        return quasarTrail(texture, true);
    }

    public static RenderType quasarTrail(@Nullable Identifier texture, boolean additive) {
        return texture != null ? QUASAR_TRAIL.apply(texture, additive) : NO_TEXTURE_QUASAR_TRAIL.apply(additive);
    }

    /**
     * Retrieves and caches a render type with the specified id.
     *
     * @param id     The id of the render type to get
     * @param params Additional parameters to configure the render type
     * @return The render type created or <code>null</code> if unregistered or an error occurs
     */
    @Contract(pure = true)
    public static @Nullable RenderType get(Identifier id, Object... params) {
        return VeilRenderSystem.renderer().getDynamicRenderTypeManager().get(id, params);
    }

    static void registerShader(RenderType type, Identifier id) {
        SHADERS.put(type, id);
    }

    static void registerPatchVertices(RenderType type, int vertices) {
        PATCH_VERTICES.put(type, vertices);
    }

    @org.jetbrains.annotations.ApiStatus.Internal
    public static int getPatchVertices(RenderType type) {
        return PATCH_VERTICES.getOrDefault(type, 0);
    }

    /** Resolves the current Veil program so render types survive resource reloads. */
    public static @Nullable ShaderProgram getShader(RenderType type) {
        Identifier id = SHADERS.get(type);
        return id == null ? null : VeilRenderSystem.renderer().getShaderManager().getShader(id);
    }

    public static boolean usesVeilShader(RenderType type) {
        return SHADERS.containsKey(type);
    }

    @org.jetbrains.annotations.ApiStatus.Internal
    public static RenderType layered(List<RenderType> layers) {
        RenderType first = layers.getFirst();
        if (layers.size() > 1) ADDITIONAL_LAYERS.put(first, List.copyOf(layers.subList(1, layers.size())));
        return first;
    }

    /** Returns the primary and additional render types in submission order. */
    public static List<RenderType> getLayers(RenderType type) {
        List<RenderType> additional = ADDITIONAL_LAYERS.get(type);
        if (additional == null) return List.of(type);
        return java.util.stream.Stream.concat(java.util.stream.Stream.of(type), additional.stream()).toList();
    }

    /**
     * @return The name of the specified render type
     */
    @Contract(pure = true)
    public static String getName(RenderType renderType) {
        return renderType.toString();
    }

    /**
     * The face culling mode of a render type. Minecraft 26.3 pipelines only store whether culling is enabled, so all
     * culling modes map to {@link #cull() cull = true} and the face is decided by the primitive winding.
     */
    public enum Cull {
        NONE(false),
        FRONT(true),
        BACK(true),
        FRONT_AND_BACK(true);

        private final boolean cull;

        Cull(boolean cull) {
            this.cull = cull;
        }

        public boolean cull() {
            return this.cull;
        }
    }

    /**
     * The depth test of a render type.
     */
    public enum DepthTest {
        NEVER(CompareOp.NEVER_PASS),
        LESS(CompareOp.GREATER_THAN),
        EQUAL(CompareOp.EQUAL),
        LEQUAL(CompareOp.GREATER_THAN_OR_EQUAL),
        GREATER(CompareOp.LESS_THAN),
        NOTEQUAL(CompareOp.NOT_EQUAL),
        GEQUAL(CompareOp.LESS_THAN_OR_EQUAL),
        ALWAYS(CompareOp.ALWAYS_PASS);

        // The layer names retain their forward-depth meaning; Minecraft 26.3 stores reversed depth.
        private final CompareOp compareOp;

        DepthTest(CompareOp compareOp) {
            this.compareOp = compareOp;
        }

        public CompareOp compareOp() {
            return this.compareOp;
        }
    }

    /**
     * The write mask of a render type.
     */
    public enum WriteMask {
        COLOR_DEPTH(true, true),
        COLOR(true, false),
        DEPTH(false, true),
        NONE(false, false);

        private final boolean color;
        private final boolean depth;

        WriteMask(boolean color, boolean depth) {
            this.color = color;
            this.depth = depth;
        }

        public boolean color() {
            return this.color;
        }

        public boolean depthWrite() {
            return this.depth;
        }

        public int colorMask() {
            return this.color ? ColorTargetState.WRITE_ALL : ColorTargetState.WRITE_NONE;
        }
    }

    /**
     * The blending of a render type.
     */
    public enum Transparency {
        NONE(Optional.empty()),
        ADDITIVE(Optional.of(BlendFunction.ADDITIVE)),
        LIGHTNING(Optional.of(BlendFunction.LIGHTNING)),
        GLINT(Optional.of(BlendFunction.GLINT)),
        CRUMBLING(Optional.of(BlendFunction.TRANSLUCENT)),
        TRANSLUCENT(Optional.of(BlendFunction.TRANSLUCENT));

        private final Optional<BlendFunction> blend;

        Transparency(Optional<BlendFunction> blend) {
            this.blend = blend;
        }

        public Optional<BlendFunction> blend() {
            return this.blend;
        }
    }

    /**
     * The outline behaviour of a render type.
     */
    public enum Outline {
        NONE,
        IS_OUTLINE,
        AFFECTS_OUTLINE
    }
}
