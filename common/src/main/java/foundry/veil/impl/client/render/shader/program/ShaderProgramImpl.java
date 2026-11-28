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
import com.mojang.renderpearl.util.ShaderCompileException;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.gpu.ComputePipeline;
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
import foundry.veil.impl.client.render.gpu.ExtendedGraphicsPipeline;
import foundry.veil.impl.client.render.gpu.GraphicsStorageBindings;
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
import static org.lwjgl.opengl.GL32C.GL_GEOMETRY_SHADER;
import static org.lwjgl.opengl.GL40C.GL_TESS_CONTROL_SHADER;
import static org.lwjgl.opengl.GL40C.GL_TESS_EVALUATION_SHADER;
import static org.lwjgl.opengl.GL43C.GL_COMPUTE_SHADER;

@ApiStatus.Internal
public class ShaderProgramImpl implements ShaderProgram {
    private static final VeilShaderSource EMPTY_FRAGMENT = new VeilShaderSource(null, "#version 450\nvoid main() {}\n");
    private static final ShaderUniformCache EMPTY_CACHE = new ShaderUniformCache(List.of());
    private final Identifier name;
    private final Int2ObjectMap<Generation> variants = new Int2ObjectArrayMap<>();
    private final Map<String, ShaderUniformImpl> uniforms = new HashMap<>();
    private final ShaderTextureCache textures = new ShaderTextureCache();
    private final List<GraphicsStorageBindings.Value> drawStorage = new ArrayList<>();
    private final Map<String, ShaderTextureSource.Binding> definitionSamplers = new HashMap<>();
    private final Map<String, ShaderBlock<?>> shaderBlocks = new HashMap<>();
    private final Map<String, GpuBufferSlice> externalSlices = new HashMap<>();
    private final Map<String, ComputePipeline.Image> storageImages = new HashMap<>();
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
        CompiledShader compute = stages.get(GL_COMPUTE_SHADER);
        if (compute != null) {
            if (stages.size() != 1) throw new ShaderException("A compute program cannot contain graphics stages: " + this.name);
            var source = ComputeShaderSource.compile(this.name, compute.sourceCode());
            return new Generation(activeBuffers, Int2ObjectMaps.unmodifiable(stages), source);
        }
        boolean tessellation = stages.containsKey(GL_TESS_CONTROL_SHADER);
        if (tessellation != stages.containsKey(GL_TESS_EVALUATION_SHADER)) {
            throw new ShaderException("A tessellation program needs both control and evaluation stages: " + this.name);
        }
        if (tessellation && !ExtendedGraphicsPipeline.isSupported(true)
                || stages.containsKey(GL_GEOMETRY_SHADER) && !ExtendedGraphicsPipeline.isSupported(false)) {
            throw new ShaderException("The active device does not support the extended stages of " + this.name);
        }
        CompiledShader vertex = stages.get(GL_VERTEX_SHADER);
        if (vertex == null) throw new ShaderException("Missing vertex stage for " + this.name);
        if (!stages.containsKey(GL_FRAGMENT_SHADER)) stages.put(GL_FRAGMENT_SHADER, compiler.compile(GL_FRAGMENT_SHADER, EMPTY_FRAGMENT));
        PipelineShaderSource source = new PipelineShaderSource(this.name, stages);
        Generation generation = new Generation(activeBuffers, Int2ObjectMaps.unmodifiable(stages), source, definition != null ? definition.blendMode() : null);
        try {
            // Validate the new sources before replacing a working generation. Subsequent draw states compile on demand.
            generation.select(this.name, generation.defaultState(source.defaultTopology, List.of(GpuFormat.RGBA8_UNORM)));
            return generation;
        } catch (RuntimeException e) {
            generation.close();
            throw new ShaderException("Failed to compile pipeline " + this.name, e.getMessage());
        }
    }

    public void compile(int activeBuffers, ShaderSourceSet sourceSet, @Nullable ProgramDefinition definition, ShaderCompiler compiler) throws ShaderException, IOException {
        Generation next = this.link(activeBuffers, definition, sourceSet, compiler);
        this.apply(next);
        this.variants.values().forEach(Generation::close);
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
        if (previous != null) previous.close();
    }

    private void apply(Generation next) {
        Map<String, ShaderUniformImpl> old = new HashMap<>(this.uniforms);
        this.uniforms.clear();
        for (var def : next.uniforms.uniforms()) {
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
        this.topology = next.source != null ? next.source.defaultTopology : PrimitiveTopology.TRIANGLES;
        this.pipeline = next.source != null ? next.select(this.name, next.defaultState(this.topology, List.of(GpuFormat.RGBA8_UNORM))) : null;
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
        this.prepareDraw(context, colorFormats, topology, bindings, renderState, 0);
    }

    @Override
    public void prepareDraw(@Nullable ShaderTextureSource.Context context, List<GpuFormat> colorFormats,
                            PrimitiveTopology topology, List<VertexFormat> bindings, RenderPipeline renderState, int patchVertices) {
        this.prepare(context, new State(topology, bindings, colorFormats, renderState.getDepthStencilState(), renderState.isCull(),
                ColorTargetState.WRITE_ALL, renderState, patchVertices));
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
            this.drawBlocks.put(VeilUniformSource.BLOCK_NAME, this.uploadUniforms(generation));
        }
        this.textures.prepare(generation.metadata.getSamplers().keySet(), this.definitionSamplers, context);
        this.drawStorage.clear();
        for (var slot : this.pipeline.storage()) {
            ComputePipeline.Binding binding;
            if (slot.type() == GraphicsStorageBindings.Type.BUFFER) {
                binding = new ComputePipeline.Buffer(this.requireBufferBlock(slot.name()));
            } else {
                binding = this.storageImages.get(slot.name());
                if (binding == null) throw new IllegalStateException("Missing graphics image " + slot.name());
            }
            this.drawStorage.add(new GraphicsStorageBindings.Value(slot, binding));
        }
        this.prepared = true;
    }

    private GpuBufferSlice uploadUniforms(Generation generation) {
        this.uniforms.values().forEach(uniform -> uniform.writeTo(generation.block));
        var device = RenderSystem.getDevice();
        return device.createCommandEncoder().transientMemory().uploadGpu(generation.block.data(),
                device.getDeviceInfo().limits().minUniformOffsetAlignment(), GpuBuffer.USAGE_UNIFORM);
    }

    @Override
    public void bind(RenderPass pass) {
        if (!this.prepared || this.pipeline == null) throw new IllegalStateException("Call prepareDraw before opening a pass for " + this.name);
        pass.setPipeline(this.pipeline.compiled());
        RenderSystem.bindDefaultUniforms(pass);
        this.drawBlocks.forEach(pass::setUniform);
        this.textures.bind(pass);
        GraphicsStorageBindings.bind(pass, this.drawStorage);
        this.drawStorage.clear();
        this.prepared = false; // Transient uniform slices must never survive a frame boundary.
    }

    @Override
    public PreparedDraw takePreparedDraw() {
        if (!this.prepared || this.pipeline == null) throw new IllegalStateException("No prepared draw for " + this.name);
        var compiled = this.pipeline.compiled();
        var blocks = Map.copyOf(this.drawBlocks);
        var samplers = this.textures.snapshot();
        var storage = List.copyOf(this.drawStorage);
        this.drawStorage.clear();
        this.prepared = false;
        return pass -> {
            pass.setPipeline(compiled);
            RenderSystem.bindDefaultUniforms(pass);
            blocks.forEach(pass::setUniform);
            samplers.accept(pass);
            GraphicsStorageBindings.bind(pass, storage);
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
        this.variants.values().forEach(Generation::close);
        this.variants.clear();
        this.uniforms.values().forEach(ShaderUniformImpl::free);
        this.uniforms.clear();
        this.definitionSamplers.values().forEach(ShaderTextureSource.Binding::close);
        this.definitionSamplers.clear();
        this.textures.clear();
        this.drawBlocks.clear();
        this.drawStorage.clear();
        this.shaderBlocks.clear();
        this.externalSlices.clear();
        this.storageImages.clear();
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
    @Override public @Nullable VertexFormat getFormat() { return this.current != null && this.current.source != null ? this.current.source.inferredFormat : null; }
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
    @Override public int getStorageBlock(CharSequence name) {
        var compute = this.current != null ? this.current.compute : null;
        if (compute != null) {
            var descriptors = compute.descriptors();
            for (int i = 0; i < descriptors.size(); i++) {
                var descriptor = descriptors.get(i);
                if (descriptor.type() == ComputePipeline.BindingType.STORAGE_BUFFER && descriptor.name().contentEquals(name)) return i;
            }
        }
        if (this.pipeline != null) {
            for (var slot : this.pipeline.storage()) {
                if (slot.type() == GraphicsStorageBindings.Type.BUFFER && slot.name().contentEquals(name)) return slot.vkBinding();
            }
        }
        return -1;
    }
    @Override public boolean hasStorageBlock(CharSequence name) { return this.getStorageBlock(name) >= 0; }
    @Override public void setStorageBlock(CharSequence name, int binding) { throw new UnsupportedOperationException("Bind a GpuBufferSlice by name, not an integer binding point"); }
    @Override public void setStorageBlock(CharSequence name, @Nullable GpuBufferSlice slice) { this.setUniformBlock(name, slice); }
    @Override public void setStorageImage(CharSequence name, @Nullable ComputePipeline.Image image) {
        if (image != null) this.storageImages.put(name.toString(), image); else this.storageImages.remove(name.toString());
    }

    @Override public void dispatchCompute(int x, int y, int z) {
        this.dispatchCompute(x, y, z, null);
    }

    @Override public void dispatchComputeIndirect(GpuBufferSlice command) {
        this.dispatchCompute(0, 0, 0, Objects.requireNonNull(command));
    }

    private void dispatchCompute(int x, int y, int z, @Nullable GpuBufferSlice command) {
        Generation generation = this.requireProgram();
        var compute = generation.compute;
        if (compute == null) throw new IllegalStateException("Not a compute program: " + this.name);
        var device = RenderSystem.getDevice();
        var encoder = (com.mojang.renderpearl.frontend.FrontendCommandEncoder) device.createCommandEncoder();
        if (encoder.isInRenderPass()) throw new IllegalStateException("Cannot prepare a compute dispatch inside a render pass");
        var bindings = generation.computeBindings;
        bindings.clear();
        try {
            for (var descriptor : compute.descriptors()) {
                String name = descriptor.name();
                if (descriptor.type() == ComputePipeline.BindingType.STORAGE_IMAGE) {
                    var image = this.storageImages.get(name);
                    if (image == null) throw new IllegalStateException("Missing compute image " + name);
                    bindings.add(image);
                    continue;
                }
                GpuBufferSlice slice = VeilUniformSource.BLOCK_NAME.equals(name) ? this.uploadUniforms(generation) : this.requireBufferBlock(name);
                bindings.add(new ComputePipeline.Buffer(slice));
            }
            if (command == null) compute.pipeline().dispatch(x, y, z, bindings);
            else compute.pipeline().dispatchIndirect(command, bindings);
        } finally {
            bindings.clear();
        }
    }

    private GpuBufferSlice requireBufferBlock(String name) {
        GpuBufferSlice slice = this.externalSlices.get(name);
        if (slice != null) return slice;
        ShaderBlock<?> block = this.shaderBlocks.get(name);
        if (block == null) block = VeilRenderSystem.getBoundBlock(name);
        if (block == null) throw new IllegalStateException("Missing shader block " + name);
        return block.prepare();
    }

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

    private record State(PrimitiveTopology topology, List<VertexFormat> bindings, List<GpuFormat> colors, @Nullable DepthStencilState depth,
                         boolean cull, int writeMask, @Nullable RenderPipeline inherited, int patchVertices) {
        State(PrimitiveTopology topology, List<VertexFormat> bindings, List<GpuFormat> colors, @Nullable DepthStencilState depth,
              boolean cull, int writeMask, @Nullable RenderPipeline inherited) {
            this(topology, bindings, colors, depth, cull, writeMask, inherited, 0);
        }

        private State {
            bindings = Collections.unmodifiableList(new ArrayList<>(bindings));
            colors = Collections.unmodifiableList(new ArrayList<>(colors));
        }

        // VertexFormat.equals does not compare stepRate; use binding identity for pipeline keys.
        @Override public boolean equals(Object obj) {
            if (!(obj instanceof State other) || this.topology != other.topology || this.cull != other.cull || this.writeMask != other.writeMask ||
                    this.patchVertices != other.patchVertices ||
                    this.inherited != other.inherited || !Objects.equals(this.depth, other.depth) || !this.colors.equals(other.colors) || this.bindings.size() != other.bindings.size()) return false;
            for (int i = 0; i < this.bindings.size(); i++) if (this.bindings.get(i) != other.bindings.get(i)) return false;
            return true;
        }
        @Override public int hashCode() {
            int hash = Objects.hash(this.topology, this.colors, this.depth, this.cull, this.writeMask, this.inherited, this.patchVertices);
            for (VertexFormat binding : this.bindings) hash = hash * 31 + System.identityHashCode(binding);
            return hash;
        }
    }
    private record Pipeline(RenderPipeline description, CompiledRenderPipeline compiled, List<GraphicsStorageBindings.Slot> storage) {}

    private static final class Generation {
        final int mask;
        final Int2ObjectMap<CompiledShader> stages;
        final @Nullable PipelineShaderSource source;
        final @Nullable ComputeShaderSource compute;
        final VeilUniformSource uniforms;
        final List<ComputePipeline.Binding> computeBindings;
        final Set<String> dependencies;
        final VeilUniformBlock block;
        final ShaderUniformCache metadata;
        final @Nullable PipelineCache cache;
        final @Nullable BindGroupLayout layout;
        final Optional<BlendFunction> blend;
        final Map<State, Pipeline> pipelines = new HashMap<>();

        Generation(int mask, Int2ObjectMap<CompiledShader> stages, PipelineShaderSource source, @Nullable ShaderBlendMode blendMode) {
            this.mask = mask;
            this.stages = stages;
            this.source = source;
            this.compute = null;
            this.computeBindings = List.of();
            this.uniforms = source.source;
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

        Generation(int mask, Int2ObjectMap<CompiledShader> stages, ComputeShaderSource compute) {
            this.mask = mask;
            this.stages = stages;
            this.source = null;
            this.compute = compute;
            this.uniforms = compute.uniforms();
            this.computeBindings = new ArrayList<>(compute.descriptors().size());
            this.dependencies = stages.values().stream().flatMap(s -> s.definitionDependencies().stream()).collect(Collectors.toUnmodifiableSet());
            this.block = this.uniforms.createBlock();
            this.metadata = new ShaderUniformCache(this.uniforms.uniforms(), compute.uniformBlocks());
            this.cache = null;
            this.layout = null;
            this.blend = Optional.empty();
        }

        void close() {
            if (this.cache != null) this.cache.close();
            if (this.source != null && !this.source.extendedStages.isEmpty()) {
                this.pipelines.values().forEach(pipeline -> pipeline.compiled().close());
            }
            if (this.compute != null) this.compute.pipeline().free();
        }

        State defaultState(PrimitiveTopology mode, List<GpuFormat> colors) {
            if (this.source == null) throw new IllegalStateException("A compute program has no graphics pipeline");
            VertexFormat format = this.source.inferredFormat;
            return new State(mode, format != null ? List.of(format) : List.of(), colors, null, false, ColorTargetState.WRITE_ALL, null);
        }

        Pipeline select(Identifier name, State state) {
            if (this.source == null || this.cache == null || this.layout == null) throw new IllegalStateException("A compute program has no graphics pipeline");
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
                CompiledRenderPipeline compiled;
                List<GraphicsStorageBindings.Slot> storage = List.of();
                if (this.source.extendedStages.isEmpty()) {
                    if (key.patchVertices() != 0) throw new IllegalArgumentException("Patch primitives require tessellation stages");
                    compiled = this.cache.get(pipeline);
                } else {
                    boolean tessellation = this.stages.containsKey(GL_TESS_CONTROL_SHADER);
                    int patchVertices = key.patchVertices() != 0 ? key.patchVertices() : tessellation ? 3 : 0;
                    if (patchVertices != 0 && (!tessellation || patchVertices < 0 || patchVertices > ExtendedGraphicsPipeline.maxPatchVertices())) {
                        throw new IllegalArgumentException("Unsupported patch size " + patchVertices + " for " + name);
                    }
                    try {
                        var extended = ExtendedGraphicsPipeline.compile(pipeline, this.source.extendedStages, patchVertices);
                        compiled = extended.pipeline();
                        storage = extended.storage();
                    } catch (ShaderCompileException e) {
                        throw new IllegalStateException(e.getMessage(), e);
                    }
                }
                if (compiled == null) throw new IllegalStateException("RenderPearl rejected pipeline " + name + " (see compiler diagnostics)");
                return new Pipeline(pipeline, compiled, storage);
            });
        }
    }
}
