package foundry.veil.api.flare.data.model;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import foundry.veil.api.client.render.vertex.VeilVertexFormat;
import foundry.veil.api.client.render.vertex.VertexArray;
import foundry.veil.api.flare.model.BakedShell;

import java.util.ArrayList;
import java.util.List;

/**
 * @since 2.5.0
 */
public class SimpleBakedShell implements BakedShell {

    protected final List<FlareBakedQuad> faces;
    private VertexArray vertexArray;

    public SimpleBakedShell(List<FlareBakedQuad> faces) {
        this.faces = List.copyOf(faces);
    }

    @Override
    public List<FlareBakedQuad> getQuads() {
        return this.faces;
    }

    @Override
    public VertexArray getVertexArray() {
        if (this.vertexArray == null) {
            VertexArray mesh = VertexArray.create();
            try {
                if (!this.faces.isEmpty()) {
                    var format = VeilVertexFormat.FLARE_SHELL;
                    int size = Math.multiplyExact(this.faces.size(), 4 * format.getVertexSize());
                    try (var storage = ByteBufferBuilder.exactlySized(size)) {
                        var builder = new BufferBuilder(storage, PrimitiveTopology.QUADS, format);
                        for (FlareBakedQuad quad : this.faces) quad.putBakedQuadInto(builder);
                        mesh.upload(builder.buildOrThrow(), VertexArray.DrawUsage.STATIC);
                    }
                }
                this.vertexArray = mesh;
            } catch (RuntimeException | Error e) {
                mesh.free();
                throw e;
            }
        }
        return this.vertexArray;
    }

    public static Builder builder() {
        return new Builder();
    }

    @Override
    public void free() {
        if (this.vertexArray != null) {
            this.vertexArray.free();
            this.vertexArray = null;
        }
    }

    public static class Builder {

        protected final List<FlareBakedQuad> faces = new ArrayList<>();

        public Builder addFace(FlareBakedQuad face) {
            this.faces.add(face);
            return this;
        }

        public SimpleBakedShell build() {
            return new SimpleBakedShell(this.faces);
        }
    }
}
