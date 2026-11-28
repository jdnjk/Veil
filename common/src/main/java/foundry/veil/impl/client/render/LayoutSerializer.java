package foundry.veil.impl.client.render;

import foundry.veil.api.client.render.VeilShaderBufferLayout;
import foundry.veil.api.client.render.shader.block.ShaderBlock;
import foundry.veil.api.client.render.shader.uniform.ShaderUniform;
import foundry.veil.api.client.render.shader.uniform.VeilUniformSource;
import foundry.veil.impl.client.render.shader.block.LayoutShaderBlockImpl;
import io.github.ocelot.glslprocessor.api.grammar.GlslStructField;
import io.github.ocelot.glslprocessor.api.visitor.GlslNodeStringWriter;
import org.jetbrains.annotations.ApiStatus;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/** Serializes the declared members of a std140 block without reflecting a backend shader object. */
@ApiStatus.Internal
public record LayoutSerializer<T>(List<Field<T>> fields) implements BiConsumer<T, ByteBuffer> {

    public static <T> LayoutShaderBlockImpl<T> create(VeilShaderBufferLayout<T> layout) {
        List<Field<T>> fields = new ArrayList<>();
        int end = 0;
        int alignment = 16;
        for (GlslStructField field : layout.structSpecifier().getFields()) {
            GlslNodeStringWriter writer = new GlslNodeStringWriter(true);
            writer.visitTypeSpecifier(field.getType().getSpecifier());
            ShaderUniform.Type type = new VeilUniformSource.UniformDef(field.getName(), writer.toString().strip(), 1, 0, false).type();
            if (type == null || type == ShaderUniform.Type.SAMPLER) {
                throw new IllegalArgumentException("Unsupported std140 member " + layout.name() + "." + field.getName() + ": " + writer);
            }
            int offset = Math.ceilDiv(end, type.std140Alignment()) * type.std140Alignment();
            fields.add(new Field<>(offset, type, layout.fields().get(field.getName())));
            end = offset + type.std140Size();
            alignment = Math.max(alignment, type.std140Alignment());
        }
        int size = Math.ceilDiv(end, alignment) * alignment;
        return new LayoutShaderBlockImpl<>(ShaderBlock.BufferBinding.UNIFORM, size, new LayoutSerializer<>(List.copyOf(fields)));
    }

    @Override
    public void accept(T value, ByteBuffer buffer) {
        for (Field<T> field : this.fields) {
            ShaderUniform.Type type = field.type();
            if (type.getBytes() == type.std140Size()) {
                field.serializer().write(value, field.offset(), buffer);
            } else {
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    ByteBuffer packed = stack.malloc(type.getBytes());
                    field.serializer().write(value, 0, packed);
                    type.writeTo(buffer, field.offset(), packed);
                }
            }
        }
    }

    public record Field<T>(int offset, ShaderUniform.Type type, VeilShaderBufferLayout.FieldSerializer<T> serializer) {}
}
