package foundry.veil.api.client.render.shader.program;

import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.BlendOp;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import foundry.veil.api.util.EnumCodec;

import static org.lwjgl.opengl.GL14C.*;

/**
 * <p>Specifies the blend mode for a {@link ShaderProgram}.</p>
 *
 * <p>Minecraft 26.3 stores blending in the immutable render pipeline, so a blend mode is no longer applied to the
 * render system. Use {@link #toBlendFunction()} to build the pipeline state instead.</p>
 *
 * @param colorEquation  The color component equation. The default is {@link BlendEquation#ADD}
 * @param alphaEquation  The alpha component equation. The default is {@link BlendEquation#ADD}
 * @param srcColorFactor The source color factor. The default is {@link BlendFactor#ONE}
 * @param dstColorFactor The destination color factor. The default is {@link BlendFactor#ONE}
 * @param srcAlphaFactor The source alpha factor. The default is {@link BlendFactor#ONE}
 * @param dstAlphaFactor The destination alpha factor. The default is {@link BlendFactor#ONE}
 * @author Ocelot
 */
public record ShaderBlendMode(
        BlendEquation colorEquation,
        BlendEquation alphaEquation,
        BlendFactor srcColorFactor,
        BlendFactor dstColorFactor,
        BlendFactor srcAlphaFactor,
        BlendFactor dstAlphaFactor
) {

    public static final Codec<BlendFactor> SOURCE_FACTOR_CODEC = EnumCodec
            .<BlendFactor>builder("Source Factor")
            .values(BlendFactor.class)
            .build();
    public static final Codec<BlendFactor> DESTINATION_FACTOR_CODEC = EnumCodec
            .<BlendFactor>builder("Destination Factor")
            .values(BlendFactor.class)
            .build();

    public static final Codec<ShaderBlendMode> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BlendEquation.CODEC.optionalFieldOf("func", BlendEquation.ADD).forGetter(ShaderBlendMode::colorEquation),
            BlendEquation.CODEC.optionalFieldOf("alphafunc", BlendEquation.ADD).forGetter(ShaderBlendMode::alphaEquation),
            SOURCE_FACTOR_CODEC.optionalFieldOf("srcrgb", BlendFactor.ONE).forGetter(ShaderBlendMode::srcColorFactor),
            DESTINATION_FACTOR_CODEC.optionalFieldOf("dstrgb", BlendFactor.ZERO).forGetter(ShaderBlendMode::dstColorFactor),
            SOURCE_FACTOR_CODEC.optionalFieldOf("srcalpha", BlendFactor.ONE).forGetter(ShaderBlendMode::srcAlphaFactor),
            DESTINATION_FACTOR_CODEC.optionalFieldOf("dstalpha", BlendFactor.ZERO).forGetter(ShaderBlendMode::dstAlphaFactor)
    ).apply(instance, ShaderBlendMode::new));

    /**
     * Builds the pipeline blend state for this blend mode.
     *
     * @return The equivalent blend function
     */
    public BlendFunction toBlendFunction() {
        return new BlendFunction(this.srcColorFactor, this.dstColorFactor, this.colorEquation.toBlendOp(), this.srcAlphaFactor, this.dstAlphaFactor, this.alphaEquation.toBlendOp());
    }

    /**
     * @deprecated Blending is part of the render pipeline in Minecraft 26.3, use {@link #toBlendFunction()}
     */
    @Deprecated
    public void apply() {
        throw new UnsupportedOperationException("Blending is pipeline state; use toBlendFunction()");
    }

    /**
     * @return Whether the blend equations have been changed from {@link BlendEquation#ADD}
     */
    public boolean hasEquation() {
        return this.colorEquation != BlendEquation.ADD || this.alphaEquation != BlendEquation.ADD;
    }

    /**
     * Possible OpenGL blend equations.
     *
     * @author Ocelot
     */
    public enum BlendEquation {
        ADD(GL_FUNC_ADD, BlendOp.ADD),
        SUBTRACT(GL_FUNC_SUBTRACT, BlendOp.SUBTRACT),
        REVERSE_SUBTRACT(GL_FUNC_REVERSE_SUBTRACT, BlendOp.REVERSE_SUBTRACT),
        MIN(GL_MIN, BlendOp.MIN),
        MAX(GL_MAX, BlendOp.MAX);

        public static final Codec<BlendEquation> CODEC = EnumCodec
                .<BlendEquation>builder("Blend Equation")
                .values(BlendEquation.class)
                .build();

        private final int glType;
        private final BlendOp blendOp;

        BlendEquation(int glType, BlendOp blendOp) {
            this.glType = glType;
            this.blendOp = blendOp;
        }

        /**
         * @return The OpenGL enum
         */
        public int getGlType() {
            return this.glType;
        }

        /**
         * @return The equivalent pipeline blend operation
         */
        public BlendOp toBlendOp() {
            return this.blendOp;
        }
    }
}
