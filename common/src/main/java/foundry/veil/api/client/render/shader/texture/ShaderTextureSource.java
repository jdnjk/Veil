package foundry.veil.api.client.render.shader.texture;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.datafixers.util.Either;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.VeilRenderer;
import foundry.veil.api.client.render.dynamicbuffer.DynamicBufferType;
import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import foundry.veil.api.client.render.texture.TextureFilter;
import foundry.veil.api.util.EnumCodec;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/** A texture resource or framebuffer attachment to sample on a render pass. */
public sealed interface ShaderTextureSource permits LocationSource, FramebufferSource {

    Codec<ShaderTextureSource> CODEC = Codec.either(Identifier.CODEC,
                    Type.CODEC.<ShaderTextureSource>dispatch(ShaderTextureSource::type, Type::codec))
            .xmap(either -> either.map(name -> new LocationSource(name, null), right -> right),
                    source -> source instanceof LocationSource loc && loc.filter() == null ? Either.left(loc.location()) : Either.right(source));

    Context GLOBAL_CONTEXT = name -> VeilRenderSystem.renderer().getFramebufferManager().getFramebuffer(name);

    @Nullable GpuTextureView getTextureView(Context context);

    /** The source's borrowed sampler, without a filter override. */
    @Nullable GpuSampler getSampler(Context context);

    @Nullable TextureFilter filter();

    Type type();

    /** Resolves live views after texture reloads and FBO resizes. Only the filter override is owned. */
    final class Binding implements AutoCloseable {
        private final ShaderTextureSource source;
        private @Nullable GpuSampler override;

        public Binding(ShaderTextureSource source) {
            this.source = source;
        }

        public @Nullable GpuTextureView getTextureView(Context context) {
            return this.source.getTextureView(context);
        }

        public @Nullable GpuSampler getSampler(Context context) {
            TextureFilter filter = this.source.filter();
            if (filter == null) return this.source.getSampler(context);
            if (this.override == null) this.override = filter.createSampler();
            return this.override;
        }

        @Override
        public void close() {
            if (this.override != null) {
                this.override.close();
                this.override = null;
            }
        }
    }

    enum Type {
        LOCATION(LocationSource.CODEC),
        FRAMEBUFFER(FramebufferSource.CODEC);

        private final MapCodec<? extends ShaderTextureSource> codec;
        public static final Codec<Type> CODEC = EnumCodec.<Type>builder("texture type").values(Type.class).build();

        Type(MapCodec<? extends ShaderTextureSource> codec) {
            this.codec = codec;
        }

        public MapCodec<? extends ShaderTextureSource> codec() {
            return this.codec;
        }
    }

    @FunctionalInterface
    interface Context {
        Map<Identifier, DynamicBufferType> DYNAMIC_TEXTURES = Map.of(
                VeilRenderer.ALBEDO_BUFFER_TEXTURE, DynamicBufferType.ALBEDO,
                VeilRenderer.NORMAL_BUFFER_TEXTURE, DynamicBufferType.NORMAL,
                VeilRenderer.LIGHT_UV_BUFFER_TEXTURE, DynamicBufferType.LIGHT_UV,
                VeilRenderer.LIGHT_COLOR_BUFFER_TEXTURE, DynamicBufferType.LIGHT_COLOR,
                VeilRenderer.DEBUG_BUFFER_TEXTURE, DynamicBufferType.DEBUG);

        @Nullable AdvancedFbo getFramebuffer(Identifier name);

        default @Nullable GpuTextureView getTexture(Identifier name) {
            DynamicBufferType dynamic = DYNAMIC_TEXTURES.get(name);
            return dynamic == null ? Minecraft.getInstance().getTextureManager().getTexture(name).getTextureView()
                    : VeilRenderSystem.renderer().getDynamicBufferManger().getBufferTexture(dynamic);
        }

        default GpuSampler getSampler(Identifier name) {
            return DYNAMIC_TEXTURES.containsKey(name) ? RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST)
                    : Minecraft.getInstance().getTextureManager().getTexture(name).getSampler();
        }
    }
}
