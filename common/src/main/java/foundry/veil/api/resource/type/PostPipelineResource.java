package foundry.veil.api.resource.type;

import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.resource.VeilResourceAction;
import foundry.veil.api.resource.VeilResourceInfo;
import foundry.veil.api.resource.VeilResourceManager;
import foundry.veil.api.util.CompositeReloadListener;
import foundry.veil.impl.resource.action.TextEditAction;
import imgui.extension.texteditor.TextEditorLanguage;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.ApiStatus;

import java.io.IOException;
import java.util.List;

@ApiStatus.Internal
public record PostPipelineResource(VeilResourceInfo resourceInfo) implements VeilTextResource<PostPipelineResource> {

    @Override
    public List<VeilResourceAction<PostPipelineResource>> getActions() {
        return List.of(new TextEditAction<>());
    }

    @Override
    public boolean canHotReload() {
        return true;
    }

    @Override
    public void hotReload(VeilResourceManager resourceManager) throws IOException {
        CompositeReloadListener.reloadStandalone(VeilRenderSystem.renderer().getPostProcessingManager(), resourceManager.resources(this.resourceInfo), Util.backgroundExecutor(), Minecraft.getInstance());
    }

    @Override
    public int getIconCode() {
        return 0xED0F;
    }

    @Override
    public TextEditorLanguage languageDefinition() {
        return TextEditorLanguage.Json();
    }
}
