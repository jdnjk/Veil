package foundry.veil.api.client.render.texture;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.server.packs.metadata.MetadataSectionType;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * The <code>veil:texture_type</code> metadata section of a texture <code>.mcmeta</code> file.
 *
 * @param type The type of texture to create
 */
public record TextureTypeMetadataSection(TextureType type) {

    public static final Codec<TextureTypeMetadataSection> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            TextureType.CODEC.optionalFieldOf("type", TextureType.TEXTURE_2D).forGetter(TextureTypeMetadataSection::type)
    ).apply(instance, TextureTypeMetadataSection::new));

    /**
     * The metadata section type to use with {@link net.minecraft.server.packs.resources.ResourceMetadata#getSection(MetadataSectionType)}.
     */
    public static final MetadataSectionType<TextureTypeMetadataSection> SERIALIZER = new MetadataSectionType<>("veil:texture_type", CODEC);

    public enum TextureType {
        TEXTURE_2D,
        TEXTURE_2D_ARRAY,
        TEXTURE_CUBE_MAP;

        private static final TextureType[] VALUES = TextureType.values();

        public static final Codec<TextureType> CODEC = Codec.STRING.comapFlatMap(name -> {
            for (TextureType value : VALUES) {
                if (value.getSerializedName().equalsIgnoreCase(name)) {
                    return DataResult.success(value);
                }
            }
            return DataResult.error(() -> "Unknown texture type: " + name + ". Expected one of " + Arrays.stream(VALUES)
                    .map(TextureType::getSerializedName)
                    .collect(Collectors.joining(", ")));
        }, TextureType::getSerializedName);

        /**
         * @return The name of this type in json, for example <code>2d_array</code>
         */
        public String getSerializedName() {
            return this.name().substring(8).toLowerCase(Locale.ROOT);
        }
    }
}
