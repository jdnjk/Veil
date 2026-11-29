package foundry.veil.api.client.render.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.ext.AbstractTextureExtension;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.system.NativeResource;
import org.slf4j.Logger;

import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * A layered texture loaded from several 2D images of the same size.
 *
 * Loads and reloads through the vanilla texture manager.
 */
public class SimpleArrayTexture extends ReloadableTexture implements VeilPreloadedTexture, AbstractTextureExtension {

    private static final Logger LOGGER = LogUtils.getLogger();

    protected final Identifier[] locations;

    public SimpleArrayTexture(Identifier... locations) {
        super(validate(locations)[0]);
        this.locations = locations;
        this.sampler = ArrayTexture.createSampler(false, false);
    }

    private static Identifier[] validate(Identifier[] locations) {
        if (locations.length == 0) {
            throw new IllegalStateException("SimpleArrayTexture requires at least one location");
        }
        return locations;
    }

    /**
     * @return The number of layers in this texture
     */
    public int getLayers() {
        return this.locations.length;
    }

    @Override
    public CompletableFuture<?> preload(ResourceManager resourceManager, Executor backgroundExecutor) {
        return CompletableFuture.supplyAsync(() -> this.loadContents(resourceManager), backgroundExecutor)
                .thenAcceptAsync(this::apply, VeilRenderSystem.renderThreadExecutor());
    }

    @Override
    public @NotNull TextureContents loadContents(@NotNull ResourceManager resourceManager) {
        TextureImage[] textureImages = TextureImage.load(resourceManager, this.locations);
        try {
            for (TextureImage textureImage : textureImages) {
                textureImage.throwIfError();
            }

            NativeImage first = textureImages[0].getImage();
            int width = first.getWidth();
            int height = first.getHeight();
            NativeImage stacked = new NativeImage(width, height * textureImages.length, false);
            for (int i = 0; i < textureImages.length; i++) {
                textureImages[i].getImage().copyRect(stacked, 0, 0, 0, i * height, width, height, false, false);
            }
            return new TextureContents(stacked, textureImages[0].getTextureMetadata());
        } catch (IOException e) {
            LOGGER.error("Failed to load array texture {}", this.resourceId(), e);
            try (TextureContents missing = TextureContents.createMissing()) {
                NativeImage image = missing.image();
                int width = image.getWidth();
                int height = image.getHeight();
                NativeImage stacked = new NativeImage(width, height * this.locations.length, false);
                for (int i = 0; i < this.locations.length; i++) {
                    image.copyRect(stacked, 0, 0, 0, i * height, width, height, false, false);
                }
                return new TextureContents(stacked, null);
            }
        } finally {
            for (TextureImage textureImage : textureImages) {
                textureImage.free();
            }
        }
    }

    @Override
    protected void setSampler(TextureContents contents) {
        this.sampler = ArrayTexture.createSampler(contents.blur(), false);
    }

    @Override
    protected void doLoad(NativeImage image) {
        GpuDevice device = RenderSystem.getDevice();
        this.close();
        int layerHeight = image.getHeight() / this.locations.length;
        this.texture = ArrayTexture.createArrayTexture(this.resourceId().toString(), GpuFormat.RGBA8_UNORM, 1, image.getWidth(), layerHeight, this.locations.length);
        this.textureView = device.createTextureView(this.texture);
        var encoder = device.createCommandEncoder();
        var pixels = image.getPixelBytes();
        int width = image.getWidth();
        int layerBytes = Math.multiplyExact(Math.multiplyExact(width, layerHeight), GpuFormat.RGBA8_UNORM.blockSize());
        for (int layer = 0; layer < this.locations.length; layer++) {
            encoder.writeToTexture(this.texture, pixels.slice(layer * layerBytes, layerBytes), 0, layer, 0, 0, width, layerHeight);
        }
    }

    public static class TextureImage implements NativeResource {

        private final NativeImage image;
        private final TextureMetadataSection metadata;
        private final IOException exception;

        public TextureImage(IOException exception) {
            this.image = null;
            this.metadata = null;
            this.exception = Objects.requireNonNull(exception, "exception");
        }

        public TextureImage(NativeImage image, @Nullable TextureMetadataSection metadata) {
            this.image = Objects.requireNonNull(image, "image");
            this.metadata = metadata;
            this.exception = null;
        }

        public static TextureImage[] load(ResourceManager resourceManager, Identifier... locations) {
            TextureImage[] images = new TextureImage[locations.length];
            if (locations.length == 0) {
                return images;
            }

            int width = 0;
            int height = 0;
            for (int i = 0; i < locations.length; i++) {
                NativeImage image = null;
                try {
                    Identifier location = locations[i];
                    Resource resource = resourceManager.getResourceOrThrow(location);

                    try (InputStream inputstream = resource.open()) {
                        image = NativeImage.read(inputstream);
                    }
                    if (width == 0 || height == 0) {
                        width = image.getWidth();
                        height = image.getHeight();
                    } else if (image.getWidth() != width || image.getHeight() != height) {
                        throw new IOException("Layer " + i + " dimensions don't match");
                    }

                    TextureMetadataSection metadata = null;
                    try {
                        metadata = resource.metadata().getSection(TextureMetadataSection.TYPE).orElse(null);
                    } catch (Exception e) {
                        LOGGER.warn("Failed reading metadata of: {}", location, e);
                    }

                    images[i] = new TextureImage(image, metadata);
                } catch (IOException e) {
                    if (image != null) {
                        image.close();
                    }
                    images[i] = new TextureImage(e);
                }
            }

            return images;
        }

        public NativeImage getImage() throws IOException {
            if (this.exception != null) {
                throw this.exception;
            } else {
                return this.image;
            }
        }

        public @Nullable TextureMetadataSection getTextureMetadata() {
            return this.metadata;
        }

        public @Nullable IOException getException() {
            return this.exception;
        }

        @Override
        public void free() {
            if (this.image != null) {
                this.image.close();
            }
        }

        public void throwIfError() throws IOException {
            if (this.exception != null) {
                throw this.exception;
            }
        }
    }
}
