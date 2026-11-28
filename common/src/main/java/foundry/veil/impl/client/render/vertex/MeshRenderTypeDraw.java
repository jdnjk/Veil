package foundry.veil.impl.client.render.vertex;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import foundry.veil.api.client.render.framebuffer.FramebufferStack;
import foundry.veil.api.client.registry.RenderTypeShardRegistry;
import foundry.veil.api.client.render.rendertype.VeilRenderType;
import foundry.veil.api.client.render.shader.program.ShaderProgram;
import foundry.veil.api.client.render.shader.texture.ShaderTextureSource;
import foundry.veil.api.client.render.vertex.VertexArray;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** Resolves all pass-external resources before selecting a pipeline and recording a mesh draw. */
@ApiStatus.Internal
public final class MeshRenderTypeDraw {
    // Descriptions only; the vanilla shader cache (or the Veil program) owns compiled pipelines.
    private static final Map<RenderPipeline, Map<Variant, RenderPipeline>> VARIANTS = new WeakHashMap<>();

    private MeshRenderTypeDraw() {}

    @FunctionalInterface
    public interface MeshDraw {
        void draw(RenderPass pass, boolean tessellated);
    }

    public static void draw(VertexArray mesh, RenderType type, @Nullable Consumer<ShaderProgram> uniforms, MeshDraw draw) {
        for (RenderType layer : VeilRenderType.getLayers(type)) drawLayer(mesh, layer, uniforms, draw);
    }

    public static void drawLayer(VertexArray mesh, RenderType layer, @Nullable Consumer<ShaderProgram> uniforms, MeshDraw draw) {
        RenderTypeShardRegistry.setupRenderState(layer);
        try {
            drawScoped(mesh, layer, uniforms, draw);
        } finally {
            RenderTypeShardRegistry.clearRenderState(layer);
        }
    }

    private static void drawScoped(VertexArray mesh, RenderType layer, @Nullable Consumer<ShaderProgram> uniforms, MeshDraw draw) {
        ShaderProgram shader = VeilRenderType.getShader(layer);
        if (shader == null && VeilRenderType.usesVeilShader(layer)) return; // Unavailable during reload, not a vanilla shader.
        var target = FramebufferStack.getDrawFramebuffer();
        var colors = target.getColorFormats();
        boolean hasDepth = target.hasDepthAttachment() && target.getDepthAttachment().getRenderView() != null;
        var bindings = mesh.getVertexFormats();
        var prepared = layer.prepare(); // DynamicTransforms and textures may require uploads.
        var state = prepared.pipeline();
        var topology = mesh.getDrawMode();
        if (shader != null) {
            // Without a depth attachment no immutable pipeline may request depth testing/writes.
            if (!hasDepth && state.wantsDepthTexture()) {
                state = variant(state, bindings, topology, colors, false, true);
            }
            shader.setDefaultUniforms(topology);
            if (uniforms != null) uniforms.accept(shader);
            shader.prepareDraw(ShaderTextureSource.GLOBAL_CONTEXT, colors, topology, bindings, state, VeilRenderType.getPatchVertices(layer));
        }
        var vanillaPipeline = shader == null ? RenderSystem.getCompiledPipeline(
                variant(state, bindings, topology, colors, hasDepth, false)) : null;
        try (RenderPass pass = target.createRenderPass(prepared.name())) {
            if (shader != null) {
                shader.bind(pass);
            } else {
                pass.setPipeline(vanillaPipeline);
                RenderSystem.bindDefaultUniforms(pass);
            }
            pass.setUniform("DynamicTransforms", prepared.dynamicTransforms());
            for (var texture : prepared.textures()) {
                // Material/explicit program descriptors take precedence over render-type defaults.
                if (shader == null || (!shader.hasTextureOverride(texture.name()) && (shader.getDefinition() == null ||
                        !shader.getDefinition().samplers().containsKey(texture.name())))) {
                    pass.setUniform(texture.name(), texture.textureView(), texture.sampler());
                }
            }
            var scissor = prepared.scissorState();
            if (scissor.enabled()) pass.enableScissor(scissor.x(), scissor.y(), scissor.width(), scissor.height());
            draw.draw(pass, shader != null && shader.hasTesselation());
        }
    }

    /** RenderPipeline exposes buildSnippet on its builder, not on the immutable description. */
    public static RenderPipeline.Snippet copyState(RenderPipeline source) {
        return new RenderPipeline.Snippet(source.getShaders(), Optional.of(source.getShaderDefines()), Optional.of(source.getBindGroupLayouts()),
                source.getColorTargetStates().toArray(ColorTargetState[]::new), source.getColorTargetStates().size(), Optional.ofNullable(source.getDepthStencilState()),
                Optional.of(source.getPolygonMode()), Optional.of(source.isCull()), source.getVertexFormatBindings().toArray(VertexFormat[]::new),
                Optional.of(source.getPrimitiveTopology()), source.pushConstantSize());
    }

    private static RenderPipeline variant(RenderPipeline source, List<VertexFormat> bindings, PrimitiveTopology topology,
                                          List<GpuFormat> colors, boolean hasDepth, boolean veil) {
        var targets = source.getColorTargetStates();
        boolean matches = colors.size() == targets.size() && topology == source.getPrimitiveTopology() && (hasDepth || !source.wantsDepthTexture());
        for (int i = 0; matches && i < colors.size(); i++) {
            matches = colors.get(i) == (targets.get(i) != null ? targets.get(i).format() : null);
        }
        for (int i = 0; matches && i < source.getVertexFormatBindings().size(); i++) {
            matches = source.getVertexFormatBinding(i) == (i < bindings.size() ? bindings.get(i) : null);
        }
        if (matches) return source;

        var key = new Variant(bindings, bindings.stream().map(VertexFormat::getStepRate).toList(), topology, colors, hasDepth, veil);
        return VARIANTS.computeIfAbsent(source, ignored -> new HashMap<>()).computeIfAbsent(key, ignored -> {
            ColorTargetState[] adapted = new ColorTargetState[colors.size()];
            for (int i = 0; i < colors.size(); i++) {
                GpuFormat format = colors.get(i);
                if (format == null) continue;
                ColorTargetState color = i < targets.size() ? targets.get(i) : null;
                // Vanilla has no fragment outputs for Veil's extra targets. Keep those attachments intact.
                adapted[i] = color != null ? new ColorTargetState(color.blendFunction(), format, color.writeMask())
                        : new ColorTargetState(Optional.empty(), format, veil ? ColorTargetState.WRITE_ALL : ColorTargetState.WRITE_NONE);
            }
            var snippet = new RenderPipeline.Snippet(source.getShaders(), Optional.of(source.getShaderDefines()), Optional.of(source.getBindGroupLayouts()),
                    adapted, adapted.length, hasDepth ? Optional.ofNullable(source.getDepthStencilState()) : Optional.empty(),
                    Optional.of(source.getPolygonMode()), Optional.of(source.isCull()), bindings.toArray(VertexFormat[]::new), Optional.of(topology), source.pushConstantSize());
            return RenderPipeline.builder(snippet).withLocation(source.getLocation()).build();
        });
    }

    // VertexFormat.equals does not include step rate.
    private record Variant(List<VertexFormat> bindings, List<Integer> rates, PrimitiveTopology topology, List<GpuFormat> colors, boolean hasDepth, boolean veil) {}
}
