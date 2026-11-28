package foundry.veil.api.client.util;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.veil.api.client.render.VeilRenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.lwjgl.opengl.GL11C.*;
import static org.lwjgl.opengl.GL12C.GL_TEXTURE_BASE_LEVEL;
import static org.lwjgl.opengl.GL12C.GL_TEXTURE_MAX_LEVEL;
import static org.lwjgl.stb.STBImageWrite.stbi_flip_vertically_on_write;
import static org.lwjgl.stb.STBImageWrite.stbi_write_png;

/**
 * Properly downloads textures from the GPU and writes them to a file asynchronously.
 *
 * <p>Since Minecraft 26.3 textures are read back through RenderPearl, so this works on every backend. The texture must
 * have been created with {@link GpuTexture#USAGE_COPY_SRC}.</p>
 *
 * @author Ocelot
 */
public final class TextureDownloader {

    private TextureDownloader() {
    }

    /**
     * Writes the specified texture to file with the specified name. If the texture has several mipmap levels, then the
     * file name will be <code>name-#.png</code>.
     *
     * @param name         The name of the file to save to
     * @param outputFolder The folder to place the file in
     * @param texture      The texture to download
     * @param flip         Whether to flip the image on write
     * @return A future for when all texture levels have been downloaded and saved
     * @since 26.3
     */
    public static CompletableFuture<?> save(String name, Path outputFolder, GpuTexture texture, boolean flip) {
        return save(name, outputFolder, texture, 0, texture.getMipLevels(), flip);
    }

    /**
     * Writes the mip levels visible through the specified view to file with the specified name.
     *
     * @param name         The name of the file to save to
     * @param outputFolder The folder to place the file in
     * @param view         The texture view to download
     * @param flip         Whether to flip the image on write
     * @return A future for when all texture levels have been downloaded and saved
     * @since 26.3
     */
    public static CompletableFuture<?> save(String name, Path outputFolder, GpuTextureView view, boolean flip) {
        return save(name, outputFolder, view.texture(), view.baseMipLevel(), view.mipLevels(), flip);
    }

    private static CompletableFuture<?> save(String name, Path outputFolder, GpuTexture texture, int baseLevel, int levels, boolean flip) {
        RenderSystem.assertOnRenderThread();
        if ((texture.usage() & GpuTexture.USAGE_COPY_SRC) == 0) {
            return CompletableFuture.failedFuture(new IOException("Texture '" + texture.getLabel() + "' can't be downloaded since it was not created with USAGE_COPY_SRC"));
        }

        List<CompletableFuture<?>> result = new ArrayList<>(levels);
        for (int level = baseLevel; level < baseLevel + levels; level++) {
            Path outputFile = outputFolder.resolve(name + (levels == 1 ? "" : "-" + level) + ".png");
            try {
                if (!Files.exists(outputFile)) {
                    Files.createFile(outputFile);
                }
                result.add(saveLevel(texture, level, outputFile, flip));
            } catch (Exception e) {
                result.add(CompletableFuture.failedFuture(e));
            }
        }
        return CompletableFuture.allOf(result.toArray(CompletableFuture[]::new));
    }

    private static CompletableFuture<?> saveLevel(GpuTexture texture, int level, Path outputFile, boolean flip) throws IOException {
        GpuFormat format = texture.getFormat();
        int components = getOutputComponents(format);
        int width = texture.getWidth(level);
        int height = texture.getHeight(level);
        int blockSize = format.blockSize();

        CompletableFuture<Void> future = new CompletableFuture<>();
        GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "Veil Texture Download", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) width * height * blockSize);
        RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, buffer, 0L, () -> {
            ByteBuffer image;
            try (GpuBufferSlice.MappedView read = buffer.map(true, false)) {
                image = convert(read.data().order(ByteOrder.nativeOrder()), format, width * height, components);
            } catch (Throwable t) {
                buffer.close();
                future.completeExceptionally(t);
                return;
            }
            buffer.close();

            ByteBuffer pixels = image;
            CompletableFuture.runAsync(() -> writePng(outputFile, width, height, components, pixels, flip), Util.ioPool()).whenComplete((unused, error) -> {
                if (error != null) {
                    future.completeExceptionally(error);
                } else {
                    future.complete(null);
                }
            });
        }, level);
        return future;
    }

    private static int getOutputComponents(GpuFormat format) throws IOException {
        if (format.hasDepthAspect()) {
            return 1;
        }
        return switch (format.componentType()) {
            case UNORM_8, UNORM_16, FLOAT_16, FLOAT_32 -> format.componentCount();
            default -> throw new IOException("Unsupported texture format for download: " + format);
        };
    }

    private static ByteBuffer convert(ByteBuffer data, GpuFormat format, int pixels, int components) {
        ByteBuffer image = MemoryUtil.memAlloc(pixels * components);
        try {
            int blockSize = format.blockSize();
            if (format.hasDepthAspect()) {
                for (int i = 0; i < pixels; i++) {
                    int offset = i * blockSize;
                    float depth = switch (format) {
                        case D16_UNORM -> (data.getShort(offset) & 0xFFFF) / 65535.0F;
                        case D24_UNORM_S8_UINT -> (data.getInt(offset) >>> 8) / (float) 0xFFFFFF;
                        default -> data.getFloat(offset);
                    };
                    image.put(i, toByte(depth));
                }
                return image;
            }

            int componentSize = format.componentType().byteSize();
            for (int i = 0; i < pixels; i++) {
                for (int c = 0; c < components; c++) {
                    int offset = i * blockSize + c * componentSize;
                    byte value = switch (format.componentType()) {
                        case UNORM_8 -> data.get(offset);
                        case UNORM_16 -> (byte) ((data.getShort(offset) & 0xFFFF) >>> 8);
                        case FLOAT_16 -> toByte(Float.float16ToFloat(data.getShort(offset)));
                        case FLOAT_32 -> toByte(data.getFloat(offset));
                        default -> 0;
                    };
                    image.put(i * components + c, value);
                }
            }
            return image;
        } catch (Throwable t) {
            MemoryUtil.memFree(image);
            throw t;
        }
    }

    private static byte toByte(float value) {
        return (byte) Math.round(Math.clamp(value, 0.0F, 1.0F) * 255.0F);
    }

    private static void writePng(Path outputFile, int width, int height, int components, ByteBuffer image, boolean flip) {
        try {
            if (flip) {
                stbi_flip_vertically_on_write(true);
            }
            boolean success = stbi_write_png(outputFile.toString(), width, height, components, image, 0);
            if (flip) {
                stbi_flip_vertically_on_write(false);
            }
            if (!success) {
                throw new CompletionException(new IOException("Failed to write image to: " + outputFile));
            }
        } finally {
            MemoryUtil.memFree(image);
        }
    }

    /**
     * Writes the specified OpenGL texture to file with the specified name. If the texture specifies mipmap levels, then the file name will be <code>name-#.png</code>.
     *
     * @param name         The name of the file to save to
     * @param outputFolder The folder to place the file in
     * @param texture      The OpenGL id of the texture to download
     * @param flip         Whether to flip the image on write
     * @return A future for when all texture levels have been downloaded and saved
     * @deprecated Raw texture ids only exist on the OpenGL backend. Use {@link #save(String, Path, GpuTexture, boolean)}
     */
    @Deprecated
    public static CompletableFuture<?> save(String name, Path outputFolder, int texture, boolean flip) {
        if (!VeilRenderSystem.isOpenGl()) {
            return CompletableFuture.failedFuture(new UnsupportedOperationException("Raw texture ids can only be downloaded on the OpenGL backend"));
        }

        int previous = glGetInteger(GL_TEXTURE_BINDING_2D);
        glBindTexture(GL_TEXTURE_2D, texture);
        int base = glGetTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_BASE_LEVEL);
        int max = glGetTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL);
        if (max == 1000) {
            max = 0;
        }

        List<CompletableFuture<?>> result = new ArrayList<>(max - base + 1);
        for (int level = base; level <= max; level++) {
            Path outputFile = outputFolder.resolve(name + (base == max ? "" : "-" + level) + ".png");
            if (!Files.exists(outputFile)) {
                try {
                    Files.createFile(outputFile);
                } catch (Exception e) {
                    result.add(CompletableFuture.failedFuture(e));
                    continue;
                }
            }

            int width = glGetTexLevelParameteri(GL_TEXTURE_2D, level, GL_TEXTURE_WIDTH);
            int height = glGetTexLevelParameteri(GL_TEXTURE_2D, level, GL_TEXTURE_HEIGHT);
            int format = glGetTexLevelParameteri(GL_TEXTURE_2D, level, GL_TEXTURE_INTERNAL_FORMAT);

            boolean floating = format == GL_DEPTH_COMPONENT;
            int components = floating ? 1 : 4;
            ByteBuffer image = MemoryUtil.memAlloc(width * height * components);
            glGetTexImage(GL_TEXTURE_2D, level, floating ? GL_DEPTH_COMPONENT : GL_RGBA, GL_UNSIGNED_BYTE, image);
            result.add(CompletableFuture.runAsync(() -> writePng(outputFile, width, height, components, image, flip), Util.ioPool()));
        }
        // Restore the binding so the GlStateManager cache stays valid
        glBindTexture(GL_TEXTURE_2D, previous);
        return CompletableFuture.allOf(result.toArray(CompletableFuture[]::new));
    }

    /**
     * Writes the specified texture to file with the specified name. If the texture specifies mipmap levels, then the file name will be <code>name-#.png</code>.
     *
     * @param name         The name of the file to save to
     * @param outputFolder The folder to place the file in
     * @param texture      The texture object to download
     * @param flip         Whether to flip the image on write
     * @return A future for when all texture levels have been downloaded and saved
     */
    public static CompletableFuture<?> save(String name, Path outputFolder, AbstractTexture texture, boolean flip) {
        return save(name, outputFolder, texture.getTextureView(), flip);
    }

    /**
     * Writes the specified texture to file with the specified name. If the texture specifies mipmap levels, then the file name will be <code>name-#.png</code>. The missing texture will be written if there is no texture with that id.
     *
     * @param name         The name of the file to save to
     * @param outputFolder The folder to place the file in
     * @param texture      The id of the registered texture object
     * @param flip         Whether to flip the image on write
     * @return A future for when all texture levels have been downloaded and saved
     */
    public static CompletableFuture<?> save(String name, Path outputFolder, Identifier texture, boolean flip) {
        AbstractTexture abstractTexture = Minecraft.getInstance().getTextureManager().getTexture(texture);
        if (abstractTexture == null) {
            abstractTexture = Minecraft.getInstance().getTextureManager().getTexture(MissingTextureAtlasSprite.getLocation());
        }
        return save(name, outputFolder, abstractTexture, flip);
    }
}
