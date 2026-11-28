package foundry.veil.mixin.pipeline.client;

import com.mojang.blaze3d.platform.Lighting;
import foundry.veil.api.client.render.VeilRenderSystem;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 26.3 replaced {@code RenderSystem.setShaderLights(Vector3f, Vector3f)} with a lighting UBO. This keeps track of the
 * light directions written for each {@link Lighting.Entry} so {@link VeilRenderSystem#getLight0Direction()} and
 * {@link VeilRenderSystem#getLight1Direction()} still report the active lights.
 */
@Mixin(Lighting.class)
public class PipelineLightingMixin {

    @Unique
    private Vector3f[] veil$light0;
    @Unique
    private Vector3f[] veil$light1;

    @Unique
    private static Vector3f[] veil$createLights() {
        Vector3f[] lights = new Vector3f[Lighting.Entry.values().length];
        for (int i = 0; i < lights.length; i++) {
            lights[i] = new Vector3f();
        }
        return lights;
    }

    @Inject(method = "updateBuffer", at = @At("HEAD"))
    private void veil$captureLights(Lighting.Entry entry, Vector3fc light0, Vector3fc light1, CallbackInfo ci) {
        // Lighting calls updateBuffer from its constructor, before mixed-in field initializers run.
        if (this.veil$light0 == null) {
            this.veil$light0 = veil$createLights();
            this.veil$light1 = veil$createLights();
        }
        this.veil$light0[entry.ordinal()].set(light0);
        this.veil$light1[entry.ordinal()].set(light1);
    }

    @Inject(method = "setupFor", at = @At("HEAD"))
    private void veil$setupLights(Lighting.Entry entry, CallbackInfo ci) {
        VeilRenderSystem.setShaderLights(this.veil$light0[entry.ordinal()], this.veil$light1[entry.ordinal()]);
    }
}
