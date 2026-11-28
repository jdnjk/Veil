package foundry.veil.api.client.render.ext;

import com.mojang.renderpearl.backend.opengl.GlStateManager;
import foundry.veil.Veil;
import foundry.veil.api.client.render.GpuVendor;
import foundry.veil.api.client.render.VeilRenderSystem;
import org.lwjgl.opengl.ARBMultiBind;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;

import java.nio.IntBuffer;

import static org.lwjgl.opengl.ARBMultiBind.glBindSamplers;
import static org.lwjgl.opengl.ARBMultiBind.glBindTextures;
import static org.lwjgl.opengl.GL11C.*;
import static org.lwjgl.opengl.GL13C.GL_ACTIVE_TEXTURE;
import static org.lwjgl.opengl.GL13C.GL_TEXTURE0;
import static org.lwjgl.opengl.GL33C.glBindSampler;

/**
 * Provides access to {@link ARBMultiBind} functionality for all platforms.
 *
 * <p>This operates on raw OpenGL object ids and is only meaningful on the OpenGL backend. On any other backend
 * {@link #get()} returns {@link #UNSUPPORTED}, which does nothing. Texture units below the size of the
 * {@link GlStateManager} texture cache are always bound through {@link GlStateManager} so its cache stays valid.</p>
 *
 * @author Ocelot
 */
public enum VeilMultiBind {
    LEGACY {
        @Override
        public void bindTextures(int first, IntBuffer targets, IntBuffer textures) {
            int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
            for (int i = 0; i < textures.limit(); i++) {
                bindTexture(first + i, targets.get(i), textures.get(i));
            }
            GlStateManager._activeTexture(activeTexture);
        }

        @Override
        public void bindTextures(int first, int[] targets, int[] textures) {
            int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
            for (int i = 0; i < textures.length; i++) {
                bindTexture(first + i, targets[i], textures[i]);
            }
            GlStateManager._activeTexture(activeTexture);
        }

        @Override
        public void bindSamplers(int first, IntBuffer samplers) {
            for (int i = 0; i < samplers.limit(); i++) {
                glBindSampler(first + i, samplers.get(i));
            }
        }

        @Override
        public void bindSamplers(int first, int... samplers) {
            for (int i = 0; i < samplers.length; i++) {
                glBindSampler(first + i, samplers[i]);
            }
        }
    },
    SUPPORTED {
        @Override
        public void bindTextures(int first, IntBuffer targets, IntBuffer textures) {
            int count = textures.limit();
            int cached = Math.max(0, Math.min(CACHED_TEXTURE_UNITS - first, count));
            if (cached > 0) {
                int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
                for (int i = 0; i < cached; i++) {
                    bindTexture(first + i, targets.get(i), textures.get(i));
                }
                GlStateManager._activeTexture(activeTexture);
            }
            if (cached < count) {
                IntBuffer remaining = textures.slice(cached, count - cached);
                glBindTextures(first + cached, remaining);
            }
        }

        @Override
        public void bindTextures(int first, int[] targets, int[] textures) {
            int count = textures.length;
            int cached = Math.max(0, Math.min(CACHED_TEXTURE_UNITS - first, count));
            if (cached > 0) {
                int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
                for (int i = 0; i < cached; i++) {
                    bindTexture(first + i, targets[i], textures[i]);
                }
                GlStateManager._activeTexture(activeTexture);
            }
            if (cached < count) {
                int[] remaining = new int[count - cached];
                System.arraycopy(textures, cached, remaining, 0, remaining.length);
                glBindTextures(first + cached, remaining);
            }
        }

        @Override
        public void bindSamplers(int first, IntBuffer samplers) {
            glBindSamplers(first, samplers);
        }

        @Override
        public void bindSamplers(int first, int... samplers) {
            glBindSamplers(first, samplers);
        }
    },
    /**
     * Used on non-OpenGL backends where raw texture ids do not exist. Every call is a no-op.
     *
     * @since 26.3
     */
    UNSUPPORTED {
        @Override
        public void bindTextures(int first, IntBuffer targets, IntBuffer textures) {
        }

        @Override
        public void bindTextures(int first, int[] targets, int[] textures) {
        }

        @Override
        public void bindSamplers(int first, IntBuffer samplers) {
        }

        @Override
        public void bindSamplers(int first, int... samplers) {
        }
    };

    /**
     * The number of texture units tracked by {@link GlStateManager}.
     */
    private static final int CACHED_TEXTURE_UNITS = 12;

    private static VeilMultiBind multiBind;

    private static void bindTexture(int unit, int target, int texture) {
        GlStateManager._activeTexture(GL_TEXTURE0 + unit);
        if (target == GL_TEXTURE_2D && unit < CACHED_TEXTURE_UNITS) {
            GlStateManager._bindTexture(texture);
        } else {
            glBindTexture(target, texture);
        }
    }

    /**
     * Binds the specified texture ids to sequential texture units and invalidates the GLStateManager.
     *
     * @param first    The first unit to bind to
     * @param targets  The texture targets
     * @param textures The textures to bind
     * @since 3.6.0
     */
    public abstract void bindTextures(int first, IntBuffer targets, IntBuffer textures);

    /**
     * Binds the specified texture ids to sequential texture units and invalidates the GLStateManager.
     *
     * @param first    The first unit to bind to
     * @param targets  The texture targets
     * @param textures The textures to bind
     * @since 3.6.0
     */
    public abstract void bindTextures(int first, int[] targets, int[] textures);

    /**
     * Binds the specified sampler ids to sequential texture units and invalidates the GLStateManager.
     *
     * @param first    The first unit to bind to
     * @param samplers The samplers to bind
     */
    public abstract void bindSamplers(int first, IntBuffer samplers);

    /**
     * Binds the specified sampler ids to sequential texture units and invalidates the GLStateManager.
     *
     * @param first    The first unit to bind to
     * @param samplers The samplers to bind
     */
    public abstract void bindSamplers(int first, int... samplers);

    /**
     * @return The best implementation of multi-bind for this platform
     */
    public static VeilMultiBind get() {
        if (multiBind == null) {
            if (!VeilRenderSystem.isOpenGl()) {
                multiBind = UNSUPPORTED;
                Veil.LOGGER.info("Multi-Bind unavailable on non-OpenGL backend");
                return multiBind;
            }

            GLCapabilities caps = GL.getCapabilities();
            // TODO for some reason multi-bind doesn't work on some intel machines
            // It's not *that* big of a performance boost, so just disable on Intel
            if (VeilRenderSystem.gpuVendor() != GpuVendor.INTEL && (caps.OpenGL44 || caps.GL_ARB_multi_bind)) {
                multiBind = SUPPORTED;
                Veil.LOGGER.info("Multi-Bind supported, using core");
            } else {
                multiBind = LEGACY;
                Veil.LOGGER.info("Multi-Bind unsupported, using legacy");
            }
        }
        return multiBind;
    }
}
