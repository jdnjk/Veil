package foundry.veil.mixin.pipeline.client;

import foundry.veil.Veil;
import foundry.veil.api.client.render.VeilRenderSystem;
import net.minecraft.client.gui.components.debug.DebugEntrySystemSpecs;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * 26.3 replaced {@code DebugScreenOverlay#getSystemInformation} with debug screen entries. Veil renderer info is
 * appended as its own group after the system specs.
 */
@Mixin(DebugEntrySystemSpecs.class)
public class PipelineDebugEntrySystemSpecsMixin {

    @Unique
    private static final Identifier VEIL$GROUP = Veil.veilPath("renderer");

    @Inject(method = "display", at = @At("TAIL"))
    public void veil$addRendererInfo(DebugScreenDisplayer displayer, @Nullable Level serverOrClientLevel, @Nullable LevelChunk clientChunk, @Nullable LevelChunk serverChunk, CallbackInfo ci) {
        if (Veil.platform().hasErrors()) {
            return;
        }

        List<String> lines = new ArrayList<>();
        VeilRenderSystem.renderer().addDebugInfo(lines::add);
        if (!lines.isEmpty()) {
            displayer.addToGroup(VEIL$GROUP, lines);
        }
    }
}
