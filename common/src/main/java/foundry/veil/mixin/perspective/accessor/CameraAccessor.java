package foundry.veil.mixin.perspective.accessor;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Camera.class)
public interface CameraAccessor {

    @Accessor("cullFrustum")
    void veil$setCullFrustum(Frustum frustum);

    @Accessor("initialized")
    void veil$setInitialized(boolean initialized);

    @Accessor("depthFar")
    void veil$setDepthFar(float depthFar);

    @Accessor("projection")
    Projection veil$getProjection();

    @Accessor("forwards")
    Vector3f veil$getForwards();

    @Accessor("up")
    Vector3f veil$getUp();

    @Accessor("left")
    Vector3f veil$getLeft();
}
