package foundry.veil.api.client.render.texture;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.NativeResource;

import java.util.OptionalDouble;

/**
 * Sampler objects allow shaders to sample from the same texture storage in
 * different ways depending on what samplers are bound.
 *
 * <p>In Minecraft 26.3 samplers are immutable GPU objects instead of GL state, so this class is a mutable filter
 * description that lazily builds (and rebuilds) the backing {@link GpuSampler}.</p>
 *
 * @author Ocelot
 */
public class SamplerObject implements NativeResource {

    private boolean blur;
    private boolean mipmap;
    private float anisotropy;
    private TextureFilter.Wrap wrapX;
    private TextureFilter.Wrap wrapY;

    private @Nullable GpuSampler sampler;

    private SamplerObject() {
        this.blur = false;
        this.mipmap = false;
        this.anisotropy = 1.0F;
        this.wrapX = TextureFilter.Wrap.CLAMP_TO_EDGE;
        this.wrapY = TextureFilter.Wrap.CLAMP_TO_EDGE;
    }

    /**
     * Creates a single new sampler object.
     *
     * @return A new sampler
     */
    public static SamplerObject create() {
        RenderSystem.assertOnRenderThread();
        return new SamplerObject();
    }

    /**
     * Creates an array of sampler objects.
     *
     * @param count The number of samplers to create
     * @return An array of new sampler objects
     */
    public static SamplerObject[] create(int count) {
        SamplerObject[] fill = new SamplerObject[count];
        create(fill);
        return fill;
    }

    /**
     * Replaces each element of the specified array with a new sampler object.
     *
     * @param fill The array to fill
     */
    public static void create(SamplerObject[] fill) {
        RenderSystem.assertOnRenderThread();
        for (int i = 0; i < fill.length; i++) {
            fill[i] = new SamplerObject();
        }
    }

    private void invalidate() {
        if (this.sampler != null) {
            this.sampler.close();
            this.sampler = null;
        }
    }

    /**
     * @return The immutable GPU sampler matching the current state of this object
     */
    public GpuSampler getSampler() {
        RenderSystem.assertOnRenderThread();
        if (this.sampler == null) {
            int maxAnisotropy = RenderSystem.getDevice().getDeviceInfo().limits().maxAnisotropy();
            int aniso = this.anisotropy > 1.0F ? Math.max(1, (int) Math.min(this.anisotropy, maxAnisotropy)) : 1;
            FilterMode filterMode = this.blur ? FilterMode.LINEAR : FilterMode.NEAREST;
            this.sampler = RenderSystem.getDevice().createSampler(
                    this.wrapX.toAddressMode(),
                    this.wrapY.toAddressMode(),
                    filterMode,
                    filterMode,
                    aniso,
                    this.mipmap ? OptionalDouble.empty() : OptionalDouble.of(0.0));
        }
        return this.sampler;
    }

    /**
     * Sets the texture filtering to match the specified state.
     *
     * @param filter The new texture filtering state to use
     */
    public void setFilter(TextureFilter filter) {
        this.blur = filter.blur();
        this.mipmap = filter.mipmap();
        this.anisotropy = filter.anisotropy();
        this.wrapX = filter.wrapX();
        this.wrapY = filter.wrapY();
        this.invalidate();
    }

    /**
     * Sets the minification and magnification filters to match the specified blur and mipmap states.
     *
     * @param blur   Whether to use linear or nearest neighbor filtering
     * @param mipmap Whether to interpolate between mipmap levels or not
     */
    public void setFilter(boolean blur, boolean mipmap) {
        this.blur = blur;
        this.mipmap = mipmap;
        this.invalidate();
    }

    /**
     * Sets the anisotropic filtering value.
     * Any value >1 is considered to be enabled.
     * Set to {@link Float#MAX_VALUE} to set to the platform maximum
     *
     * @param value The new anisotropic filtering value
     */
    public void setAnisotropy(float value) {
        this.anisotropy = value;
        this.invalidate();
    }

    /**
     * Sets the depth compare function for depth texture sampling.
     *
     * <p>RenderPearl samplers have no compare mode, so this is a no-op kept for API compatibility.</p>
     *
     * @param compareFunction The new function or <code>null</code> to disable
     */
    public void setCompareFunc(@Nullable TextureFilter.CompareFunction compareFunction) {
    }

    /**
     * Sets the X texture wrap function.
     *
     * @param wrap The new X wrap value
     */
    public void setWrapX(TextureFilter.Wrap wrap) {
        this.wrapX = wrap;
        this.invalidate();
    }

    /**
     * Sets the Y texture wrap function.
     *
     * @param wrap The new Y wrap value
     */
    public void setWrapY(TextureFilter.Wrap wrap) {
        this.wrapY = wrap;
        this.invalidate();
    }

    /**
     * Sets the Z texture wrap function.
     *
     * <p>RenderPearl has no R address mode. Kept for API compatibility.</p>
     *
     * @param wrap The new Z wrap value
     */
    public void setWrapZ(TextureFilter.Wrap wrap) {
    }

    /**
     * Sets the texture wrap function for all axes.
     *
     * @param wrapX The new X wrap value
     * @param wrapY The new Y wrap value
     * @param wrapZ The new Z wrap value
     */
    public void setWrap(TextureFilter.Wrap wrapX, TextureFilter.Wrap wrapY, TextureFilter.Wrap wrapZ) {
        this.wrapX = wrapX;
        this.wrapY = wrapY;
        this.invalidate();
    }

    /**
     * Sets the border color to use when the wrap mode is {@link TextureFilter.Wrap#CLAMP_TO_BORDER}.
     *
     * <p>RenderPearl has no border color state. Kept for API compatibility.</p>
     */
    public void setBorderColor(float red, float green, float blue, float alpha) {
    }

    /**
     * Sets the border color to use when the wrap mode is {@link TextureFilter.Wrap#CLAMP_TO_BORDER}.
     *
     * <p>RenderPearl has no border color state. Kept for API compatibility.</p>
     */
    public void setBorderColor(int red, int green, int blue, int alpha) {
    }

    /**
     * Sets the border color to use when the wrap mode is {@link TextureFilter.Wrap#CLAMP_TO_BORDER}.
     *
     * <p>RenderPearl has no border color state. Kept for API compatibility.</p>
     */
    public void setBorderColor(int color) {
    }

    /**
     * Sets the border color to use when the wrap mode is {@link TextureFilter.Wrap#CLAMP_TO_BORDER}.
     *
     * <p>RenderPearl has no border color state. Kept for API compatibility.</p>
     */
    public void setBorderColorI(int red, int green, int blue, int alpha) {
    }

    /**
     * Sets the border color to use when the wrap mode is {@link TextureFilter.Wrap#CLAMP_TO_BORDER}.
     *
     * <p>RenderPearl has no border color state. Kept for API compatibility.</p>
     */
    public void setBorderColorI(int color) {
    }

    /**
     * Sets the border color to use when the wrap mode is {@link TextureFilter.Wrap#CLAMP_TO_BORDER}.
     *
     * <p>RenderPearl has no border color state. Kept for API compatibility.</p>
     */
    public void setBorderColorUI(int red, int green, int blue, int alpha) {
    }

    /**
     * Sets the border color to use when the wrap mode is {@link TextureFilter.Wrap#CLAMP_TO_BORDER}.
     *
     * <p>RenderPearl has no border color state. Kept for API compatibility.</p>
     */
    public void setBorderColorUI(int color) {
    }

    /**
     * Allows filtering to work across faces of cubemaps.
     *
     * <p>This is backend state in 26.3. Kept for API compatibility.</p>
     *
     * @param seamless Whether to enable seamless cube maps
     */
    public void setCubeMapSeamless(boolean seamless) {
    }

    @Override
    public void free() {
        this.invalidate();
    }
}
