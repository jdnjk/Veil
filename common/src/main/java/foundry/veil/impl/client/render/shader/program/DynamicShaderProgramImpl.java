package foundry.veil.impl.client.render.shader.program;

import foundry.veil.api.client.render.shader.ShaderFeature;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.dynamicbuffer.DynamicBufferType;
import foundry.veil.api.client.render.shader.ShaderManager;
import foundry.veil.api.client.render.shader.ShaderPreDefinitions;
import foundry.veil.api.client.render.shader.ShaderSourceSet;
import foundry.veil.api.client.render.shader.compiler.VeilShaderSource;
import foundry.veil.api.client.render.shader.processor.ShaderImporter;
import foundry.veil.api.client.render.shader.processor.ShaderPreProcessor;
import foundry.veil.api.client.render.shader.program.ProgramDefinition;
import foundry.veil.impl.client.render.shader.processor.ShaderProcessorList;
import io.github.ocelot.glslprocessor.api.GlslParser;
import io.github.ocelot.glslprocessor.api.GlslSyntaxException;
import io.github.ocelot.glslprocessor.api.node.GlslTree;
import io.github.ocelot.glslprocessor.lib.anarres.cpp.LexerException;
import it.unimi.dsi.fastutil.ints.Int2ObjectArrayMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2IntArrayMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import java.util.function.Consumer;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.lwjgl.opengl.GL20C.GL_FRAGMENT_SHADER;
import static org.lwjgl.opengl.GL20C.GL_VERTEX_SHADER;

@ApiStatus.Internal
public class DynamicShaderProgramImpl extends ShaderProgramImpl {

    private final Consumer<DynamicShaderProgramImpl> onFree;
    private volatile Int2ObjectMap<String> shaderSources = new Int2ObjectArrayMap<>();
    private ShaderProgramImpl oldShader;

    public DynamicShaderProgramImpl(Identifier id, Consumer<DynamicShaderProgramImpl> onFree) {
        super(id);
        this.onFree = onFree;
    }

    public Int2ObjectMap<String> sources() { return this.shaderSources; }
    public void setShaderSources(Int2ObjectMap<String> snapshot) { this.shaderSources = snapshot; }

    public ShaderManager.ProgramSource processShaderSources(Int2ObjectMap<String> snapshot, ShaderSourceSet sourceSet, ShaderProcessorList processorList, ShaderPreDefinitions definitions, int activeBuffers) throws IOException {
        Map<Identifier, VeilShaderSource> processed = new HashMap<>();
        Int2ObjectMap<Identifier> stages = new Int2ObjectArrayMap<>();
        ShaderPreProcessor processor = processorList.getProcessor();
        ShaderPreProcessor importProcessor = processorList.getImportProcessor();
        Map<String, Object> customProgramData = new HashMap<>();

        for (Int2ObjectMap.Entry<String> shader : snapshot.int2ObjectEntrySet()) {
            int type = shader.getIntKey();

            try {
                String source = shader.getValue();

                processorList.getShaderImporter().reset();
                processor.prepare();
                importProcessor.prepare();

                Set<String> dependencies = new HashSet<>();
                Map<String, String> macros = new HashMap<>(definitions.getStaticDefinitions());
                DynamicBufferType.addMacros(activeBuffers, macros);
                VeilRenderSystem.renderer().getShaderManager().addMacros(macros);
                GlslTree tree = GlslParser.preprocessParse(source, macros);
                Object2IntMap<String> uniformBindings = new Object2IntArrayMap<>();
                PreProcessorContext preProcessorContext = new PreProcessorContext(
                        customProgramData,
                        processorList,
                        activeBuffers,
                        type,
                        uniformBindings,
                        macros,
                        dependencies,
                        this.getName(),
                        true);
                processor.modify(preProcessorContext, tree);
                GlslTree.stripGLMacros(macros);
                Map<String, String> treeMacros = tree.getMacros();
                treeMacros.putAll(macros);

                for (String dependency : dependencies) {
                    String value = definitions.getDefinition(dependency);
                    if (value != null) {
                        treeMacros.putIfAbsent(dependency, value);
                    }
                }

                stages.put(type, this.getName());
                processed.put(sourceSet.getTypeConverter(type).idToFile(this.getName()), new VeilShaderSource(null, tree.toSourceString(), uniformBindings, dependencies, new HashSet<>(processorList.getShaderImporter().addedImports())));
            } catch (Throwable t) {
                throw new IOException("Failed to process " + ShaderManager.getTypeName(type) + " shader", t);
            }
        }
        ProgramDefinition definition = new ProgramDefinition(stages.get(GL_VERTEX_SHADER), null, null, null,
                stages.get(GL_FRAGMENT_SHADER), null, new String[0], Map.of(), Map.of(), stages, new ShaderFeature[0], null);
        return new ShaderManager.ProgramSource(definition, Map.copyOf(processed));
    }

    @Override
    public @Nullable ProgramDefinition getDefinition() { return null; } // No resource definition for a runtime program.

    @Override
    public void free() {
        super.free();
        this.onFree.accept(this);
    }

    public @Nullable ShaderProgramImpl getOldShader() {
        return this.oldShader;
    }

    public void setOldShader(@Nullable ShaderProgramImpl program) {
        this.oldShader = program;
    }

    private record PreProcessorContext(Map<String, Object> customProgramData,
                                       ShaderProcessorList processor,
                                       int activeBuffers,
                                       int type,
                                       Object2IntMap<String> uniformBindings,
                                       Map<String, String> macros,
                                       Set<String> definitionDependencies,
                                       Identifier name,
                                       boolean sourceFile) implements ShaderPreProcessor.VeilContext {

        @Override
        public GlslTree modifyInclude(@Nullable Identifier name, String source) throws IOException, GlslSyntaxException, LexerException {
            GlslTree tree = GlslParser.preprocessParse(source, this.macros);
            PreProcessorContext context = new PreProcessorContext(this.customProgramData, this.processor, this.activeBuffers, this.type, this.uniformBindings, this.macros, this.definitionDependencies, name, false);
            this.processor.getImportProcessor().modify(context, tree);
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
            return true;
        }

        @Override
        public @Nullable ProgramDefinition definition() {
            return null;
        }

        @Override
        public boolean isSourceFile() {
            return this.sourceFile;
        }

        @Override
        public ShaderImporter shaderImporter() {
            return this.processor.getShaderImporter();
        }
    }
}
