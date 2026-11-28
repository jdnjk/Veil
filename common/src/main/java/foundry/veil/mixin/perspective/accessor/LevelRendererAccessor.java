package foundry.veil.mixin.perspective.accessor;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LevelRenderer.class)
public interface LevelRendererAccessor {

    @Accessor("levelRenderState")
    LevelRenderState veil$getLevelRenderState();

    @Mutable
    @Accessor("levelRenderState")
    void veil$setLevelRenderState(LevelRenderState levelRenderState);

    @Accessor("currentFrameRendersEntityOutline")
    boolean veil$getCurrentFrameRendersEntityOutline();

    @Accessor("currentFrameRendersEntityOutline")
    void veil$setCurrentFrameRendersEntityOutline(boolean renders);

    @Mutable
    @Accessor("visibleSections")
    void veil$setVisibleSections(ObjectArrayList<SectionRenderDispatcher.RenderSection> sections);
}
