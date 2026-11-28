package foundry.veil.impl.client.editor;

import com.mojang.blaze3d.Blaze3D;
import com.mojang.renderpearl.api.textures.GpuTexture;
import foundry.imgui.api.ImGuiMC;
import foundry.imgui.api.ImGuiTextureProvider;
import foundry.veil.Veil;
import foundry.veil.api.client.editor.SingleWindowInspector;
import foundry.veil.api.client.imgui.VeilImGuiUtil;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import foundry.veil.api.client.render.shader.program.ShaderProgram;
import foundry.veil.api.client.render.shader.uniform.ShaderUniform;
import foundry.veil.api.client.util.TextureDownloader;
import foundry.veil.ext.TextureManagerExtension;
import imgui.ImGui;
import imgui.flag.ImGuiDir;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.NativeResource;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Displays every texture registered in the Minecraft texture manager.
 * <p>
 * In 26.3 there is no way to enumerate raw GPU textures across backends, so this inspects
 * {@link net.minecraft.client.renderer.texture.TextureManager} entries instead of scanning OpenGL ids.
 */
@ApiStatus.Internal
public class TextureInspector extends SingleWindowInspector {

    public static final Component TITLE = Component.translatable("inspector.veil.texture.title");
    public static final Component DOWNLOAD = Component.translatable("inspector.veil.texture.button.download");
    public static final Component POP_OUT = Component.translatable("inspector.veil.texture.toggle.pop_out");
    public static final Component FLIP_X = Component.translatable("inspector.veil.texture.toggle.flip_x");
    public static final Component FLIP_Y = Component.translatable("inspector.veil.texture.toggle.flip_y");
    public static final Component NO_TEXTURE = Component.translatable("inspector.veil.texture.asset.missing");
    private static final Identifier DEBUG_CUBEMAP_SHADER = Veil.veilPath("debug/cubemap");
    private static final Identifier DEBUG_ARRAY_SHADER = Veil.veilPath("debug/array");

    private final Map<Identifier, OpenTexture> openTextures;
    private final Map<Identifier, TextureStorage> textureStorage;
    private final ImBoolean flipX;
    private final ImBoolean flipY;
    private Identifier[] textures;
    private int selectedTexture;
    private boolean downloadTextures;
    private CompletableFuture<?> downloadFuture;

    public TextureInspector() {
        this.openTextures = new LinkedHashMap<>();
        this.textureStorage = new HashMap<>();
        this.flipX = new ImBoolean();
        this.flipY = new ImBoolean();
        this.textures = new Identifier[0];
        this.selectedTexture = 0;
        this.downloadFuture = null;
    }

    private static Map<Identifier, AbstractTexture> getTextures() {
        return ((TextureManagerExtension) Minecraft.getInstance().getTextureManager()).veil$getTextures();
    }

    private void scanTextures() {
        Map<Identifier, AbstractTexture> registered = getTextures();
        if (this.textures.length != registered.size()) {
            Identifier selected = this.getSelectedTexture();
            this.textures = registered.keySet().stream().sorted().toArray(Identifier[]::new);
            this.selectedTexture = selected != null ? Math.max(0, Arrays.asList(this.textures).indexOf(selected)) : 0;
            this.openTextures.keySet().removeIf(a -> !registered.containsKey(a));

            Iterator<Map.Entry<Identifier, TextureStorage>> iterator = this.textureStorage.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<Identifier, TextureStorage> entry = iterator.next();
                if (!registered.containsKey(entry.getKey())) {
                    entry.getValue().free();
                    iterator.remove();
                }
            }
        }
    }

    @Override
    public Component getDisplayName() {
        return TITLE;
    }

    @Override
    public Component getGroup() {
        return RENDERER_GROUP;
    }

    private @Nullable Identifier getSelectedTexture() {
        return this.selectedTexture < 0 || this.selectedTexture >= this.textures.length ? null : this.textures[this.selectedTexture];
    }

    @Override
    protected void renderComponents() {
        this.scanTextures();

        Identifier selectedId = this.getSelectedTexture();
        int[] value = {this.selectedTexture};

        ImGui.beginDisabled(this.textures.length == 0);
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() / 2);
        if (ImGui.sliderInt("##textures", value, 0, this.textures.length - 1, selectedId == null ? NO_TEXTURE.getString() : selectedId.toString())) {
            this.selectedTexture = value[0];
        }
        ImGui.endDisabled();
        ImGui.sameLine();

        ImGui.pushButtonRepeat(true);
        ImGui.beginDisabled(this.selectedTexture <= 0);
        if (ImGui.arrowButton("##left", ImGuiDir.Left)) {
            this.selectedTexture--;
        }
        ImGui.endDisabled();
        ImGui.beginDisabled(this.selectedTexture >= this.textures.length - 1);
        ImGui.sameLine(0.0f, ImGui.getStyle().getItemInnerSpacingX());
        if (ImGui.arrowButton("##right", ImGuiDir.Right)) {
            this.selectedTexture++;
        }
        ImGui.endDisabled();
        ImGui.popButtonRepeat();

        ImGui.beginDisabled(this.downloadFuture != null && !this.downloadFuture.isDone());
        ImGui.sameLine();
        if (ImGui.button(DOWNLOAD.getString())) {
            this.downloadTextures = true;
            this.downloadFuture = new CompletableFuture<>();
        }
        ImGui.endDisabled();

        // Update texture id after switching
        selectedId = this.getSelectedTexture();
        OpenTexture openTexture = selectedId != null ? this.openTextures.get(selectedId) : null;
        ImGui.beginDisabled(selectedId == null || (openTexture != null && openTexture.visible.get()));
        ImGui.sameLine(0.0f, ImGui.getStyle().getItemInnerSpacingX());
        if (ImGui.button(POP_OUT.getString()) && selectedId != null) {
            this.openTextures.put(selectedId, new OpenTexture(this.flipX.get(), this.flipY.get()));
        }
        ImGui.endDisabled();

        ImGui.sameLine(0.0f, ImGui.getStyle().getItemInnerSpacingX());
        ImGui.checkbox(FLIP_X.getString(), this.flipX);

        ImGui.sameLine(0.0f, ImGui.getStyle().getItemInnerSpacingX());
        ImGui.checkbox(FLIP_Y.getString(), this.flipY);

        if (selectedId != null) {
            this.addImage(selectedId, this.flipX.get(), this.flipY.get());
        }
    }

    @Override
    public void render() {
        super.render();

        Iterator<Map.Entry<Identifier, OpenTexture>> iterator = this.openTextures.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Identifier, OpenTexture> entry = iterator.next();
            Identifier id = entry.getKey();

            OpenTexture texture = entry.getValue();
            if (!texture.visible.get()) {
                continue;
            }

            ImBoolean open = texture.open;
            if (!open.get()) {
                open.set(true);
                ImGui.setNextWindowSize(800, 600);
            }
            if (ImGui.begin(I18n.get("inspector.veil.texture.asset", id.toString()), open, ImGuiWindowFlags.NoSavedSettings)) {
                ImBoolean flipX = texture.flipX;
                ImBoolean flipY = texture.flipY;
                ImGui.checkbox(FLIP_X.getString(), flipX);
                ImGui.sameLine(0.0f, ImGui.getStyle().getItemInnerSpacingX());
                ImGui.checkbox(FLIP_Y.getString(), flipY);
                this.addImage(id, flipX.get(), flipY.get());
            }
            ImGui.end();

            if (!open.get()) {
                iterator.remove();
            }
        }
    }

    @Override
    public void renderLast() {
        super.renderLast();

        if (this.downloadTextures) {
            this.downloadTextures = false;

            try {
                Minecraft client = Minecraft.getInstance();
                Path outputFolder = Paths.get(client.gameDirectory.toURI()).resolve("debug-out");
                if (!Files.exists(outputFolder)) {
                    Files.createDirectories(outputFolder);
                } else {
                    Files.walkFileTree(outputFolder, new SimpleFileVisitor<>() {
                        @Override
                        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                            Files.delete(file);
                            return FileVisitResult.CONTINUE;
                        }
                    });
                }

                List<CompletableFuture<?>> result = new LinkedList<>();
                for (Map.Entry<Identifier, AbstractTexture> entry : getTextures().entrySet()) {
                    if (getTexture(entry.getValue()) == null) {
                        continue;
                    }
                    result.add(TextureDownloader.save(entry.getKey().toDebugFileName(), outputFolder, entry.getValue(), false));
                }

                this.downloadFuture = CompletableFuture.allOf(result.toArray(new CompletableFuture[0])).thenRunAsync(() -> Blaze3D.openPath(outputFolder), client);
            } catch (Exception e) {
                Veil.LOGGER.error("Failed to download textures", e);
                this.downloadFuture = null;
            }
        }
    }

    @Override
    public void renderMenuBar() {
        for (Map.Entry<Identifier, OpenTexture> entry : this.openTextures.entrySet()) {
            ImGui.menuItem(I18n.get("inspector.veil.texture.asset", entry.getKey().toString()), null, entry.getValue().visible);
        }
    }

    @Override
    public boolean isMenuBarEnabled() {
        return !this.openTextures.isEmpty();
    }

    @Override
    public void onHide() {
        super.onHide();
        this.textureStorage.values().forEach(TextureStorage::free);
        this.textureStorage.clear();
        this.textures = new Identifier[0];
        this.selectedTexture = 0;
    }

    private static @Nullable GpuTexture getTexture(AbstractTexture texture) {
        try {
            GpuTexture gpuTexture = texture.getTexture();
            return gpuTexture == null || gpuTexture.isClosed() ? null : gpuTexture;
        } catch (IllegalStateException e) {
            // Not uploaded yet
            return null;
        }
    }

    private void freeStorage(Identifier id) {
        TextureStorage storage = this.textureStorage.remove(id);
        if (storage != null) {
            storage.free();
        }
    }

    private void addImage(Identifier id, boolean flipX, boolean flipY) {
        AbstractTexture texture = getTextures().get(id);
        GpuTexture gpuTexture = texture != null ? getTexture(texture) : null;
        if (gpuTexture == null) {
            this.freeStorage(id);
            ImGui.textDisabled(NO_TEXTURE.getString());
            return;
        }

        int width = gpuTexture.getWidth(0);
        int height = gpuTexture.getHeight(0);
        int layers = gpuTexture.getDepthOrLayers();
        ImGui.textDisabled(width + "x" + height + (layers > 1 ? "x" + layers : "") + " " + gpuTexture.getFormat() + ", " + gpuTexture.getMipLevels() + " mip level(s)");

        float size = ImGui.getContentRegionAvailX();
        float u0 = flipX ? 1 : 0;
        float v0 = flipY ? 1 : 0;
        float u1 = flipX ? 0 : 1;
        float v1 = flipY ? 0 : 1;

        if ((gpuTexture.usage() & GpuTexture.USAGE_CUBEMAP_COMPATIBLE) != 0 && layers == 6) {
            if (!(this.textureStorage.get(id) instanceof CubemapStorage)) {
                this.freeStorage(id);
            }
            CubemapStorage cubemapStorage = (CubemapStorage) this.textureStorage.computeIfAbsent(id, unused -> new CubemapStorage());
            if (cubemapStorage.render(texture, (int) size, (int) (size / 2.0F))) {
                ImGuiMC.imageWithBg(cubemapStorage.getTexture(), size, size / 2.0F, u0, v0, u1, v1, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F);
            }
        } else if (layers > 1) {
            if (!(this.textureStorage.get(id) instanceof ArrayStorage)) {
                this.freeStorage(id);
            }
            ArrayStorage arrayStorage = (ArrayStorage) this.textureStorage.computeIfAbsent(id, unused -> new ArrayStorage());
            if (arrayStorage.render(texture, width, height, layers)) {
                for (int i = 0; i < layers; i++) {
                    ImGuiMC.imageWithBg(arrayStorage.getTexture(i), size, size * (float) height / (float) width, u0, v0, u1, v1, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F);
                }
            }
        } else {
            this.freeStorage(id);
            ImGuiMC.imageWithBg(VeilImGuiUtil.getTexture(texture), size, size * (float) height / (float) width, u0, v0, u1, v1, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private record OpenTexture(ImBoolean open, ImBoolean visible, ImBoolean flipX, ImBoolean flipY) {

        private OpenTexture(boolean flipX, boolean flipY) {
            this(new ImBoolean(), new ImBoolean(true), new ImBoolean(flipX), new ImBoolean(flipY));
        }
    }

    private sealed interface TextureStorage extends NativeResource {
    }

    private static AdvancedFbo createFbo(@Nullable AdvancedFbo fbo, int width, int height, String label) {
        if (fbo != null && fbo.getWidth() == width && fbo.getHeight() == height) {
            return fbo;
        }
        if (fbo != null) {
            fbo.free();
        }
        return AdvancedFbo.withSize(width, height)
                .addColorTextureBuffer()
                .setDebugLabel(label)
                .build(true);
    }

    /**
     * Renders a cubemap into an equirectangular 2D texture so ImGui can display it.
     */
    private static final class CubemapStorage implements TextureStorage {

        private AdvancedFbo fbo;

        public boolean render(AbstractTexture texture, int width, int height) {
            if (width <= 0 || height <= 0) {
                return false;
            }

            ShaderProgram shaderProgram = VeilRenderSystem.setShader(DEBUG_CUBEMAP_SHADER);
            if (shaderProgram == null) {
                this.free();
                return false;
            }

            this.fbo = createFbo(this.fbo, width, height, "Texture Inspector Cubemap");
            this.fbo.clear();
            shaderProgram.setTexture("DiffuseSampler0", texture);
            this.fbo.bindDraw(false);
            VeilRenderSystem.drawScreenQuad();
            AdvancedFbo.unbind();
            return true;
        }

        public ImGuiTextureProvider getTexture() {
            return VeilImGuiUtil.getTexture(this.fbo.getColorTextureAttachment(0));
        }

        @Override
        public void free() {
            if (this.fbo != null) {
                this.fbo.free();
                this.fbo = null;
            }
        }
    }

    /**
     * Renders every layer of an array texture into separate 2D textures so ImGui can display them.
     */
    private static final class ArrayStorage implements TextureStorage {

        private final List<AdvancedFbo> layers = new ArrayList<>();

        public boolean render(AbstractTexture texture, int width, int height, int layerCount) {
            ShaderProgram shaderProgram = VeilRenderSystem.setShader(DEBUG_ARRAY_SHADER);
            if (shaderProgram == null || layerCount == 0) {
                this.free();
                return false;
            }

            while (this.layers.size() > layerCount) {
                this.layers.removeLast().free();
            }
            for (int i = 0; i < layerCount; i++) {
                AdvancedFbo old = i < this.layers.size() ? this.layers.get(i) : null;
                AdvancedFbo fbo = createFbo(old, width, height, "Texture Inspector Array " + i);
                if (i < this.layers.size()) {
                    this.layers.set(i, fbo);
                } else {
                    this.layers.add(fbo);
                }
            }

            shaderProgram.setTexture("DiffuseSampler0", texture);
            ShaderUniform indexUniform = shaderProgram.getUniform("Index");
            for (int i = 0; i < layerCount; i++) {
                AdvancedFbo fbo = this.layers.get(i);
                fbo.clear();
                if (indexUniform != null) {
                    indexUniform.setInt(i);
                }
                fbo.bindDraw(false);
                VeilRenderSystem.drawScreenQuad();
            }
            AdvancedFbo.unbind();
            return true;
        }

        public ImGuiTextureProvider getTexture(int index) {
            return VeilImGuiUtil.getTexture(this.layers.get(index).getColorTextureAttachment(0));
        }

        @Override
        public void free() {
            this.layers.forEach(AdvancedFbo::free);
            this.layers.clear();
        }
    }
}
