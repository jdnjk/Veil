package foundry.veil.api.client.render.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.ext.AbstractTextureExtension;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;

import org.jetbrains.annotations.Nullable;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import static org.lwjgl.opengl.GL13C.GL_TEXTURE_CUBE_MAP;

/**
 * A cubemap texture type that loads from a single 2D texture laid out as a horizontal cross (4x3 tiles).
 *
 * <p>Since Minecraft 26.3 this is a {@link ReloadableTexture} so the vanilla texture manager can load and reload it.
 * See {@link CubemapTexture} for the face layout.</p>
 *
 * @since 3.1.0
 */
public class SimpleCubemapTexture extends ReloadableTexture implements VeilPreloadedTexture, AbstractTextureExtension {

    private static final Logger LOGGER = LogUtils.getLogger();

    protected final Identifier location;

    public SimpleCubemapTexture(Identifier location) {
        super(location);
        this.location = location;
        this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
    }

    @Override
    public CompletableFuture<?> preload(ResourceManager resourceManager, Executor backgroundExecutor) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return this.loadContents(resourceManager);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }, backgroundExecutor).exceptionally(e -> {
            LOGGER.error("Failed to load cubemap texture {}", this.location, e);
            return TextureContents.createMissing();
        }).thenAcceptAsync(this::apply, VeilRenderSystem.renderThreadExecutor());
    }

    @Override
    public @NotNull TextureContents loadContents(@NotNull ResourceManager resourceManager) throws IOException {
        TextureImage textureImage = TextureImage.load(resourceManager, this.location);
        NativeImage image = textureImage.getImage();
        int width = image.getWidth();
        int height = image.getHeight();
        if (height != width * 3 / 4) {
            textureImage.close();
            throw new IOException("Expected cubemap image to be " + width + "x" + (width * 3 / 4) + ". Was " + width + "x" + height);
        }
        return new TextureContents(image, textureImage.getTextureMetadata());
    }

    @Override
    protected void setSampler(TextureContents contents) {
        this.sampler = RenderSystem.getSamplerCache().getClampToEdge(contents.blur() ? FilterMode.LINEAR : FilterMode.NEAREST);
    }

    @Override
    protected void doLoad(NativeImage image) {
        this.close();
        if (image.getHeight() != image.getWidth() * 3 / 4) {
            // Missing texture fallback: use the whole image on every face
            int size = Math.min(image.getWidth(), image.getHeight());
            this.texture = CubemapTexture.createCubemap(this.location.toString(), GpuFormat.RGBA8_UNORM, size, 1);
            this.textureView = RenderSystem.getDevice().createTextureView(this.texture);
            for (int i = 0; i < 6; i++) {
                CubemapTexture.uploadFace(this.texture, i, image, 0, 0, size);
            }
            return;
        }

        int tileSize = image.getWidth() / 4;
        this.texture = CubemapTexture.createCubemap(this.location.toString(), GpuFormat.RGBA8_UNORM, tileSize, 1);
        this.textureView = RenderSystem.getDevice().createTextureView(this.texture);

        CubemapTexture.uploadFace(this.texture, CubemapTexture.getLayer(Direction.UP), image, tileSize, 0, tileSize);
        CubemapTexture.uploadFace(this.texture, CubemapTexture.getLayer(Direction.WEST), image, 0, tileSize, tileSize);
        CubemapTexture.uploadFace(this.texture, CubemapTexture.getLayer(Direction.SOUTH), image, tileSize, tileSize, tileSize);
        CubemapTexture.uploadFace(this.texture, CubemapTexture.getLayer(Direction.EAST), image, tileSize * 2, tileSize, tileSize);
        CubemapTexture.uploadFace(this.texture, CubemapTexture.getLayer(Direction.NORTH), image, tileSize * 3, tileSize, tileSize);
        CubemapTexture.uploadFace(this.texture, CubemapTexture.getLayer(Direction.DOWN), image, tileSize, tileSize * 2, tileSize);
    }

    @Override
    public int getTextureTarget() {
        return GL_TEXTURE_CUBE_MAP;
    }

    protected static class TextureImage implements Closeable {
        @Nullable
        private final TextureMetadataSection metadata;
        @Nullable
        private final NativeImage image;
        @Nullable
        private final IOException exception;

        public TextureImage(IOException exception) {
            this.exception = exception;
            this.metadata = null;
            this.image = null;
        }

        public TextureImage(@Nullable TextureMetadataSection metadata, NativeImage image) {
            this.exception = null;
            this.metadata = metadata;
            this.image = image;
        }

        public static TextureImage load(ResourceManager resourceManager, Identifier location) {
            try {
                Resource resource = resourceManager.getResourceOrThrow(location);

                NativeImage nativeimage;
                try (InputStream inputstream = resource.open()) {
                    nativeimage = NativeImage.read(inputstream);
                }

                TextureMetadataSection texturemetadatasection = null;

                try {
                    texturemetadatasection = resource.metadata().getSection(TextureMetadataSection.TYPE).orElse(null);
                } catch (RuntimeException | IOException e) {
                    LOGGER.warn("Failed reading metadata of: {}", location, e);
                }

                return new TextureImage(texturemetadatasection, nativeimage);
            } catch (IOException ioexception) {
                return new TextureImage(ioexception);
            }
        }

        @Nullable
        public TextureMetadataSection getTextureMetadata() {
            return this.metadata;
        }

        public NativeImage getImage() throws IOException {
            if (this.exception != null) {
                throw this.exception;
            } else {
                return this.image;
            }
        }

        @Override
        public void close() {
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
