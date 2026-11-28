package foundry.veil.api.client.util;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.datafixers.util.Either;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.Object2IntArrayMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.renderer.rendertype.RenderType;

import java.util.Locale;
import java.util.Map;

public class VertexFormatCodec {

    private static final Map<String, VertexFormatElement> DEFAULT_ELEMENTS = Map.of(
            "POSITION", new VertexFormatElement(DefaultVertexFormat.POSITION_SEMANTIC_NAME, 0, GpuFormat.RGB32_FLOAT),
            "COLOR", new VertexFormatElement(DefaultVertexFormat.COLOR_SEMANTIC_NAME, 0, GpuFormat.RGBA8_UNORM),
            "UV0", new VertexFormatElement(DefaultVertexFormat.UV0_SEMANTIC_NAME, 0, GpuFormat.RG32_FLOAT),
            "UV1", new VertexFormatElement(DefaultVertexFormat.UV1_SEMANTIC_NAME, 0, GpuFormat.RG16_SINT),
            "UV2", new VertexFormatElement(DefaultVertexFormat.UV2_SEMANTIC_NAME, 0, GpuFormat.RG16_SINT),
            "NORMAL", new VertexFormatElement(DefaultVertexFormat.NORMAL_SEMANTIC_NAME, 0, GpuFormat.RGBA8_SNORM),
            "UV", new VertexFormatElement("UV", 0, GpuFormat.RG32_FLOAT));
    private static final Map<String, VertexFormat> DEFAULT_FORMATS = Map.ofEntries(
            Map.entry("BLOCK", DefaultVertexFormat.BLOCK),
            Map.entry("ENTITY", DefaultVertexFormat.ENTITY),
            Map.entry("ENTITY_GLINT_SPECIAL", DefaultVertexFormat.ENTITY_GLINT_SPECIAL),
            Map.entry("PARTICLE", DefaultVertexFormat.PARTICLE),
            Map.entry("POSITION", DefaultVertexFormat.POSITION),
            Map.entry("POSITION_COLOR", DefaultVertexFormat.POSITION_COLOR),
            Map.entry("POSITION_COLOR_NORMAL", DefaultVertexFormat.POSITION_COLOR_NORMAL),
            Map.entry("POSITION_COLOR_LIGHTMAP", DefaultVertexFormat.POSITION_COLOR_LIGHTMAP),
            Map.entry("POSITION_TEX", DefaultVertexFormat.POSITION_TEX),
            Map.entry("POSITION_TEX_COLOR", DefaultVertexFormat.POSITION_TEX_COLOR),
            Map.entry("POSITION_COLOR_TEX_LIGHTMAP", DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP),
            Map.entry("POSITION_TEX_LIGHTMAP_COLOR", DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR),
            Map.entry("POSITION_TEX_COLOR_NORMAL", DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            Map.entry("POSITION_COLOR_LINE_WIDTH", DefaultVertexFormat.POSITION_COLOR_LINE_WIDTH),
            Map.entry("POSITION_COLOR_NORMAL_LINE_WIDTH", DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH));
    /**
     * Names of vertex formats that no longer exist in 26.3, mapped to their closest equivalent. Only used while
     * decoding so old packs keep loading.
     */
    private static final Map<String, VertexFormat> LEGACY_FORMATS = Map.of(
            "NEW_ENTITY", DefaultVertexFormat.ENTITY,
            "BLIT_SCREEN", DefaultVertexFormat.POSITION_TEX);
    private static final Object2IntMap<String> DEFAULT_BUFFER_SIZES = new Object2IntArrayMap<>(Map.of(
            "BIG", RenderType.BIG_BUFFER_SIZE,
            "SMALL", RenderType.SMALL_BUFFER_SIZE,
            "TRANSIENT", RenderType.TRANSIENT_BUFFER_SIZE));

    private static final Codec<GpuFormat> FORMAT_CODEC = Codec.STRING.flatXmap(name -> {
        for (GpuFormat format : GpuFormat.values()) {
            if (format.name().equalsIgnoreCase(name)) {
                return DataResult.success(format);
            }
        }
        return DataResult.error(() -> "Unknown vertex element format: " + name.toLowerCase(Locale.ROOT));
    }, format -> DataResult.success(format.name().toLowerCase(Locale.ROOT)));
    public static final Codec<PrimitiveTopology> MODE_CODEC = Codec.STRING.flatXmap(name -> {
        for (PrimitiveTopology mode : PrimitiveTopology.values()) {
            if (mode.name().equalsIgnoreCase(name)) {
                return DataResult.success(mode);
            }
        }
        return DataResult.error(() -> "Unknown mode: " + name.toLowerCase(Locale.ROOT));
    }, mode -> DataResult.success(mode.name().toLowerCase(Locale.ROOT)));

    private static final Codec<VertexFormatElement> DEFAULT_ELEMENT_CODEC = Codec.STRING.flatXmap(name -> {
        String key = name.toUpperCase(Locale.ROOT);
        VertexFormatElement element = DEFAULT_ELEMENTS.get(key);
        return element != null ? DataResult.success(element) : DataResult.error(() -> "Unknown default element: " + key);
    }, element -> {
        for (Map.Entry<String, VertexFormatElement> entry : DEFAULT_ELEMENTS.entrySet()) {
            if (element.equals(entry.getValue())) {
                return DataResult.success(entry.getKey());
            }
        }
        return DataResult.error(() -> "Unknown default element for: " + element);
    });
    private static final Codec<VertexFormatElement> FULL_ELEMENT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("name").forGetter(VertexFormatElement::name),
            Codec.INT.fieldOf("offset").forGetter(VertexFormatElement::offset),
            FORMAT_CODEC.fieldOf("format").forGetter(VertexFormatElement::format)
    ).apply(instance, VertexFormatElement::new));

    public static final Codec<VertexFormatElement> ELEMENT_CODEC = Codec.either(DEFAULT_ELEMENT_CODEC, FULL_ELEMENT_CODEC).xmap(either -> either.map(a -> a, a -> a), element -> {
        for (Map.Entry<String, VertexFormatElement> entry : DEFAULT_ELEMENTS.entrySet()) {
            if (element.equals(entry.getValue())) {
                return Either.left(element);
            }
        }
        return Either.right(element);
    });

    private static final Codec<VertexFormat> DEFAULT_CODEC = Codec.STRING.flatXmap(name -> {
        String key = name.toUpperCase(Locale.ROOT);
        VertexFormat format = DEFAULT_FORMATS.get(key);
        if (format == null) {
            format = LEGACY_FORMATS.get(key);
        }
        return format != null ? DataResult.success(format) : DataResult.error(() -> "Unknown default vertex format: " + key);
    }, format -> {
        for (Map.Entry<String, VertexFormat> entry : DEFAULT_FORMATS.entrySet()) {
            if (format.equals(entry.getValue())) {
                return DataResult.success(entry.getKey());
            }
        }
        return DataResult.error(() -> "Unknown default vertex format for: " + format);
    });
    private static final Codec<VertexFormat> FULL_CODEC = null;/*Codec.unboundedMap(Codec.STRING, ELEMENT_CODEC).xmap(map -> new VertexFormat(ImmutableMap.copyOf(map)), format -> {
        List<String> keys = format.getElementAttributeNames();
        List<VertexFormatElement> values = format.getElements();
        ImmutableMap.Builder<String, VertexFormatElement> map = ImmutableMap.builderWithExpectedSize(keys.size());
        for (int i = 0; i < keys.size(); i++) {
            map.put(keys.get(i), values.get(i));
        }
        return map.build();
    });*/

//    public static final Codec<VertexFormat> CODEC = Codec.either(DEFAULT_CODEC, FULL_CODEC).xmap(either -> either.map(a -> a, a -> a), format -> {
//        for (Map.Entry<String, VertexFormat> entry : DEFAULT_FORMATS.entrySet()) {
//            if (format.equals(entry.getValue())) {
//                return Either.left(format);
//            }
//        }
//        return Either.right(format);
//    });
    public static final Codec<VertexFormat> CODEC = DEFAULT_CODEC;

    private static final Codec<Integer> DEFAULT_SIZE_CODEC = Codec.STRING.flatXmap(name -> {
        String key = name.toUpperCase(Locale.ROOT);
        int format = DEFAULT_BUFFER_SIZES.getOrDefault(key, -1);
        return format != -1 ? DataResult.success(format) : DataResult.error(() -> "Unknown default buffer size: " + key);
    }, format -> {
        for (Object2IntMap.Entry<String> entry : DEFAULT_BUFFER_SIZES.object2IntEntrySet()) {
            if (format == entry.getIntValue()) {
                return DataResult.success(entry.getKey());
            }
        }
        return DataResult.error(() -> "Unknown default vertex format for: " + format);
    });

    public static final Codec<Integer> BUFFER_SIZE_CODEC = Codec.either(DEFAULT_SIZE_CODEC, Codec.intRange(0, Integer.MAX_VALUE)).xmap(either -> either.map(a -> a, a -> a), format -> {
        for (Object2IntMap.Entry<String> entry : DEFAULT_BUFFER_SIZES.object2IntEntrySet()) {
            if (format == entry.getIntValue()) {
                return Either.left(format);
            }
        }
        return Either.right(format);
    });

    public static Map<String, VertexFormat> getDefaultFormats() {
        return DEFAULT_FORMATS;
    }
}
