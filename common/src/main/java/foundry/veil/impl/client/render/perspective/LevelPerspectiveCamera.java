package foundry.veil.impl.client.render.perspective;

import foundry.veil.mixin.perspective.accessor.CameraAccessor;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.ApiStatus;
import org.joml.Quaternionfc;
import org.joml.Vector3dc;
import org.joml.Vector3f;

@ApiStatus.Internal
public class LevelPerspectiveCamera extends Camera {

    private static final Vector3f EULER_ANGLES = new Vector3f();

    public void setup(Vector3dc position, Entity cameraEntity, ClientLevel level, Quaternionfc orientation,
                      float farPlane, float fov, int width, int height) {
        this.setLevel(level);
        this.setEntity(cameraEntity);
        this.setPosition(position.x(), position.y(), position.z());
        orientation.getEulerAnglesYXZ(EULER_ANGLES);
        super.setRotation(180.0F - (float) Math.toDegrees(EULER_ANGLES.y), -(float) Math.toDegrees(EULER_ANGLES.x));
        this.rotation().set(orientation);
        CameraAccessor access = (CameraAccessor) this;
        access.veil$getForwards().set(0.0F, 0.0F, -1.0F).rotate(orientation);
        access.veil$getUp().set(0.0F, 1.0F, 0.0F).rotate(orientation);
        access.veil$getLeft().set(-1.0F, 0.0F, 0.0F).rotate(orientation);
        access.veil$setInitialized(true);
        access.veil$setDepthFar(farPlane);
        access.veil$getProjection().setupPerspective(PROJECTION_Z_NEAR, farPlane, fov > 0 ? fov : BASE_HUD_FOV, width, height);
        this.attributeProbe().tick(level, this.position());
    }

    public void setFrustum(Frustum frustum) {
        ((CameraAccessor) this).veil$setCullFrustum(frustum);
    }

    // Force-render the local player
    @Override
    public boolean isDetached() {
        return true;
    }
}
