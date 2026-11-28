package foundry.veil.mixin.pipeline.client;

import foundry.veil.api.client.render.texture.SimpleArrayTexture;
import foundry.veil.api.client.render.texture.SimpleCubemapTexture;
import foundry.veil.api.client.render.texture.TextureTypeMetadataSection;
import foundry.veil.api.client.render.texture.VeilPreloadedTexture;
import foundry.veil.ext.TextureManagerExtension;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.IOException;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Mixin(TextureManager.class)
public abstract class PipelineTextureManagerMixin implements TextureManagerExtension {

    @Shadow
    @Final
    private Map<Identifier, AbstractTexture> byPath;

    @Shadow
    @Final
    private ResourceManager resourceManager;

    @Shadow
    public abstract void register(Identifier path, AbstractTexture texture);

    @Shadow
    public abstract void registerAndLoad(Identifier textureId, ReloadableTexture texture);

    // 26.3: getTexture creates a SimpleTexture and returns that local, so the replacement must happen before it
    @Inject(method = "getTexture(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/texture/AbstractTexture;", at = @At("HEAD"), cancellable = true)
    public void veil$createTypedTexture(Identifier path, CallbackInfoReturnable<AbstractTexture> cir) {
        if (this.byPath.containsKey(path)) {
            return;
        }

        ReloadableTexture texture = this.veil$createTexture(path);
        if (texture != null) {
            this.registerAndLoad(path, texture);
            cir.setReturnValue(texture);
        }
    }

    @Unique
    private @Nullable ReloadableTexture veil$createTexture(Identifier path) {
        Optional<Resource> optionalResource = this.resourceManager.getResource(path);
        if (optionalResource.isPresent()) {
            try {
                Optional<TextureTypeMetadataSection> section = optionalResource.get().metadata().getSection(TextureTypeMetadataSection.SERIALIZER);
                if (section.isPresent()) {
                    return switch (section.get().type()) {
                        case TEXTURE_2D -> null;
                        case TEXTURE_2D_ARRAY -> new SimpleArrayTexture(path);
                        case TEXTURE_CUBE_MAP -> new SimpleCubemapTexture(path);
                    };
                }
            } catch (IOException ignored) {
            }
        }
        return null;
    }

    @Override
    public <T extends AbstractTexture & VeilPreloadedTexture> CompletableFuture<?> veil$registerPreloadedTexture(Identifier path, T texture, Executor executor) {
        if (!this.byPath.containsKey(path)) {
            this.byPath.put(path, texture);
            // RenderSystem.recordRenderCall is gone; the client executor runs on the render thread
            return texture.preload(this.resourceManager, executor).thenRunAsync(() -> this.register(path, texture), Minecraft.getInstance());
        } else {
            return CompletableFuture.completedFuture(null);
        }
    }

    @Override
    public Map<Identifier, AbstractTexture> veil$getTextures() {
        return Collections.unmodifiableMap(this.byPath);
    }
}
