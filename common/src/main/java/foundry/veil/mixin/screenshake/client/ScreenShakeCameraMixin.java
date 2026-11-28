package foundry.veil.mixin.screenshake.client;

import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.impl.client.render.perspective.LevelPerspectiveCamera;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 26.3: the camera is no longer set up inside {@code GameRenderer#renderLevel}. The shake offset is applied to the
 * extracted camera render state instead, which is what the level renderer and the 3D HUD read from.
 */
@Mixin(Camera.class)
public class ScreenShakeCameraMixin {

    @Unique
    private final Vector3f veil$shakeOffset = new Vector3f();
    @Unique
    private final Quaternionf veil$shakeRotation = new Quaternionf();

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void veil$applyScreenShake(CameraRenderState cameraState, DeltaTracker deltaTracker, CallbackInfo ci) {
        if ((Object) this instanceof LevelPerspectiveCamera) {
            return;
        }

        Vector3f offset = this.veil$shakeOffset.set(VeilRenderSystem.renderer().getScreenShakeManager().getPosition(deltaTracker.getGameTimeDeltaPartialTick(false)));
        if (offset.lengthSquared() == 0) {
            return;
        }

        cameraState.pos = cameraState.pos.add(offset.x, offset.y, offset.z);
        cameraState.blockPos = BlockPos.containing(cameraState.pos);

        offset.mul(0.1F);
        cameraState.orientation.rotateXYZ(offset.x, offset.y, offset.z);
        cameraState.viewRotationMatrix.rotation(cameraState.orientation.conjugate(this.veil$shakeRotation));
    }
}
