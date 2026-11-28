package foundry.veil.api.client.render.shader;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSyntaxException;
import com.mojang.blaze3d.systems.RenderSystem;
import foundry.veil.Veil;
import foundry.veil.VeilClient;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.dynamicbuffer.DynamicBufferType;
import foundry.veil.api.client.render.shader.compiler.ShaderCompiler;
import foundry.veil.api.client.render.shader.compiler.ShaderException;
import foundry.veil.api.client.render.shader.compiler.VeilShaderSource;
import foundry.veil.api.client.render.shader.processor.*;
import foundry.veil.api.client.render.shader.program.ProgramDefinition;
import foundry.veil.api.client.render.shader.program.ShaderProgram;
import foundry.veil.impl.client.render.dynamicbuffer.DynamicBufferManager;
import foundry.veil.impl.client.render.dynamicbuffer.DynamicBufferProcessor;
import foundry.veil.impl.client.render.shader.processor.ShaderProcessorList;
import foundry.veil.impl.client.render.shader.program.DynamicShaderProgramImpl;
import foundry.veil.impl.client.render.shader.program.ShaderProgramImpl;
import io.github.ocelot.glslprocessor.api.GlslParser;
import io.github.ocelot.glslprocessor.api.GlslSyntaxException;
import io.github.ocelot.glslprocessor.api.node.GlslTree;
import io.github.ocelot.glslprocessor.lib.anarres.cpp.LexerException;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectArrayMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.objects.Object2IntArrayMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.util.GsonHelper;
import org.apache.commons.io.IOUtils;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Async;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.Reader;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static org.lwjgl.opengl.GL20C.GL_FRAGMENT_SHADER;
import static org.lwjgl.opengl.GL20C.GL_VERTEX_SHADER;
import static org.lwjgl.opengl.GL32C.GL_GEOMETRY_SHADER;
import static org.lwjgl.opengl.GL40C.GL_TESS_CONTROL_SHADER;
import static org.lwjgl.opengl.GL40C.GL_TESS_EVALUATION_SHADER;
import static org.lwjgl.opengl.GL43C.GL_COMPUTE_SHADER;

/**
 * Manages all shaders and compiles them automatically.
 *
 * @author Ocelot
 * @see ShaderCompiler
 */
public class ShaderManager implements PreparableReloadListener, Closeable {

    private static final Gson GSON = new GsonBuilder()
            .registerTypeAdapter(Identifier.class, (JsonDeserializer<Identifier>) (json, type, ctx) -> Identifier.parse(json.getAsString()))
            .registerTypeAdapter(ProgramDefinition.class, new ProgramDefinition.Deserializer())
            .create();

    public static final FileToIdConverter INCLUDE_LISTER = new FileToIdConverter("pinwheel/shaders/include", ".glsl");
    public static final ShaderSourceSet PROGRAM_SET = new ShaderSourceSet("pinwheel/shaders/program");

    private static final Map<Integer, String> TYPES = Map.of(
            GL_VERTEX_SHADER, "vertex",
            GL_TESS_CONTROL_SHADER, "tesselation_control",
            GL_TESS_EVALUATION_SHADER, "tesselation_evaluation",
            GL_GEOMETRY_SHADER, "geometry",
            GL_FRAGMENT_SHADER, "fragment",
            GL_COMPUTE_SHADER, "compute"
    );

    private final DynamicBufferManager dynamicBufferManager;
    private final ShaderSourceSet sourceSet;
    private final ShaderPreDefinitions definitions;
    private final Map<Identifier, ShaderProgramImpl> shaders;
    private final Map<Identifier, ShaderProgram> shadersView;
    private final Set<Identifier> dirtyShaders;
    private final long supportedFeatures;

    private CompletableFuture<Void> dynamicFuture = CompletableFuture.completedFuture(null);
    private CompletableFuture<Void> recompileFuture;
    private CompletableFuture<Void> updateBuffersFuture;

    /**
     * Creates a new shader manager.
     *
     * @param sourceSet            The source set to load all shaders from
     * @param shaderPreDefinitions The set of shader pre-definitions
     * @param dynamicBufferManager The manager for dynamic buffers
     */
    public ShaderManager(ShaderSourceSet sourceSet, ShaderPreDefinitions shaderPreDefinitions, DynamicBufferManager dynamicBufferManager) {
        this.dynamicBufferManager = dynamicBufferManager;
        this.sourceSet = sourceSet;
        this.definitions = shaderPreDefinitions;
        this.definitions.addListener(this::onDefinitionChanged);
        this.shaders = new HashMap<>();
        this.shadersView = Collections.unmodifiableMap(this.shaders);
        this.dirtyShaders = new HashSet<>();

        long supportedFeatures = 0;
        for (ShaderFeature feature : ShaderFeature.FEATURES) {
            if (feature.isSupported()) {
                supportedFeatures |= 1 << feature.ordinal();
            }
        }
        this.supportedFeatures = supportedFeatures;

        this.recompileFuture = CompletableFuture.completedFuture(null);
        this.updateBuffersFuture = CompletableFuture.completedFuture(null);
    }

    private void onDefinitionChanged(String definition) {
        this.shaders.values().forEach(shader -> {
            if (shader.getDefinitionDependencies().contains(definition)
                    || shader instanceof DynamicShaderProgramImpl dynamic && dynamic.getOldShader() != null && dynamic.getOldShader().getDefinitionDependencies().contains(definition)) {
                Veil.LOGGER.debug("{} changed, recompiling {}", definition, shader.getName());
                this.scheduleRecompile(shader.getName());
            }
        });
    }

    private void addProcessors(ShaderProcessorList processorList, ResourceProvider provider) {
        processorList.addPreprocessor(new ShaderImportProcessor());
        processorList.addPreprocessor(new ShaderBufferProcessor());
        processorList.addPreprocessor(new ShaderBindingProcessor());
        processorList.addPreprocessor(new ShaderVersionProcessor(), false);
        processorList.addPreprocessor(new ShaderInjectProcessor(), false);
        processorList.addPreprocessor(new DynamicBufferProcessor(), false);
        processorList.addPreprocessor(new ShaderFeatureProcessor(), false);
        VeilClient.clientPlatform().onRegisterShaderPreProcessors(provider, processorList);
    }

    private ProgramDefinition parseDefinition(Identifier id, ResourceProvider provider) throws IOException {
        try (Reader reader = provider.openAsReader(this.sourceSet.getShaderDefinitionLister().idToFile(id))) {
            ProgramDefinition definition = GsonHelper.fromJson(GSON, reader, ProgramDefinition.class);
            if (definition.vertex() == null &&
                    definition.tesselationControl() == null &&
                    definition.tesselationEvaluation() == null &&
                    definition.geometry() == null &&
                    definition.fragment() == null &&
                    definition.compute() == null) {
                throw new JsonSyntaxException("Shader programs must define at least 1 shader type");
            }

            return definition;
        } catch (JsonParseException e) {
            throw new IOException(e);
        }
    }

    private void readShader(ShaderProcessorList processorList, ResourceProvider resourceProvider, Map<Identifier, ProgramSource> definitions, Identifier definitionId, int activeBuffers) {
        if (definitions.containsKey(definitionId)) {
            throw new IllegalStateException("Duplicate shader ignored with ID " + definitionId);
        }

        Set<Identifier> checkedSources = new HashSet<>();

        ShaderPreProcessor processor = processorList.getProcessor();
        ShaderPreProcessor importProcessor = processorList.getImportProcessor();

        try {
            ProgramDefinition definition = this.parseDefinition(definitionId, resourceProvider);

            Map<Identifier, VeilShaderSource> shaderSources = new Object2ObjectArrayMap<>(2);
            Map<String, Object> customProgramData = new HashMap<>();
            for (Int2ObjectMap.Entry<Identifier> shader : definition.shaders().int2ObjectEntrySet()) {
                int type = shader.getIntKey();
                Identifier shaderId = shader.getValue();

                FileToIdConverter typeConverter = this.sourceSet.getTypeConverter(type);
                Identifier location = typeConverter.idToFile(shaderId);

                if (!checkedSources.add(location)) {
                    continue;
                }

                Resource resource = resourceProvider.getResourceOrThrow(location);
                try (Reader reader = resource.openAsReader()) {
                    String source = IOUtils.toString(reader);

                    processorList.getShaderImporter().reset();
                    processor.prepare();
                    importProcessor.prepare();

                    Set<String> dependencies = new HashSet<>();
                    Map<String, String> macros = definition.getMacros(dependencies, this.definitions);
                    DynamicBufferType.addMacros(activeBuffers, macros);
                    VeilRenderSystem.renderer().getShaderManager().addMacros(macros);
                    GlslTree tree = GlslParser.preprocessParse(source, macros);

                    Object2IntMap<String> uniformBindings = new Object2IntArrayMap<>();
                    PreProcessorContext preProcessorContext = new PreProcessorContext(
                            customProgramData,
                            importProcessor,
                            definition,
                            this.definitions,
                            processorList.getShaderImporter(),
                            activeBuffers,
                            type,
                            uniformBindings,
                            dependencies,
                            macros,
                            shaderId,
                            true);
                    processor.modify(preProcessorContext, tree);
                    GlslTree.stripGLMacros(macros);
                    Map<String, String> treeMacros = tree.getMacros();
                    treeMacros.putAll(macros);

                    for (String dependency : dependencies) {
                        String value = this.definitions.getDefinition(dependency);
                        if (value != null) {
                            treeMacros.putIfAbsent(dependency, value);
                        }
                    }

                    shaderSources.put(location, new VeilShaderSource(shaderId, tree.toSourceString(), uniformBindings, dependencies, new HashSet<>(processorList.getShaderImporter().addedImports())));
                } catch (Throwable t) {
                    throw new IOException("Failed to load " + getTypeName(type) + " shader", t);
                }
            }

            definitions.put(definitionId, new ProgramSource(definition, Map.copyOf(shaderSources)));
        } catch (IOException | IllegalArgumentException | JsonParseException e) {
            Veil.LOGGER.error("Couldn't parse shader {} from {}", definitionId, this.sourceSet.getShaderDefinitionLister().idToFile(definitionId), e);
        }
    }

    private boolean isInvalid(Identifier id, ProgramDefinition definition) {
        if (!this.hasFeatures(definition.requiredFeatures())) {
            List<String> requiredFeatures = new ArrayList<>();
            for (ShaderFeature feature : definition.requiredFeatures()) {
                if (!this.hasFeatures(feature)) {
                    requiredFeatures.add(feature.name().toLowerCase(Locale.ROOT));
                }
            }
            Veil.LOGGER.info("Skipping shader '{}' (missing required features: {})", id, String.join(", ", requiredFeatures));
            return true;
        }

        return false;
    }

    private void compile(ShaderProgramImpl program, ProgramSource source, int activeBuffers, boolean variant) throws IOException, ShaderException {
        try (ShaderCompiler compiler = source.createCompiler()) {
            if (variant) program.recompile(activeBuffers, this.sourceSet, compiler);
            else program.compile(activeBuffers, this.sourceSet, source.definition(), compiler);
        }
    }

    /** Prepares runtime GLSL off-thread and publishes the program only after a successful link. */
    public synchronized CompletableFuture<ShaderProgram> createDynamicProgram(Identifier id, Int2ObjectMap<String> shaderSources) {
        var snapshot = Int2ObjectMaps.unmodifiable(new Int2ObjectArrayMap<>(shaderSources));
        Minecraft client = Minecraft.getInstance();
        CompletableFuture<ShaderProgram> future = this.dynamicFuture.thenComposeAsync(unused -> {
            var previous = this.shaders.get(id);
            DynamicShaderProgramImpl dynamic = previous instanceof DynamicShaderProgramImpl d ? d : new DynamicShaderProgramImpl(id, freed -> {
                if (this.shaders.get(id) == freed) {
                    ShaderProgramImpl fallback = freed.getOldShader();
                    if (fallback != null) {
                        this.shaders.put(id, fallback);
                        VeilClient.clientPlatform().onVeilCompileShaders(this, Map.of(id, fallback));
                    } else this.shaders.remove(id);
                    freed.setOldShader(null);
                }
            });
            int mask = this.dynamicBufferManager.getActiveBuffers();
            ResourceManager resources = client.getResourceManager();
            return CompletableFuture.supplyAsync(() -> {
                try {
                    return dynamic.processShaderSources(snapshot, this.sourceSet, this.processors(resources), this.definitions, mask);
                } catch (IOException e) {
                    throw new CompletionException(e);
                }
            }, Util.backgroundExecutor()).thenApplyAsync(source -> {
                if (this.shaders.get(id) != previous) throw new CancellationException("Shader changed while compiling " + id);
                try {
                    this.compile(dynamic, source, mask, false);
                } catch (IOException | ShaderException e) {
                    throw new CompletionException(e);
                }
                dynamic.setShaderSources(snapshot);
                if (previous != dynamic) {
                    dynamic.setOldShader(previous);
                    this.shaders.put(id, dynamic);
                }
                VeilClient.clientPlatform().onVeilCompileShaders(this, Map.of(id, dynamic));
                return dynamic;
            }, client);
        }, client);
        this.dynamicFuture = future.handle((result, error) -> null);
        return future;
    }

    /**
     * Sets a global shader value.
     *
     * @param setter The setter for shaders
     */
    public void setGlobal(Consumer<ShaderProgram> setter) {
        this.shaders.values().forEach(setter);
    }

    /**
     * Checks if the requested shader features are available.
     *
     * @param features The features to check for
     * @return Whether those features are supported
     * @since 2.0.0
     */
    public boolean hasFeatures(ShaderFeature... features) {
        int mask = 0;
        for (ShaderFeature feature : features) {
            mask |= 1 << feature.ordinal();
        }
        return (this.supportedFeatures & mask) == mask;
    }

    /**
     * Retrieves a shader by the specified id.
     *
     * @param id The id of the shader to retrieve
     * @return The retrieved shader or <code>null</code> if there is no valid shader with that id
     */
    public @Nullable ShaderProgram getShader(Identifier id) {
        return this.shaders.get(id);
    }

    /**
     * @return All shader programs registered
     */
    public Map<Identifier, ShaderProgram> getShaders() {
        return this.shadersView;
    }

    /**
     * @return The source set all shaders are loaded from
     */
    public ShaderSourceSet getSourceSet() {
        return this.sourceSet;
    }

    private ShaderProcessorList processors(ResourceManager resources) {
        ShaderProcessorList list = new ShaderProcessorList(resources);
        this.addProcessors(list, resources);
        return list;
    }

    private record Prepared(Set<Identifier> resourceIds, Map<Identifier, ProgramSource> resources,
                            Map<DynamicShaderProgramImpl, ProgramSource> dynamic, int mask) {}

    private CompletableFuture<Prepared> prepare(ResourceManager resources, Collection<DynamicShaderProgramImpl> dynamics,
                                                Collection<Identifier> ids, int mask, Executor executor) {
        Map<Identifier, ProgramSource> sources = new ConcurrentHashMap<>();
        Map<DynamicShaderProgramImpl, ProgramSource> runtime = new ConcurrentHashMap<>();
        List<CompletableFuture<?>> tasks = new ArrayList<>(ids.size() + dynamics.size());
        for (Identifier id : ids) {
            tasks.add(CompletableFuture.runAsync(() -> this.readShader(this.processors(resources), resources, sources, id, mask), executor));
        }
        for (DynamicShaderProgramImpl shader : dynamics) {
            var snapshot = shader.sources();
            tasks.add(CompletableFuture.runAsync(() -> {
                try {
                    runtime.put(shader, shader.processShaderSources(snapshot, this.sourceSet, this.processors(resources), this.definitions, mask));
                } catch (IOException e) {
                    Veil.LOGGER.error("Failed to prepare dynamic shader {}", shader.getName(), e);
                }
            }, executor));
        }
        return CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new))
                .thenApply(unused -> new Prepared(Set.copyOf(ids), sources, runtime, mask));
    }

    /** Reload shadowed resources too: freeing an override restores the latest resource. */
    private void apply(Prepared prepared, boolean fullReload, boolean variant) {
        if (fullReload) {
            var iter = this.shaders.entrySet().iterator();
            while (iter.hasNext()) {
                var entry = iter.next();
                if (prepared.resourceIds.contains(entry.getKey())) continue;
                if (entry.getValue() instanceof DynamicShaderProgramImpl dynamic) {
                    if (dynamic.getOldShader() != null) dynamic.getOldShader().freeInternal();
                    dynamic.setOldShader(null);
                } else {
                    entry.getValue().freeInternal();
                    iter.remove();
                }
            }
        }
        Map<Identifier, ShaderProgram> updated = new HashMap<>();
        prepared.resources.forEach((id, source) -> {
            if (this.isInvalid(id, source.definition)) return;
            ShaderProgramImpl previous = this.shaders.get(id);
            var override = previous instanceof DynamicShaderProgramImpl d ? d : null;
            ShaderProgramImpl program = override != null ? override.getOldShader() : previous;
            if (program == null) program = new ShaderProgramImpl(id);
            if (this.tryCompile(program, source, prepared.mask, variant && program.isValid())) {
                if (override != null) override.setOldShader(program);
                else {
                    this.shaders.put(id, program);
                    updated.put(id, program);
                }
            }
        });
        prepared.dynamic.forEach((program, source) -> {
            if (this.shaders.get(program.getName()) == program && this.tryCompile(program, source, prepared.mask, variant)) {
                updated.put(program.getName(), program);
            }
        });
        VeilClient.clientPlatform().onVeilCompileShaders(this, fullReload ? this.shadersView : Collections.unmodifiableMap(updated));
    }

    private boolean tryCompile(ShaderProgramImpl program, ProgramSource source, int mask, boolean variant) {
        try {
            this.compile(program, source, mask, variant);
            return true;
        } catch (Exception e) {
            Veil.LOGGER.error("Could not compile {} (active buffers {}); keeping the previous pipeline", program.getName(), mask, e);
            return false;
        }
    }

    private void scheduleRecompile() {
        Minecraft client = Minecraft.getInstance();
        synchronized (this.dirtyShaders) {
            if (!this.recompileFuture.isDone() || this.dirtyShaders.isEmpty()) return;
            Set<Identifier> resources = new HashSet<>(this.dirtyShaders);
            this.dirtyShaders.clear();
            Set<DynamicShaderProgramImpl> dynamic = new HashSet<>();
            resources.removeIf(id -> {
                if (this.shaders.get(id) instanceof DynamicShaderProgramImpl program) {
                    dynamic.add(program);
                    return program.getOldShader() == null;
                }
                return false;
            });
            this.recompileFuture = this.prepare(client.getResourceManager(), dynamic, resources,
                            this.dynamicBufferManager.getActiveBuffers(), Util.backgroundExecutor())
                    .thenAcceptAsync(prepared -> this.apply(prepared, false, false), client);
            this.recompileFuture.whenCompleteAsync((unused, error) -> {
                if (error != null) Veil.LOGGER.error("Error recompiling shaders", error);
                this.scheduleRecompile();
            }, client);
        }
    }

    /**
     * Schedules a shader recompilation on the next loop iteration.
     *
     * @param shader The shader to recompile
     */
    @Async.Schedule
    public void scheduleRecompile(Identifier shader) {
        synchronized (this.dirtyShaders) {
            this.dirtyShaders.add(shader);
        }

        if (!this.recompileFuture.isDone()) {
            return;
        }

        Minecraft.getInstance().execute(this::scheduleRecompile);
    }

    @ApiStatus.Internal
    public void setActiveBuffers(int activeBuffers) {
        Set<DynamicShaderProgramImpl> dynamic = new HashSet<>();
        Set<Identifier> resources = new HashSet<>();
        for (var entry : this.shaders.entrySet()) {
            var program = entry.getValue();
            if (program instanceof DynamicShaderProgramImpl d) {
                if (d.setActiveBuffers(activeBuffers)) dynamic.add(d);
                program = d.getOldShader();
            }
            if (program != null && program.setActiveBuffers(activeBuffers)) resources.add(entry.getKey());
        }
        if (dynamic.isEmpty() && resources.isEmpty()) return;
        Minecraft client = Minecraft.getInstance();
        this.updateBuffersFuture = this.updateBuffersFuture.thenCompose(unused ->
                        this.prepare(client.getResourceManager(), dynamic, resources, activeBuffers, Util.backgroundExecutor()))
                .thenAcceptAsync(prepared -> {
                    if (activeBuffers == this.dynamicBufferManager.getActiveBuffers()) this.apply(prepared, false, true);
                }, client).exceptionally(error -> {
                    Veil.LOGGER.error("Error updating shader variants", error);
                    return null;
                });
    }

    @Override
    public CompletableFuture<Void> reload(SharedState state, Executor backgroundExecutor, PreparationBarrier preparationBarrier, Executor gameExecutor) {
        ResourceManager resourceManager = state.resourceManager();
        return CompletableFuture.allOf(this.dynamicFuture, this.recompileFuture, this.updateBuffersFuture).thenComposeAsync(unused -> {
            Set<DynamicShaderProgramImpl> dynamic = this.shaders.values().stream().filter(DynamicShaderProgramImpl.class::isInstance)
                    .map(DynamicShaderProgramImpl.class::cast).collect(Collectors.toSet());
            int mask = this.dynamicBufferManager.getActiveBuffers();
            FileToIdConverter lister = this.sourceSet.getShaderDefinitionLister();
            return CompletableFuture.supplyAsync(() -> lister.listMatchingResources(resourceManager).keySet().stream()
                            .map(lister::fileToId).collect(Collectors.toSet()), backgroundExecutor)
                    .thenCompose(ids -> this.prepare(resourceManager, dynamic, ids, mask, backgroundExecutor));
        }, gameExecutor).thenCompose(preparationBarrier::wait).thenAcceptAsync(prepared -> this.apply(prepared, true, false), gameExecutor);
    }

    @Override
    public String getName() {
        return this.getClass().getSimpleName() + " " + this.getSourceSet().getFolder();
    }

    /**
     * @return The current future for dirty shader recompilation status
     */
    public CompletableFuture<Void> getRecompileFuture() {
        return this.recompileFuture;
    }

    /**
     * @return The current future for updating dynamic buffers
     */
    public CompletableFuture<Void> getUpdateBuffersFuture() {
        return this.updateBuffersFuture;
    }

    /**
     * Retrieves a readable name for a shader type. Supports all shader types instead of just vertex and fragment.
     *
     * @param type The GL enum for the type
     * @return The readable name or a hex value if the type is unknown
     */
    public static String getTypeName(int type) {
        String value = TYPES.get(type);
        return value != null ? value : "0x" + Integer.toHexString(type);
    }

    @Override
    public void close() {
        this.shaders.values().forEach(program -> {
            if (program instanceof DynamicShaderProgramImpl dynamic && dynamic.getOldShader() != null) {
                dynamic.getOldShader().freeInternal();
                dynamic.setOldShader(null);
            }
            program.freeInternal();
        });
        this.shaders.clear();
    }

    @ApiStatus.Internal
    public void addMacros(Map<String, String> macros) {
        if (RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()) {
            macros.put("VEIL_DEPTH_ZERO_TO_ONE", "1");
        }
        long mask = this.supportedFeatures;
        while (mask != 0) {
            int ordinal = Long.numberOfTrailingZeros(mask);
            macros.put(ShaderFeature.FEATURES[ordinal].getDefinitionName(), "1");
            mask &= ~(1L << ordinal);
        }
    }

    private record PreProcessorContext(Map<String, Object> customProgramData,
                                       ShaderPreProcessor preProcessor,
                                       @Nullable ProgramDefinition definition,
                                       ShaderPreDefinitions preDefinitions,
                                       ShaderImporter shaderImporter,
                                       int activeBuffers,
                                       int type,
                                       Object2IntMap<String> uniformBindings,
                                       Set<String> definitionDependencies,
                                       Map<String, String> macros,
                                       @Nullable Identifier name,
                                       boolean sourceFile) implements ShaderPreProcessor.VeilContext {

        @Override
        public GlslTree modifyInclude(@Nullable Identifier name, String source) throws IOException, GlslSyntaxException, LexerException {
            GlslTree tree = GlslParser.preprocessParse(source, this.macros);
            PreProcessorContext context = new PreProcessorContext(this.customProgramData, this.preProcessor, this.definition, this.preDefinitions, this.shaderImporter, this.activeBuffers, this.type, this.uniformBindings, this.definitionDependencies, this.macros, name, false);
            this.preProcessor.modify(context, tree);
            return tree;
        }

        @Override
        public void addUniformBinding(String name, int binding) {
            this.uniformBindings.put(name, binding);
        }

        @Override
        public void addDefinitionDependency(String name) {
            this.definitionDependencies.add(name);
        }

        @Override
        public boolean isDynamic() {
            return false;
        }

        @Override
        public boolean isSourceFile() {
            return this.sourceFile;
        }
    }

    @ApiStatus.Internal
    public record ProgramSource(ProgramDefinition definition, Map<Identifier, VeilShaderSource> sources) {

        public ShaderCompiler createCompiler() {
            return ShaderCompiler.direct(name -> {
                VeilShaderSource source = this.sources.get(name);
                if (source == null) {
                    throw new FileNotFoundException("Unknown shader source: " + name);
                }
                return source;
            });
        }
    }
}
