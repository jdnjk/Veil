package foundry.veil.api.compat;

import foundry.veil.Veil;
import foundry.veil.ext.iris.IrisRenderTargetExtension;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.ServiceLoader;

/**
 * Veil iris compat implementation.
 *
 * @author Ocelot
 */
public interface IrisCompat {

    /**
     * Retrieves the compat instance. This will be <code>null</code> if iris is not installed.
     */
    @Nullable
    IrisCompat INSTANCE = Veil.platform().isModLoaded("iris") ? ServiceLoader.load(IrisCompat.class).findFirst().orElse(null) : null;

    /**
     * @return Whether Iris is loaded
     */
    static boolean isLoaded() {
        return INSTANCE != null;
    }

    /**
     * <p>Minecraft 26.3 removed {@code ShaderInstance}, so shaders are now reported the same way as
     * {@link SodiumCompat#getLoadedShaders()}: a shader name mapped to its native OpenGL program id.</p>
     *
     * <p>Iris only runs on the OpenGL backend. Implementations should return an empty map when the program ids
     * cannot be resolved.</p>
     *
     * @return A map of all shader programs loaded by Iris to their OpenGL program id
     */
    Object2IntMap<Identifier> getLoadedShaders();

    /**
     * @return A mapping of all iris GBuffers by name
     */
    Map<String, IrisRenderTargetExtension> getRenderTargets();

    /**
     * @return Whether shaders are currently being used
     */
    boolean areShadersLoaded();

    /**
     * Recompiles iris shaders from source.
     */
    @ApiStatus.Experimental
    void recompile();

    /**
     * @return The pipeline interface class
     */
    Class<?> getPipelineClass();
}
