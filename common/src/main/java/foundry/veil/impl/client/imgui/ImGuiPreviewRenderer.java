package foundry.veil.impl.client.imgui;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import foundry.veil.api.client.render.vertex.VertexArray;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.jetbrains.annotations.ApiStatus;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Matrix4fc;

/**
 * Helper for drawing 3D previews (models, shells, effects) into ImGui render areas.
 * Works with both vanilla and Veil render types on every backend.
 */
@ApiStatus.Internal
public final class ImGuiPreviewRenderer {

    private static ProjectionMatrixBuffer projectionBuffer;

    private ImGuiPreviewRenderer() {
    }

    /**
     * Creates a perspective projection matching the conventions of the active device (reversed Z like vanilla).
     */
    public static Matrix4f perspective(float fovRadians, float aspect, float zNear, float zFar) {
        boolean zZeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
        return new Matrix4f().setPerspective(fovRadians, aspect, zFar, zNear, zZeroToOne);
    }

    /**
     * Runs the specified action with the render system model view and projection matrices replaced.
     */
    public static void withMatrices(Matrix4fc modelView, Matrix4fc projection, Runnable action) {
        if (projectionBuffer == null) {
            projectionBuffer = new ProjectionMatrixBuffer("Veil ImGui Preview");
        }

        Matrix4fStack stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.set(modelView);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(new Matrix4f(projection)), ProjectionType.PERSPECTIVE);
        try {
            action.run();
        } finally {
            stack.popMatrix();
            RenderSystem.restoreProjectionMatrix();
        }
    }

    /**
     * Draws a mesh into the currently bound draw framebuffer using the specified matrices.
     */
    public static void draw(VertexArray mesh, RenderType renderType, Matrix4fc modelView, Matrix4fc projection) {
        withMatrices(modelView, projection, () -> mesh.drawInstancedWithRenderType(renderType, 1,
                program -> program.setDefaultUniforms(mesh.getDrawMode(), modelView, projection)));
    }

    public static void free() {
        if (projectionBuffer != null) {
            projectionBuffer.close();
            projectionBuffer = null;
        }
    }
}
