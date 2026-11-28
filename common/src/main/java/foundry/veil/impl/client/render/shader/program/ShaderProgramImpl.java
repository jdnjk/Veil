package foundry.veil.impl.client.render.shader.program;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.shader.ShaderFeature;
import foundry.veil.api.client.render.shader.ShaderSourceSet;
import foundry.veil.api.client.render.shader.block.ShaderBlock;
import foundry.veil.api.client.render.shader.compiler.CompiledShader;
import foundry.veil.api.client.render.shader.compiler.ShaderCompiler;
import foundry.veil.api.client.render.shader.compiler.ShaderException;
import foundry.veil.api.client.render.shader.compiler.VeilShaderSource;
import foundry.veil.api.client.render.shader.program.*;
import foundry.veil.api.client.render.shader.texture.ShaderTextureSource;
import foundry.veil.api.client.render.shader.uniform.ShaderUniformAccess;
import foundry.veil.api.client.render.shader.uniform.VeilUniformBlock;
import foundry.veil.api.client.render.shader.uniform.VeilUniformSource;
import foundry.veil.impl.client.render.shader.uniform.ShaderUniformImpl;
import it.unimi.dsi.fastutil.ints.*;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4fc;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

import static org.lwjgl.opengl.GL20C.GL_FRAGMENT_SHADER;
import static org.lwjgl.opengl.GL20C.GL_VERTEX_SHADER;

@ApiStatus.Internal
public class ShaderProgramImpl implements ShaderProgram {
    private static final VeilShaderSource EMPTY_FRAGMENT = new VeilShaderSource(null, "#version 450\nvoid main() {}\n");
    private static final ShaderUniformCache EMPTY_CACHE = new ShaderUniformCache(List.of());
    private final Identifier name;
    private final Int2ObjectMap<Generation> variants = new Int2ObjectArrayMap<>();
    private final Map<String, ShaderUniformImpl> uniforms = new HashMap<>();
    private final ShaderTextureCache textures = new ShaderTextureCache();
    private final Map<String, ShaderTextureSource.Binding> definitionSamplers = new HashMap<>();
    private final Map<String, ShaderBlock<?>> shaderBlocks = new HashMap<>();
    private final Map<String, GpuBufferSlice> externalSlices = new HashMap<>();
    private final Map<String, GpuBufferSlice> drawBlocks = new HashMap<>();

    private @Nullable ProgramDefinition definition;
    private @Nullable Generation current;
    private @Nullable Pipeline pipeline;
    private PrimitiveTopology topology = PrimitiveTopology.TRIANGLES;
    private boolean prepared;

    public ShaderProgramImpl(Identifier name) {
        this.name = name;
    }

    protected void attachShaders(Int2ObjectMap<CompiledShader> stages, @Nullable ProgramDefinition definition, ShaderSourceSet sourceSet, ShaderCompiler compiler) throws IOException, ShaderException {
        for (var entry : Objects.requireNonNull(definition).shaders().int2ObjectEntrySet()) {
            int type = entry.getIntKey();
            stages.put(type, compiler.compile(type, sourceSet.getTypeConverter(type).idToFile(entry.getValue())));
        }
    }

    private Generation link(int activeBuffers, @Nullable ProgramDefinition definition, ShaderSourceSet sourceSet, ShaderCompiler compiler) throws IOException, ShaderException {
        Int2ObjectMap<CompiledShader> stages = new Int2ObjectArrayMap<>();
        this.attachShaders(stages, definition, sourceSet, compiler);
        CompiledShader vertex = stages.get(GL_VERTEX_SHADER);
        if (vertex == null) throw new ShaderException("Missing vertex stage for " + this.name);
        if (!stages.containsKey(GL_FRAGMENT_SHADER)) stages.put(GL_FRAGMENT_SHADER, compiler.compile(GL_FRAGMENT_SHADER, EMPTY_FRAGMENT));
        PipelineShaderSource source = new PipelineShaderSource(this.name, vertex, stages.get(GL_FRAGMENT_SHADER));
        Generation generation = new Generation(activeBuffers, Int2ObjectMaps.unmodifiable(stages), source, definition != null ? definition.blendMode() : null);
        try {
            // Validate the new sources before replacing a working generation. Subsequent draw states compile on demand.
            generation.select(this.name, generation.defaultState(PrimitiveTopology.TRIANGLES, List.of(GpuFormat.RGBA8_UNORM)));
            return generation;
        } catch (RuntimeException e) {
            generation.cache.close();
            throw new ShaderException("Failed to compile pipeline " + this.name, e.getMessage());
        }
    }

    public void compile(int activeBuffers, ShaderSourceSet sourceSet, @Nullable ProgramDefinition definition, ShaderCompiler compiler) throws ShaderException, IOException {
        Generation next = this.link(activeBuffers, definition, sourceSet, compiler);
        this.apply(next);
        this.variants.values().forEach(g -> g.cache.close());
        this.variants.clear();
        this.variants.put(activeBuffers, next);
        this.definition = definition;
        this.definitionSamplers.values().forEach(ShaderTextureSource.Binding::close);
        this.definitionSamplers.clear();
        if (definition != null) definition.samplers().forEach((name, source) -> this.definitionSamplers.put(name, new ShaderTextureSource.Binding(source)));
    }

    public void recompile(int activeBuffers, ShaderSourceSet sourceSet, ShaderCompiler compiler) throws ShaderException, IOException {
        Generation next = this.link(activeBuffers, this.definition, sourceSet, compiler);
        this.apply(next);
        Generation previous = this.variants.put(activeBuffers, next);
        if (previous != null) previous.cache.close();
    }

    private void apply(Generation next) {
        Map<String, ShaderUniformImpl> old = new HashMap<>(this.uniforms);
        this.uniforms.clear();
        for (var def : next.source.source.uniforms()) {
            if (def.sampler()) continue; // A descriptor is a resource, not an integer uniform.
            ShaderUniformImpl value = old.get(def.name());
            if (value != null && value.getOffset() == def.offset() && value.getType() == def.type() && value.getArrayLength() == def.arrayLength()) {
                old.remove(def.name());
            } else {
                value = new ShaderUniformImpl(def.name(), Objects.requireNonNull(def.type()), def.arrayLength(), def.offset());
            }
            this.uniforms.put(def.name(), value);
        }
        old.values().forEach(ShaderUniformImpl::free);
        this.current = next;
        this.pipeline = next.select(this.name, next.defaultState(PrimitiveTopology.TRIANGLES, List.of(GpuFormat.RGBA8_UNORM)));
        this.prepared = false;
    }

    public boolean setActiveBuffers(int activeBuffers) {
        Generation variant = this.variants.get(activeBuffers);
        if (variant == null) return true;
        if (variant != this.current) this.apply(variant);
        return false;
    }

    @Override
    public void prepareDraw(@Nullable ShaderTextureSource.Context context, List<GpuFormat> colorFormats) {
        Generation current = this.requireProgram();
        this.prepare(context, current.defaultState(this.topology, colorFormats));
    }

    @Override
    public void prepareDraw(@Nullable ShaderTextureSource.Context context, List<GpuFormat> colorFormats, int writeMask, @Nullable DepthStencilState depthState) {
        Generation current = this.requireProgram();
        State normal = current.defaultState(this.topology, colorFormats);
        this.prepare(context, new State(normal.topology(), normal.bindings(), colorFormats, depthState, false, writeMask, null));
    }

    @Override
    public void prepareDraw(@Nullable ShaderTextureSource.Context context, List<GpuFormat> colorFormats, PrimitiveTopology topology,
                            List<VertexFormat> bindings, @Nullable DepthStencilState depth, boolean cull) {
        this.prepare(context, new State(topology, bindings, colorFormats, depth, cull, ColorTargetState.WRITE_ALL, null));
    }

    @Override
    public void prepareDraw(@Nullable ShaderTextureSource.Context context, List<GpuFormat> colorFormats,
                            PrimitiveTopology topology, List<VertexFormat> bindings, RenderPipeline renderState) {
        this.prepare(context, new State(topology, bindings, colorFormats, renderState.getDepthStencilState(), renderState.isCull(), ColorTargetState.WRITE_ALL, renderState));
    }

    private void prepare(@Nullable ShaderTextureSource.Context context, State state) {
        Generation generation = this.requireProgram();
        this.prepared = false;
        this.pipeline = generation.select(this.name, state);
        this.drawBlocks.clear();
        for (String name : generation.source.externalBlocks) {
            ShaderBlock<?> block = this.shaderBlocks.get(name);
            if (block == null) block = VeilRenderSystem.getBoundBlock(name);
            if (block != null) this.drawBlocks.put(name, block.prepare());
            GpuBufferSlice slice = this.externalSlices.get(name);
            if (slice != null) this.drawBlocks.put(name, slice);
        }
        if (generation.source.externalBlocks.contains("DynamicTransforms") && !this.drawBlocks.containsKey("DynamicTransforms")) {
            this.drawBlocks.put("DynamicTransforms", RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy()));
        }
        if (generation.block.size() != 0) {
            this.uniforms.values().forEach(u -> u.writeTo(generation.block));
            var device = RenderSystem.getDevice();
            this.drawBlocks.put(VeilUniformSource.BLOCK_NAME, device.createCommandEncoder().transientMemory().uploadGpu(generation.block.data(),
                    device.getDeviceInfo().limits().minUniformOffsetAlignment(), GpuBuffer.USAGE_UNIFORM));
        }
        this.textures.prepare(generation.metadata.getSamplers().keySet(), this.definitionSamplers, context);
        this.prepared = true;
    }

    @Override
    public void bind(RenderPass pass) {
        if (!this.prepared || this.pipeline == null) throw new IllegalStateException("Call prepareDraw before opening a pass for " + this.name);
        pass.setPipeline(this.pipeline.compiled());
        RenderSystem.bindDefaultUniforms(pass);
        this.drawBlocks.forEach(pass::setUniform);
        this.textures.bind(pass);
        this.prepared = false; // Transient uniform slices must never survive a frame boundary.
    }

    @Override
    public PreparedDraw takePreparedDraw() {
        if (!this.prepared || this.pipeline == null) throw new IllegalStateException("No prepared draw for " + this.name);
        var compiled = this.pipeline.compiled();
        var blocks = Map.copyOf(this.drawBlocks);
        var samplers = this.textures.snapshot();
        this.prepared = false;
        return pass -> {
            pass.setPipeline(compiled);
            RenderSystem.bindDefaultUniforms(pass);
            blocks.forEach(pass::setUniform);
            samplers.accept(pass);
        };
    }

    @Override
    public RenderPipeline getPipeline() {
        if (this.pipeline == null) throw new IllegalStateException("No compiled pipeline for " + this.name);
        return this.pipeline.description();
    }

    @Override
    public void setDefaultUniforms(PrimitiveTopology mode, Matrix4fc modelViewMatrix, Matrix4fc projectionMatrix) {
        this.topology = mode;
        this.getUniformSafe("ModelViewMat").setMatrix(modelViewMatrix);
        this.getUniformSafe("ProjMat").setMatrix(projectionMatrix);
        if (this.hasUniform("NormalMat")) this.getUniformSafe("NormalMat").setMatrix(modelViewMatrix.normal(new Matrix3f()));
        var state = Minecraft.getInstance().gameRenderer.gameRenderState();
        var level = state.levelRenderState;
        var fog = level.cameraRenderState.fogData;
        this.getUniformSafe("ScreenSize").setVector(state.windowRenderState.width, state.windowRenderState.height);
        this.getUniformSafe("GlintAlpha").setFloat((float) state.optionsRenderState.glintStrength);
        this.getUniformSafe("GameTime").setFloat(state.shouldRenderLevel ? ((level.gameTime % 24000L) + level.worldPartialTicks) / 24000.0F : 0);
        this.getUniformSafe("FogStart").setFloat(Math.min(fog.environmentalStart, fog.renderDistanceStart));
        this.getUniformSafe("FogEnd").setFloat(Math.min(fog.environmentalEnd, fog.renderDistanceEnd));
        this.getUniformSafe("FogColor").setVector(fog.color);
        this.getUniformSafe("ColorModulator").setVector(1, 1, 1, 1);
    }

    @Override
    public void free() { this.freeInternal(); }

    public void freeInternal() {
        this.variants.values().forEach(g -> g.cache.close());
        this.variants.clear();
        this.uniforms.values().forEach(ShaderUniformImpl::free);
        this.uniforms.clear();
        this.definitionSamplers.values().forEach(ShaderTextureSource.Binding::close);
        this.definitionSamplers.clear();
        this.textures.clear();
        this.drawBlocks.clear();
        this.shaderBlocks.clear();
        this.externalSlices.clear();
        this.pipeline = null;
        this.current = null;
        this.definition = null;
        this.prepared = false;
    }

    private Generation requireProgram() {
        if (this.current == null) throw new IllegalStateException("Program is not compiled: " + this.name);
        return this.current;
    }

    @Override public int getActiveDynamicBuffers() { return this.current != null ? this.current.mask : 0; }
    @Override public @Nullable ProgramDefinition getDefinition() { return this.definition; }
    @Override public Int2ObjectMap<CompiledShader> getShaders() { return this.current != null ? this.current.stages : Int2ObjectMaps.emptyMap(); }
    @Override public boolean isValid() { return this.current != null; }
    @Override public Set<ShaderFeature> getRequiredFeatures() { return this.definition != null ? Set.of(this.definition.requiredFeatures()) : Set.of(); }
    @Override public @Nullable VertexFormat getFormat() { return this.current != null ? this.current.source.inferredFormat : null; }
    @Override public Set<String> getDefinitionDependencies() { return this.current != null ? this.current.dependencies : Set.of(); }
    @Override public Identifier getName() { return this.name; }
    @Override public ShaderUniformCache getUniformCache() { return this.current != null ? this.current.metadata : EMPTY_CACHE; }
    @Override public boolean hasUniform(CharSequence name) { return this.uniforms.containsKey(name.toString()); }
    @Override public @Nullable ShaderUniformImpl getUniform(CharSequence name) { return this.uniforms.get(name.toString()); }
    @Override public ShaderUniformAccess getUniformSafe(CharSequence name) {
        var uniform = this.getUniform(name);
        return uniform != null ? uniform : ShaderUniformAccess.EMPTY;
    }
    @Override public int getUniformLocation(CharSequence name) {
        var uniform = this.getUniform(name);
        return uniform != null ? uniform.getOffset() : -1;
    }
    @Override public int getUniformBlock(CharSequence name) {
        var block = this.getUniformCache().getUniformBlock(name.toString());
        return block != null ? block.index() : -1; // index into declaration metadata, NOT a GL binding index
    }
    @Override public boolean hasUniformBlock(CharSequence name) { return this.getUniformCache().hasUniformBlock(name.toString()); }
    @Override public int getStorageBlock(CharSequence name) { return -1; }
    @Override public boolean hasStorageBlock(CharSequence name) { return false; }
    @Override public void setStorageBlock(CharSequence name, int binding) { throw new UnsupportedOperationException("RenderPearl has no storage buffer descriptor"); }
    @Override public void setUniformBlock(CharSequence name, int binding) { throw new UnsupportedOperationException("Bind a GpuBufferSlice by name, not an integer binding point"); }
    @Override public void setUniformBlock(CharSequence name, @Nullable GpuBufferSlice slice) {
        if (slice != null) this.externalSlices.put(name.toString(), slice); else this.externalSlices.remove(name.toString());
    }
    public void addShaderBlock(String name, ShaderBlock<?> block) { this.shaderBlocks.put(name, block); }
    public void clearShaderBlocks() { this.shaderBlocks.clear(); }
    @Override public void setTexture(CharSequence name, GpuTextureView view, GpuSampler sampler) { this.textures.put(name, view, sampler); }
    @Override public boolean hasTextureOverride(CharSequence name) { return this.textures.hasOverride(name); }
    @Override public void removeTexture(CharSequence name) { this.textures.remove(name); }
    @Override public void clearSamplers() { this.textures.clear(); }

    private record State(PrimitiveTopology topology, List<VertexFormat> bindings, List<GpuFormat> colors, @Nullable DepthStencilState depth, boolean cull, int writeMask, @Nullable RenderPipeline inherited) {
        private State {
            bindings = Collections.unmodifiableList(new ArrayList<>(bindings));
            colors = Collections.unmodifiableList(new ArrayList<>(colors));
        }

        // VertexFormat.equals does not compare stepRate; use binding identity for pipeline keys.
        @Override public boolean equals(Object obj) {
            if (!(obj instanceof State other) || this.topology != other.topology || this.cull != other.cull || this.writeMask != other.writeMask ||
                    this.inherited != other.inherited || !Objects.equals(this.depth, other.depth) || !this.colors.equals(other.colors) || this.bindings.size() != other.bindings.size()) return false;
            for (int i = 0; i < this.bindings.size(); i++) if (this.bindings.get(i) != other.bindings.get(i)) return false;
            return true;
        }
        @Override public int hashCode() {
            int hash = Objects.hash(this.topology, this.colors, this.depth, this.cull, this.writeMask, this.inherited);
            for (VertexFormat binding : this.bindings) hash = hash * 31 + System.identityHashCode(binding);
            return hash;
        }
    }
    private record Pipeline(RenderPipeline description, CompiledRenderPipeline compiled) {}

    private static final class Generation {
        final int mask;
        final Int2ObjectMap<CompiledShader> stages;
        final PipelineShaderSource source;
        final Set<String> dependencies;
        final VeilUniformBlock block;
        final ShaderUniformCache metadata;
        final PipelineCache cache;
        final BindGroupLayout layout;
        final Optional<BlendFunction> blend;
        final Map<State, Pipeline> pipelines = new HashMap<>();

        Generation(int mask, Int2ObjectMap<CompiledShader> stages, PipelineShaderSource source, @Nullable ShaderBlendMode blendMode) {
            this.mask = mask;
            this.stages = stages;
            this.source = source;
            this.dependencies = stages.values().stream().flatMap(s -> s.definitionDependencies().stream()).collect(Collectors.toUnmodifiableSet());
            this.block = source.source.createBlock();
            this.metadata = new ShaderUniformCache(source.source.uniforms(), source.externalBlocks);
            BindGroupLayout.Builder builder = BindGroupLayout.builder();
            this.metadata.getUniformBlocks().keySet().forEach(n -> builder.withUniform(n, UniformType.UNIFORM_BUFFER));
            this.metadata.getSamplers().keySet().forEach(n -> builder.withUniform(n, UniformType.COMBINED_IMAGE_SAMPLER));
            this.layout = builder.build();
            this.blend = Optional.ofNullable(blendMode).map(ShaderBlendMode::toBlendFunction);
            this.cache = new PipelineCache(RenderSystem.getDevice(), source);
        }

        State defaultState(PrimitiveTopology mode, List<GpuFormat> colors) {
            VertexFormat format = this.source.inferredFormat;
            return new State(mode, format != null ? List.of(format) : List.of(), colors, null, false, ColorTargetState.WRITE_ALL, null);
        }

        Pipeline select(Identifier name, State state) {
            return this.pipelines.computeIfAbsent(state, key -> {
                var builder = RenderPipeline.builder().withLocation(name).withVertexShader(this.source.vertexId).withFragmentShader(this.source.fragmentId)
                        .withPrimitiveTopology(key.topology()).withBindGroupLayout(this.layout).withCull(key.cull());
                if (key.inherited() != null) builder.withPolygonMode(key.inherited().getPolygonMode());
                if (key.depth() != null) builder.withDepthStencilState(key.depth());
                for (int i = 0; i < key.bindings().size(); i++) {
                    if (key.bindings().get(i) != null) builder.withVertexBinding(i, key.bindings().get(i));
                }
                for (int i = 0; i < key.colors().size(); i++) {
                    GpuFormat format = key.colors().get(i);
                    if (format == null) builder.withUnusedColorTargetState(i);
                    else {
                        var targets = key.inherited() != null ? key.inherited().getColorTargetStates() : List.<ColorTargetState>of();
                        var target = i < targets.size() ? targets.get(i) : null;
                        var blend = this.blend.isPresent() || target == null ? this.blend : target.blendFunction();
                        builder.withColorTargetState(i, new ColorTargetState(blend, format, target != null ? target.writeMask() : key.writeMask()));
                    }
                }
                RenderPipeline pipeline = builder.build();
                var compiled = this.cache.get(pipeline);
                if (compiled == null) throw new IllegalStateException("RenderPearl rejected pipeline " + name + " (see compiler diagnostics)");
                return new Pipeline(pipeline, compiled);
            });
        }
    }
}
