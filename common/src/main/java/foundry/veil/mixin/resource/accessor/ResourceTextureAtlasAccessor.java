package foundry.veil.mixin.resource.accessor;

import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TextureAtlas.class)
public interface ResourceTextureAtlasAccessor {

    // 26.3: renamed from mipLevel
    @Accessor("maxMipLevel")
    int getMipLevel();
}
