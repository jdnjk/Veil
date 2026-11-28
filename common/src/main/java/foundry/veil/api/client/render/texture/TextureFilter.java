package foundry.veil.api.client.render.texture;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import foundry.veil.api.client.color.Color;
import foundry.veil.api.util.EnumCodec;
import it.unimi.dsi.fastutil.ints.Int2ObjectArrayMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.OptionalDouble;

import static org.lwjgl.opengl.GL11C.*;
import static org.lwjgl.opengl.GL12C.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengl.GL13C.GL_CLAMP_TO_BORDER;
import static org.lwjgl.opengl.GL14C.GL_MIRRORED_REPEAT;
import static org.lwjgl.opengl.GL44C.GL_MIRROR_CLAMP_TO_EDGE;

/**
 * Specifies the full texture filter state of a texture or sampler object.
 *
 * <p>Since Minecraft 26.3 filtering is no longer global GL state. Use {@link #createSampler()} to bake this filter into
 * a {@link GpuSampler} that can be bound to a render pass. Mipmap selection is part of the sampler, so {@link #mipmap()}
 * controls whether mip levels are used at all.</p>
 *
 * @param blur            Whether to blur the image
 * @param mipmap          Whether to respect the mipmap levels of the image
 * @param anisotropy      Sets the anisotropic filtering value. Any value >1 is considered to be enabled. Set to {@link Float#MAX_VALUE} to set to the platform maximum
 * @param compareFunction The depth compare function to use or <code>null</code> for default. Kept for data compatibility, no longer representable as sampler state
 * @param wrapX           The clamping for the X axis on the texture
 * @param wrapY           The clamping for the Y axis on the texture
 * @param wrapZ           The clamping for the Z axis on the texture
 * @param borderColor     The color to get when sampling the texture out of bounds when using {@link TextureFilter.Wrap#CLAMP_TO_BORDER}
 * @param borderType      The type of data the border color should be referenced in
 * @param seamless        Whether the texture should be considered seamless if using a cubemap
 * @author Ocelot
 */
public record TextureFilter(boolean blur,
                            boolean mipmap,
                            float anisotropy,
                            @Nullable CompareFunction compareFunction,
                            Wrap wrapX,
                            Wrap wrapY,
                            Wrap wrapZ,
                            int borderColor,
                            EdgeType borderType,
                            boolean seamless) {

    public static final Codec<TextureFilter> REPEAT_DEFAULT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("blur", false).forGetter(TextureFilter::blur),
            Codec.BOOL.optionalFieldOf("mipmap", false).forGetter(TextureFilter::mipmap),
            Codec.FLOAT.optionalFieldOf("anisotropy", 1.0F).forGetter(TextureFilter::anisotropy),
            CompareFunction.CODEC.optionalFieldOf("compareFunction").forGetter(options -> Optional.ofNullable(options.compareFunction())),
            Wrap.CODEC.optionalFieldOf("wrapX", Wrap.REPEAT).forGetter(TextureFilter::wrapX),
            Wrap.CODEC.optionalFieldOf("wrapY", Wrap.REPEAT).forGetter(TextureFilter::wrapY),
            Wrap.CODEC.optionalFieldOf("wrapZ", Wrap.REPEAT).forGetter(TextureFilter::wrapZ),
            Color.ARGB_INT_CODEC.optionalFieldOf("borderColor", 0xFF000000).forGetter(TextureFilter::borderColor),
            EdgeType.CODEC.optionalFieldOf("borderType", EdgeType.FLOAT).forGetter(TextureFilter::borderType),
            Codec.BOOL.optionalFieldOf("seamless", false).forGetter(TextureFilter::seamless)
    ).apply(instance, (blur, mipmap, anisotropy, compareFunction, wrapX, wrapY, wrapZ, edgeColor, edgeType, seamless) ->
            new TextureFilter(blur, mipmap, anisotropy, compareFunction.orElse(null), wrapX, wrapY, wrapZ, edgeColor, edgeType, seamless)));

    public static final Codec<TextureFilter> CLAMP_DEFAULT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("blur", false).forGetter(TextureFilter::blur),
            Codec.BOOL.optionalFieldOf("mipmap", false).forGetter(TextureFilter::mipmap),
            Codec.FLOAT.optionalFieldOf("anisotropy", 1.0F).forGetter(TextureFilter::anisotropy),
            CompareFunction.CODEC.optionalFieldOf("compareFunction").forGetter(options -> Optional.ofNullable(options.compareFunction())),
            Wrap.CODEC.optionalFieldOf("wrapX", Wrap.CLAMP_TO_EDGE).forGetter(TextureFilter::wrapX),
            Wrap.CODEC.optionalFieldOf("wrapY", Wrap.CLAMP_TO_EDGE).forGetter(TextureFilter::wrapY),
            Wrap.CODEC.optionalFieldOf("wrapZ", Wrap.CLAMP_TO_EDGE).forGetter(TextureFilter::wrapZ),
            Color.ARGB_INT_CODEC.optionalFieldOf("borderColor", 0xFF000000).forGetter(TextureFilter::borderColor),
            EdgeType.CODEC.optionalFieldOf("borderType", EdgeType.FLOAT).forGetter(TextureFilter::borderType),
            Codec.BOOL.optionalFieldOf("seamless", false).forGetter(TextureFilter::seamless)
    ).apply(instance, (blur, mipmap, anisotropy, compareFunction, wrapX, wrapY, wrapZ, edgeColor, edgeType, seamless) ->
            new TextureFilter(blur, mipmap, anisotropy, compareFunction.orElse(null), wrapX, wrapY, wrapZ, edgeColor, edgeType, seamless)));

    public static final TextureFilter REPEAT = new TextureFilter(
            false,
            false,
            1.0F,
            null,
            Wrap.REPEAT,
            Wrap.REPEAT,
            Wrap.REPEAT,
            0xFF000000,
            EdgeType.FLOAT,
            false);
    public static final TextureFilter CLAMP = new TextureFilter(
            false,
            false,
            1.0F,
            null,
            Wrap.CLAMP_TO_EDGE,
            Wrap.CLAMP_TO_EDGE,
            Wrap.CLAMP_TO_EDGE,
            0xFF000000,
            EdgeType.FLOAT,
            false);

    @Override
    public float anisotropy() {
        return Math.min(this.anisotropy, RenderSystem.getDevice().getDeviceInfo().limits().maxAnisotropy());
    }

    /**
     * @return The filter to use when making the image smaller (minification)
     */
    public FilterMode minFilter() {
        return this.blur ? FilterMode.LINEAR : FilterMode.NEAREST;
    }

    /**
     * @return The filter to use when making the image larger (magnification)
     */
    public FilterMode magFilter() {
        return this.blur ? FilterMode.LINEAR : FilterMode.NEAREST;
    }

    /**
     * @return The address mode for the X axis. Modes that RenderPearl does not support fall back to
     * {@link AddressMode#CLAMP_TO_EDGE}
     */
    public AddressMode addressModeX() {
        return this.wrapX.toAddressMode();
    }

    /**
     * @return The address mode for the Y axis. Modes that RenderPearl does not support fall back to
     * {@link AddressMode#CLAMP_TO_EDGE}
     */
    public AddressMode addressModeY() {
        return this.wrapY.toAddressMode();
    }

    /**
     * Creates a new sampler object matching this filter.
     * <p><b>NOTE: The returned sampler is owned by the caller and must be closed.</b></p>
     *
     * @return A new sampler with this filter state
     */
    public GpuSampler createSampler() {
        RenderSystem.assertOnRenderThread();
        return RenderSystem.getDevice().createSampler(
                this.addressModeX(),
                this.addressModeY(),
                this.minFilter(),
                this.magFilter(),
                Math.max(1, (int) this.anisotropy()),
                this.mipmap ? OptionalDouble.empty() : OptionalDouble.of(0.0));
    }

    /**
     * Depth-texture compare functions.
     */
    public enum CompareFunction {
        NEVER(GL_NEVER),
        ALWAYS(GL_ALWAYS),
        LESS(GL_LESS),
        LEQUAL(GL_LEQUAL),
        EQUAL(GL_EQUAL),
        NOT_EQUAL(GL_NOTEQUAL),
        GEQUAL(GL_GEQUAL),
        GREATER(GL_GREATER);

        public static final Codec<CompareFunction> CODEC = EnumCodec.<CompareFunction>builder("Compare Function")
                .values(CompareFunction.class)
                .build();

        private final int id;

        CompareFunction(int id) {
            this.id = id;
        }

        /**
         * @return The OpenGL id of this compare function
         */
        public int getId() {
            return this.id;
        }
    }

    /**
     * Texture wrap modes.
     */
    public enum Wrap {
        CLAMP_TO_EDGE(GL_CLAMP_TO_EDGE),
        CLAMP_TO_BORDER(GL_CLAMP_TO_BORDER),
        MIRRORED_REPEAT(GL_MIRRORED_REPEAT),
        REPEAT(GL_REPEAT),
        MIRROR_CLAMP_TO_EDGE(GL_MIRROR_CLAMP_TO_EDGE);

        public static final Codec<Wrap> CODEC = EnumCodec.<Wrap>builder("Texture Wrap")
                .values(Wrap.class)
                .build();
        public static final Int2ObjectMap<Wrap> BY_GL_ID;

        static {
            Int2ObjectMap<Wrap> map = new Int2ObjectArrayMap<>();
            for (Wrap filter : values()) {
                map.put(filter.id, filter);
            }
            BY_GL_ID = Int2ObjectMaps.unmodifiable(map);
        }

        private final int id;

        Wrap(int id) {
            this.id = id;
        }

        /**
         * @return The OpenGL id of this wrap mode
         */
        public int getId() {
            return this.id;
        }

        /**
         * @return The RenderPearl address mode closest to this wrap mode
         */
        public AddressMode toAddressMode() {
            return this == REPEAT ? AddressMode.REPEAT : AddressMode.CLAMP_TO_EDGE;
        }
    }

    /**
     * Edge color data types.
     */
    public enum EdgeType {
        FLOAT, INT, UINT;

        public static final Codec<EdgeType> CODEC = EnumCodec.<EdgeType>builder("Edge Data Type")
                .values(EdgeType.class)
                .build();
    }
}
