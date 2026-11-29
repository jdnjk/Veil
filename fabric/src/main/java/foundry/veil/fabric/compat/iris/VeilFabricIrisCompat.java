package foundry.veil.fabric.compat.iris;

import foundry.veil.Veil;
import foundry.veil.api.compat.IrisCompat;
import foundry.veil.ext.iris.IrisRenderTargetExtension;
import foundry.veil.fabric.mixin.compat.iris.IrisRenderingPipelineAccessor;
import it.unimi.dsi.fastutil.objects.Object2IntArrayMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectMaps;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.targets.RenderTargets;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;

public class VeilFabricIrisCompat implements IrisCompat {

    @Override
    public Object2IntMap<Identifier> getLoadedShaders() {
        WorldRenderingPipeline pipeline = Iris.getPipelineManager().getPipelineNullable();
        if (!(pipeline instanceof IrisRenderingPipelineAccessor accessor)) {
            return Object2IntMaps.emptyMap();
        }
        var programs = accessor.getLoadedShaders();
        var shaders = new Object2IntArrayMap<Identifier>(programs.size());
        for (var program : programs) {
            String name = program.getDebugLabel().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_./-]", "_");
            shaders.put(Identifier.fromNamespaceAndPath("iris", name + "/" + program.getProgramId()), program.getProgramId());
        }
        return shaders;
    }

    @Override
    public Map<String, IrisRenderTargetExtension> getRenderTargets() {
        WorldRenderingPipeline pipeline = Iris.getPipelineManager().getPipelineNullable();
        if (pipeline instanceof IrisRenderingPipelineAccessor accessor) {
            RenderTargets renderTargets = accessor.getRenderTargets();
            Object2ObjectArrayMap<String, IrisRenderTargetExtension> extensions = new Object2ObjectArrayMap<>(renderTargets.getRenderTargetCount());
            for (int i = 0; i < renderTargets.getRenderTargetCount(); i++) {
                IrisRenderTargetExtension ext = (IrisRenderTargetExtension) renderTargets.get(i);
                if (ext != null) {
                    extensions.put(ext.veil$getName(), ext);
                }
            }
            return extensions;
        }
        return Object2ObjectMaps.emptyMap();
    }

    @Override
    public boolean areShadersLoaded() {
        return Iris.getCurrentPack().isPresent();
    }

    @Override
    public void recompile() {
        try {
            Iris.reload();
        } catch (IOException e) {
            Veil.LOGGER.error("Failed to reload Iris shaders", e);
        }
    }

    @Override
    public Class<?> getPipelineClass() {
        return WorldRenderingPipeline.class;
    }
}
