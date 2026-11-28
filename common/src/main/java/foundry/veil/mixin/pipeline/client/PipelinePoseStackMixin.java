package foundry.veil.mixin.pipeline.client;

import com.mojang.blaze3d.vertex.PoseStack;
import foundry.veil.api.client.render.MatrixStack;
import org.joml.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * 26.3: {@link PoseStack} already provides {@code translate(FFF)}, {@code rotate(Quaternionfc)},
 * {@code rotateAround(Quaternionfc, FFF)}, {@code isEmpty()} and {@code setIdentity()} with the same signatures as
 * {@link MatrixStack}, so those are inherited from vanilla instead of being redefined here.
 */
@Mixin(PoseStack.class)
public abstract class PipelinePoseStackMixin implements MatrixStack {

    @Unique
    private static final Matrix3f veil$IDENTITY_NORMAL = new Matrix3f();

    @Unique
    private final Quaternionf veil$castQuat = new Quaternionf();

    @Unique
    private PoseStack veil$self() {
        return (PoseStack) (Object) this;
    }

    @Override
    public void clear() {
        PoseStack self = this.veil$self();
        while (!self.isEmpty()) {
            self.popPose();
        }
        self.setIdentity();
    }

    @Override
    public void rotate(Quaterniondc rotation) {
        this.veil$self().rotate(this.veil$castQuat.set(rotation));
    }

    @Override
    public void rotate(float angle, float x, float y, float z) {
        this.veil$self().rotate(this.veil$castQuat.identity().rotateAxis(angle, x, y, z));
    }

    @Override
    public void rotateXYZ(float x, float y, float z) {
        this.veil$self().rotate(this.veil$castQuat.identity().rotateXYZ(x, y, z));
    }

    @Override
    public void rotateZYX(float z, float y, float x) {
        this.veil$self().rotate(this.veil$castQuat.identity().rotateZYX(z, y, x));
    }

    @Override
    public void rotateAround(Quaterniondc rotation, double x, double y, double z) {
        this.veil$self().rotateAround(this.veil$castQuat.set(rotation), (float) x, (float) y, (float) z);
    }

    @Override
    public void applyScale(float x, float y, float z) {
        this.veil$self().scale(x, y, z);
    }

    @Override
    public boolean isIdentity() {
        PoseStack.Pose pose = this.pose();
        return (pose.pose().properties() & Matrix4fc.PROPERTY_IDENTITY) != 0 && pose.normal().equals(veil$IDENTITY_NORMAL);
    }

    @Override
    public void matrixPush() {
        this.veil$self().pushPose();
    }

    @Override
    public void matrixPop() {
        this.veil$self().popPose();
    }

    @Override
    public PoseStack.Pose pose() {
        return this.veil$self().last();
    }

    @Override
    public PoseStack toPoseStack() {
        return this.veil$self();
    }
}
