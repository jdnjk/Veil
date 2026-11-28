package foundry.veil.impl.resource;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import foundry.veil.api.resource.VeilResource;
import foundry.veil.impl.resource.tree.VeilResourceFolder;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.NativeResource;

@ApiStatus.Internal
public class VeilPackResources implements NativeResource {

    private final String name;
    private final VeilResourceFolder root;
    private @Nullable DynamicTexture texture;

    public VeilPackResources(String name) {
        this.name = name;
        this.root = new VeilResourceFolder(name);
    }

    public void add(@Nullable PackType packType, Identifier loc, VeilResource<?> resource) {
        if (packType != null) {
            this.root.addResource(packType.getDirectory() + "/" + loc.getNamespace() + "/" + loc.getPath(), resource);
        } else {
            this.root.addResource(loc.getPath(), resource);
        }
    }

    public @Nullable VeilResource<?> getVeilResource(String namespace, String path) {
        VeilResourceFolder rootFolder = this.root.getFolder(namespace);
        if (rootFolder != null) {
            VeilResource<?> resource = rootFolder.getResource(path);
            if (resource != null) {
                return resource;
            }
        }

        for (PackType value : PackType.values()) {
            VeilResourceFolder packFolder = this.root.getFolder(value.getDirectory());
            if (packFolder == null) {
                continue;
            }

            VeilResourceFolder namespaceFolder = packFolder.getFolder(namespace);
            if (namespaceFolder != null) {
                VeilResource<?> rootResource = namespaceFolder.getResource(path);
                if (rootResource != null) {
                    return rootResource;
                }
            }
        }

        return null;
    }

    public void loadIcon(NativeImage image, boolean blur) {
        RenderSystem.assertOnRenderThread();
        this.free();

        // The caller owns the image, so copy it into a texture-owned image
        DynamicTexture texture = new DynamicTexture(() -> "Veil Pack Icon " + this.name, image.getWidth(), image.getHeight(), false) {
            {
                this.sampler = RenderSystem.getSamplerCache().getClampToEdge(blur ? FilterMode.LINEAR : FilterMode.NEAREST);
            }
        };
        texture.getPixels().copyFrom(image);
        texture.upload();
        this.texture = texture;
    }

    public String getName() {
        return this.name;
    }

    public VeilResourceFolder getRoot() {
        return this.root;
    }

    /**
     * @return The pack icon texture or <code>null</code> if the pack has no icon
     */
    public @Nullable DynamicTexture getTexture() {
        return this.texture;
    }

    @Override
    public void free() {
        if (this.texture != null) {
            this.texture.close();
            this.texture = null;
        }
    }
}
