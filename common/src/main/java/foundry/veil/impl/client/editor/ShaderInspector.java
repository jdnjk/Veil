package foundry.veil.impl.client.editor;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.backend.opengl.GlRenderPipeline;
import com.mojang.renderpearl.frontend.FrontendRenderPipeline;
import foundry.imgui.api.ImGuiMC;
import foundry.veil.Veil;
import foundry.veil.api.client.editor.SingleWindowInspector;
import foundry.veil.api.client.imgui.VeilImGuiUtil;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.shader.ShaderPreDefinitions;
import foundry.veil.api.client.render.shader.program.ShaderProgram;
import foundry.veil.api.client.render.shader.program.ShaderUniformCache;
import foundry.veil.api.compat.IrisCompat;
import foundry.veil.api.compat.SodiumCompat;
import imgui.ImGui;
import imgui.flag.*;
import imgui.type.ImBoolean;
import imgui.type.ImString;
import it.unimi.dsi.fastutil.ints.IntArraySet;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.ints.IntSets;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryStack;

import java.nio.DoubleBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import static org.lwjgl.opengl.GL20C.*;
import static org.lwjgl.opengl.GL21C.*;
import static org.lwjgl.opengl.GL30C.*;
import static org.lwjgl.opengl.GL31C.*;
import static org.lwjgl.opengl.GL32C.GL_GEOMETRY_SHADER;
import static org.lwjgl.opengl.GL40C.*;
import static org.lwjgl.opengl.GL43C.GL_COMPUTE_SHADER;

/**
 * Lists every shader pipeline known to the game and Veil.
 * <p>
 * Pipeline and Veil program metadata is shown on every backend. Raw program introspection (live uniform values,
 * active uniform blocks) is only available on the OpenGL backend, since RenderPearl does not expose reflection.
 */
@ApiStatus.Internal
public class ShaderInspector extends SingleWindowInspector implements ResourceManagerReloadListener {

    public static final Component TITLE = Component.translatable("inspector.veil.shader.title");

    private static final Component REFRESH = Component.translatable("inspector.veil.shader.button.refresh");
    private static final Component SEARCH = Component.translatable("inspector.veil.shader.search");
    private static final Component SHADER_PROGRAMS = Component.translatable("inspector.veil.shader.shader_programs");
    private static final Component SHADER_DEFINITIONS = Component.translatable("inspector.veil.shader.definitions");
    private static final Component SHADER_DEFINITIONS_HINT = Component.translatable("inspector.veil.shader.definitions.hint");
    private static final Component OPEN_SOURCE = Component.translatable("inspector.veil.shader.open_source");
    private static final Component OPEN_SHADER_INFO = Component.translatable("inspector.veil.shader.open_shader_info");
    private static final Component SHADER_INFO_WINDOW = Component.translatable("inspector.veil.shader.shader_info");
    private static final Component SAMPLERS = Component.translatable("inspector.veil.shader.samplers");
    private static final Component UNIFORMS = Component.translatable("inspector.veil.shader.uniforms");
    private static final Component UNIFORM_BLOCKS = Component.translatable("inspector.veil.shader.uniform_blocks");

    private final ImBoolean shaderInfoVisible;
    private final Map<Identifier, ShaderEntry> shaders;

    private final ImString programFilterText;
    private Pattern programFilter;
    private SelectedProgram selectedProgram;
    private int selectedTab;

    private final ImString addDefinitionText;
    private final Set<String> removedDefinitions;

    public ShaderInspector() {
        this.shaders = new TreeMap<>((a, b) -> {
            int compare = a.getNamespace().compareTo(b.getNamespace());
            if (compare == 0) {
                return a.getPath().compareTo(b.getPath());
            }
            return compare;
        });

        this.shaderInfoVisible = new ImBoolean(false);

        this.programFilterText = new ImString(128);
        this.programFilter = null;
        this.selectedProgram = null;
        this.selectedTab = 0;

        this.addDefinitionText = new ImString(128);
        this.removedDefinitions = new HashSet<>(1);
    }

    private void setSelectedProgram(@Nullable Identifier name) {
        if (name != null && this.shaders.containsKey(name)) {
            try {
                this.selectedProgram = SelectedProgram.create(this.shaders.get(name));
                return;
            } catch (Exception e) {
                Veil.LOGGER.error("Failed to inspect shader program: {}", name, e);
            }
        }

        this.selectedProgram = null;
    }

    private void reloadShaders() {
        this.shaders.clear();
        TabSource.values()[this.selectedTab].addShaders((name, entry) -> this.shaders.put(name, entry));
        if (this.isShaderInvalid() || (this.selectedProgram != null && !this.shaders.containsKey(this.selectedProgram.entry.name()))) {
            this.setSelectedProgram(null);
        } else if (this.selectedProgram != null) {
            this.setSelectedProgram(this.selectedProgram.entry.name());
        }
    }

    private boolean isShaderInvalid() {
        return this.selectedProgram == null || this.selectedProgram.isShaderInvalid();
    }

    @Override
    public Component getDisplayName() {
        return TITLE;
    }

    @Override
    public Component getGroup() {
        return RENDERER_GROUP;
    }

    @Override
    protected void renderComponents() {
        this.removedDefinitions.clear();

        ImGui.beginChild("##shader_programs", ImGui.getContentRegionAvailX() * 2 / 3, 0);
        ImGuiMC.component(SHADER_PROGRAMS);

        TabSource[] sources = TabSource.values();
        if (ImGui.beginTabBar("##controls")) {
            if (ImGui.tabItemButton(REFRESH.getString())) {
                this.reloadShaders();
            }
            for (TabSource source : sources) {
                ImGui.beginDisabled(!source.active.getAsBoolean());
                if (ImGui.beginTabItem(source.displayName.getString())) {
                    if (this.selectedTab != source.ordinal()) {
                        this.selectedTab = source.ordinal();
                        this.setSelectedProgram(null);
                        this.reloadShaders();
                    }
                    ImGui.endTabItem();
                }
                ImGui.endDisabled();
            }
            ImGui.endTabBar();
        }

        // Deselect the tab if it is no longer active
        while (!sources[this.selectedTab].active.getAsBoolean() && this.selectedTab > 0) {
            this.selectedTab--;
            this.setSelectedProgram(null);
            this.reloadShaders();
        }

        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
        if (ImGui.inputTextWithHint("##search", SEARCH.getString(), this.programFilterText)) {
            String regex = this.programFilterText.get();
            this.programFilter = null;
            if (!regex.isBlank()) {
                try {
                    this.programFilter = Pattern.compile(regex);
                } catch (PatternSyntaxException ignored) {
                }
            }
        }

        if (ImGui.beginListBox("##programs", ImGui.getContentRegionAvailX(), -Float.MIN_VALUE)) {
            for (Map.Entry<Identifier, ShaderEntry> entry : this.shaders.entrySet()) {
                Identifier name = entry.getKey();
                boolean selected = this.selectedProgram != null && name.equals(this.selectedProgram.entry.name());

                if (this.programFilter != null && !this.programFilter.matcher(name.toString()).find()) {
                    if (selected) {
                        this.setSelectedProgram(null);
                    }
                    continue;
                }

                if (ImGui.selectable("##" + name.toString(), selected)) {
                    this.setSelectedProgram(name);
                }

                ImGui.sameLine();
                VeilImGuiUtil.resourceLocation(name);

                if (entry.getValue().glProgram() > 0) {
                    ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 0, ImGui.getStyle().getItemSpacingY());
                    ImGui.sameLine();
                    ImGui.text(" (" + entry.getValue().glProgram() + ")");
                    ImGui.popStyleVar();
                }
            }

            ImGui.endListBox();
        }
        ImGui.endChild();

        ShaderPreDefinitions definitions = VeilRenderSystem.renderer().getShaderDefinitions();
        ImGui.sameLine();
        if (ImGui.beginChild("##panel", 0, ImGui.getContentRegionAvailY())) {
            if (ImGui.beginChild("##open_source", 0, ImGui.getContentRegionAvailY() / 2)) {
                ImGuiMC.component(OPEN_SOURCE);

                this.openShaderButton(GL_FRAGMENT_SHADER);
                this.openShaderButton(GL_VERTEX_SHADER);
                this.openShaderButton(GL_COMPUTE_SHADER);
                this.openShaderButton(GL_GEOMETRY_SHADER);
                this.openShaderButton(GL_TESS_CONTROL_SHADER);
                this.openShaderButton(GL_TESS_EVALUATION_SHADER);

                ImGui.beginDisabled(this.shaderInfoVisible.get());
                if (ImGui.button(OPEN_SHADER_INFO.getString())) {
                    this.shaderInfoVisible.set(true);
                }
                ImGui.endDisabled();
            }
            ImGui.endChild();

            if (ImGui.beginChild("##shader_definitions", 0, ImGui.getContentRegionAvailY())) {
                ImGuiMC.component(SHADER_DEFINITIONS);
                ImGui.setNextItemWidth(ImGui.getContentRegionAvailX());
                if (ImGui.inputTextWithHint("##add_definition", SHADER_DEFINITIONS_HINT.getString(), this.addDefinitionText, ImGuiInputTextFlags.EnterReturnsTrue)) {
                    String[] parts = this.addDefinitionText.get().split("=", 2);
                    definitions.set(parts[0].trim(), parts.length > 1 ? parts[1].trim() : null);
                    this.addDefinitionText.clear();
                }
                if (ImGui.beginListBox("##definitions", -Float.MIN_VALUE, ImGui.getContentRegionAvailY())) {
                    for (Map.Entry<String, String> entry : definitions.getDefinitions().entrySet()) {
                        String name = entry.getKey();
                        String value = entry.getValue();

                        ImGui.pushID(name);
                        ImGui.text(value);

                        float size = ImGui.getTextLineHeightWithSpacing();
                        ImGui.sameLine();
                        ImGui.dummy(ImGui.getContentRegionAvailX() - ImGui.getStyle().getCellPaddingX() * 2 - size, 0);
                        ImGui.sameLine();
                        if (ImGui.button("X", size, size)) {
                            this.removedDefinitions.add(name);
                        }

                        ImGui.popID();
                    }

                    ImGui.endListBox();
                }
            }
            ImGui.endChild();
        }
        ImGui.endChild();

        for (String name : this.removedDefinitions) {
            definitions.remove(name);
        }
    }

    @Override
    public void render() {
        ImGui.setNextWindowSizeConstraints(600, 400, Float.MAX_VALUE, Float.MAX_VALUE);

        super.render();

        if (this.shaderInfoVisible.get()) {
            ImGui.setNextWindowSizeConstraints(500, 600, Float.MAX_VALUE, Float.MAX_VALUE);
            if (ImGui.begin(SHADER_INFO_WINDOW.getString(), this.shaderInfoVisible, ImGuiWindowFlags.NoSavedSettings)) {
                boolean invalid = this.isShaderInvalid();
                ImGui.beginDisabled(invalid);
                if (!invalid) {
                    SelectedProgram selected = this.selectedProgram;
                    ImGui.text(selected.entry.name().toString());
                    ImGui.separator();

                    if (selected.entry.pipeline() != null) {
                        this.renderPipelineInfo(selected.entry.pipeline(), selected.compiled);
                    }
                    if (selected.entry.program() != null) {
                        this.renderVeilProgramInfo(selected.entry.program());
                    }
                    if (selected.glProgram > 0 && VeilRenderSystem.isOpenGl()) {
                        this.renderGlProgramInfo(selected.glProgram);
                    }
                }
                ImGui.endDisabled();
            }
            ImGui.end();
        }
    }

    private void renderPipelineInfo(RenderPipeline pipeline, @Nullable CompiledRenderPipeline compiled) {
        if (ImGui.collapsingHeader("Pipeline", ImGuiTreeNodeFlags.DefaultOpen)) {
            ImGui.indent();
            ImGui.selectable("Location: " + pipeline.getLocation());
            for (Map.Entry<ShaderType, Identifier> entry : pipeline.getShaders().entrySet()) {
                ImGui.selectable(entry.getKey() + ": " + entry.getValue());
            }
            ImGui.selectable("Topology: " + pipeline.getPrimitiveTopology());
            ImGui.selectable("Polygon Mode: " + pipeline.getPolygonMode());
            ImGui.selectable("Cull: " + pipeline.isCull());
            ImGui.selectable("Depth Stencil: " + pipeline.getDepthStencilState());
            List<VertexFormat> bindings = pipeline.getVertexFormatBindings();
            for (int i = 0; i < bindings.size(); i++) {
                ImGui.selectable("Vertex Binding " + i + ": " + bindings.get(i));
            }
            if (!pipeline.getShaderDefines().isEmpty()) {
                ImGui.selectable("Defines: " + pipeline.getShaderDefines());
            }
            ImGui.unindent();
        }

        if (ImGui.collapsingHeader(UNIFORMS.getString(), ImGuiTreeNodeFlags.DefaultOpen)) {
            ImGui.indent();
            List<BindGroupLayout> layouts = pipeline.getBindGroupLayouts();
            for (int i = 0; i < layouts.size(); i++) {
                for (BindGroupLayout.UniformDescription uniform : layouts.get(i).uniforms()) {
                    ImGui.selectable("[" + i + "] " + uniform.type() + " " + uniform.name() + (uniform.gpuFormat() != null ? " (" + uniform.gpuFormat() + ")" : ""));
                }
            }
            if (compiled instanceof FrontendRenderPipeline frontend && frontend.pushConstantSize() > 0) {
                ImGui.selectable("Push Constants: " + frontend.pushConstantSize() + " bytes");
            }
            ImGui.unindent();
        }
    }

    private void renderVeilProgramInfo(ShaderProgram program) {
        ShaderUniformCache uniforms = program.getUniformCache();

        if (ImGui.collapsingHeader(SAMPLERS.getString(), ImGuiTreeNodeFlags.DefaultOpen)) {
            ImGui.indent();
            for (Map.Entry<String, ShaderUniformCache.Uniform> entry : uniforms.getSamplers().entrySet()) {
                ImGui.selectable(ShaderUniformCache.getName(entry.getValue().type()) + " " + entry.getKey());
            }
            ImGui.unindent();
        }

        if (ImGui.collapsingHeader(UNIFORM_BLOCKS.getString(), ImGuiTreeNodeFlags.DefaultOpen)) {
            ImGui.indent();
            List<Map.Entry<String, ShaderUniformCache.UniformBlock>> sorted = uniforms.getUniformBlocks()
                    .entrySet()
                    .stream()
                    .sorted(Comparator.comparingInt(entry -> entry.getValue().index()))
                    .toList();
            for (Map.Entry<String, ShaderUniformCache.UniformBlock> entry : sorted) {
                ShaderUniformCache.UniformBlock block = entry.getValue();
                if (ImGui.collapsingHeader(entry.getKey() + (block.size() >= 0 ? " (" + block.size() + " bytes)" : ""))) {
                    ImGui.indent();
                    for (ShaderUniformCache.Uniform field : block.fields()) {
                        ImGui.selectable(field.offset() + ": " + ShaderUniformCache.getName(field.type()) + " " + field.name() + (field.arrayLength() > 1 ? "[" + field.arrayLength() + "]" : ""));
                    }
                    ImGui.unindent();
                }
            }
            ImGui.unindent();
        }
    }

    /**
     * Lists the active uniforms of a raw OpenGL program with their current values. OpenGL only.
     */
    private void renderGlProgramInfo(int program) {
        if (!glIsProgram(program)) {
            return;
        }

        if (ImGui.collapsingHeader("OpenGL Program " + program)) {
            ImGui.indent();
            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer size = stack.mallocInt(1);
                IntBuffer type = stack.mallocInt(1);

                int uniformCount = glGetProgrami(program, GL_ACTIVE_UNIFORMS);
                List<ShaderUniformCache.Uniform> samplers = new ArrayList<>();
                List<ShaderUniformCache.Uniform> uniforms = new ArrayList<>();
                for (int i = 0; i < uniformCount; i++) {
                    String name = glGetActiveUniform(program, i, size, type);
                    int location = glGetUniformLocation(program, name);
                    if (location < 0) {
                        // Uniforms inside of uniform blocks don't have a location
                        continue;
                    }
                    ShaderUniformCache.Uniform uniform = new ShaderUniformCache.Uniform(name, location, 0, type.get(0), size.get(0));
                    (ShaderUniformCache.isSampler(uniform.type()) ? samplers : uniforms).add(uniform);
                }

                if (!samplers.isEmpty() && ImGui.collapsingHeader(SAMPLERS.getString() + "##gl")) {
                    ImGui.indent();
                    for (ShaderUniformCache.Uniform sampler : samplers) {
                        ImGui.selectable(sampler.name() + ": " + glGetUniformi(program, sampler.location()));
                    }
                    ImGui.unindent();
                }

                if (!uniforms.isEmpty() && ImGui.collapsingHeader(UNIFORMS.getString() + "##gl")) {
                    ImGui.indent();
                    uniforms.sort(Comparator.comparingInt(ShaderUniformCache.Uniform::location));
                    for (ShaderUniformCache.Uniform uniform : uniforms) {
                        ImGui.selectable(this.formatUniform(uniform.name(), program, uniform));
                    }
                    ImGui.unindent();
                }

                int blockCount = glGetProgrami(program, GL_ACTIVE_UNIFORM_BLOCKS);
                if (blockCount > 0 && ImGui.collapsingHeader(UNIFORM_BLOCKS.getString() + "##gl")) {
                    ImGui.indent();
                    for (int i = 0; i < blockCount; i++) {
                        String name = glGetActiveUniformBlockName(program, i);
                        int dataSize = glGetActiveUniformBlocki(program, i, GL_UNIFORM_BLOCK_DATA_SIZE);
                        int binding = glGetActiveUniformBlocki(program, i, GL_UNIFORM_BLOCK_BINDING);
                        ImGui.selectable(name + " (binding " + binding + ", " + dataSize + " bytes)");
                    }
                    ImGui.unindent();
                }
            }
            ImGui.unindent();
        }
    }

    //<editor-fold desc="Uniform Formatting">

    private String formatUniform(String name, int program, ShaderUniformCache.Uniform uniform) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            return switch (uniform.type()) {
                case GL_FLOAT -> this.formatUniformFloats(stack, "float " + name, program, uniform.location(), 1, 1);
                case GL_FLOAT_VEC2 ->
                        this.formatUniformFloats(stack, "vec2 " + name, program, uniform.location(), 2, 1);
                case GL_FLOAT_VEC3 ->
                        this.formatUniformFloats(stack, "vec3 " + name, program, uniform.location(), 3, 1);
                case GL_FLOAT_VEC4 ->
                        this.formatUniformFloats(stack, "vec4 " + name, program, uniform.location(), 4, 1);
                case GL_DOUBLE -> this.formatUniformDoubles(stack, "double " + name, program, uniform.location(), 1, 1);
                case GL_DOUBLE_VEC2 ->
                        this.formatUniformDoubles(stack, "dvec2 " + name, program, uniform.location(), 2, 1);
                case GL_DOUBLE_VEC3 ->
                        this.formatUniformDoubles(stack, "dvec3 " + name, program, uniform.location(), 3, 1);
                case GL_DOUBLE_VEC4 ->
                        this.formatUniformDoubles(stack, "dvec4 " + name, program, uniform.location(), 4, 1);
                case GL_INT -> this.formatUniformInts(stack, "int " + name, program, uniform.location(), 1);
                case GL_INT_VEC2 -> this.formatUniformInts(stack, "ivec2 " + name, program, uniform.location(), 2);
                case GL_INT_VEC3 -> this.formatUniformInts(stack, "ivec3 " + name, program, uniform.location(), 3);
                case GL_INT_VEC4 -> this.formatUniformInts(stack, "ivec4 " + name, program, uniform.location(), 4);
                case GL_UNSIGNED_INT -> this.formatUniformUInts(stack, "uint " + name, program, uniform.location(), 1);
                case GL_UNSIGNED_INT_VEC2 ->
                        this.formatUniformUInts(stack, "uvec2 " + name, program, uniform.location(), 2);
                case GL_UNSIGNED_INT_VEC3 ->
                        this.formatUniformUInts(stack, "uvec3 " + name, program, uniform.location(), 3);
                case GL_UNSIGNED_INT_VEC4 ->
                        this.formatUniformUInts(stack, "uvec4 " + name, program, uniform.location(), 4);
                case GL_FLOAT_MAT2 ->
                        this.formatUniformFloats(stack, "mat2 " + name, program, uniform.location(), 2, 2);
                case GL_FLOAT_MAT3 ->
                        this.formatUniformFloats(stack, "mat3 " + name, program, uniform.location(), 3, 3);
                case GL_FLOAT_MAT4 ->
                        this.formatUniformFloats(stack, "mat4 " + name, program, uniform.location(), 4, 4);
                case GL_FLOAT_MAT2x3 ->
                        this.formatUniformFloats(stack, "mat2x3 " + name, program, uniform.location(), 2, 3);
                case GL_FLOAT_MAT2x4 ->
                        this.formatUniformFloats(stack, "mat2x4 " + name, program, uniform.location(), 2, 4);
                case GL_FLOAT_MAT3x2 ->
                        this.formatUniformFloats(stack, "mat3x2 " + name, program, uniform.location(), 3, 2);
                case GL_FLOAT_MAT3x4 ->
                        this.formatUniformFloats(stack, "mat3x4 " + name, program, uniform.location(), 3, 4);
                case GL_FLOAT_MAT4x2 ->
                        this.formatUniformFloats(stack, "mat4x2 " + name, program, uniform.location(), 4, 2);
                case GL_FLOAT_MAT4x3 ->
                        this.formatUniformFloats(stack, "mat4x3 " + name, program, uniform.location(), 4, 3);
                case GL_DOUBLE_MAT2 ->
                        this.formatUniformDoubles(stack, "dmat2 " + name, program, uniform.location(), 2, 2);
                case GL_DOUBLE_MAT3 ->
                        this.formatUniformDoubles(stack, "dmat3 " + name, program, uniform.location(), 3, 3);
                case GL_DOUBLE_MAT4 ->
                        this.formatUniformDoubles(stack, "dmat4 " + name, program, uniform.location(), 4, 4);
                case GL_DOUBLE_MAT2x3 ->
                        this.formatUniformDoubles(stack, "dmat2x3 " + name, program, uniform.location(), 2, 3);
                case GL_DOUBLE_MAT2x4 ->
                        this.formatUniformDoubles(stack, "dmat2x4 " + name, program, uniform.location(), 2, 4);
                case GL_DOUBLE_MAT3x2 ->
                        this.formatUniformDoubles(stack, "dmat3x2 " + name, program, uniform.location(), 3, 2);
                case GL_DOUBLE_MAT3x4 ->
                        this.formatUniformDoubles(stack, "dmat3x4 " + name, program, uniform.location(), 3, 4);
                case GL_DOUBLE_MAT4x2 ->
                        this.formatUniformDoubles(stack, "dmat4x2 " + name, program, uniform.location(), 4, 2);
                case GL_DOUBLE_MAT4x3 ->
                        this.formatUniformDoubles(stack, "dmat4x3 " + name, program, uniform.location(), 4, 3);
                default -> name;
            };
        }
    }


    private String formatUniformFloats(MemoryStack stack, String key, int program, int location, int cols, int rows) {
        FloatBuffer values = stack.mallocFloat(rows * cols);
        glGetUniformfv(program, location, values);
        return this.formatFloats(key, values::get, cols, rows);
    }

    private String formatUniformDoubles(MemoryStack stack, String key, int program, int location, int cols, int rows) {
        DoubleBuffer values = stack.mallocDouble(rows * cols);
        glGetUniformdv(program, location, values);
        return this.formatDoubles(key, values::get, cols, rows);
    }

    private String formatUniformInts(MemoryStack stack, String key, int program, int location, int cols) {
        IntBuffer values = stack.mallocInt(cols);
        glGetUniformiv(program, location, values);
        return this.formatInts(key, values::get, cols);
    }

    private String formatUniformUInts(MemoryStack stack, String key, int program, int location, int cols) {
        IntBuffer values = stack.mallocInt(cols);
        glGetUniformuiv(program, location, values);
        return this.formatUInts(key, values::get, cols);
    }

    private String formatFloats(String key, Function<Integer, Float> deserializer, int cols, int rows) {
        StringBuilder matrix = new StringBuilder(key + ":" + (rows > 1 ? '\n' : ' '));

        int[] colWidths = new int[cols];
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                int size = ("%+.4f").formatted(deserializer.apply(col * rows + row)).length();
                if (size > colWidths[col]) {
                    colWidths[col] = size;
                }
            }
        }

        for (int row = 0; row < rows; row++) {
            matrix.append('[');
            for (int col = 0; col < cols; col++) {
                String value = ("%+" + colWidths[col] + ".4f").formatted(deserializer.apply(col * rows + row));
                matrix.append(value).append(", ");
            }
            matrix.replace(matrix.length() - 2, matrix.length(), "]\n");
        }
        matrix.delete(matrix.length() - 1, matrix.length());
        return matrix.toString();
    }

    private String formatDoubles(String key, Function<Integer, Double> deserializer, int cols, int rows) {
        StringBuilder matrix = new StringBuilder(key + ":" + (rows > 1 ? '\n' : ' '));

        int[] colWidths = new int[cols];
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                int size = ("%+.4f").formatted(deserializer.apply(col * rows + row)).length();
                if (size > colWidths[col]) {
                    colWidths[col] = size;
                }
            }
        }

        for (int row = 0; row < rows; row++) {
            matrix.append('[');
            for (int col = 0; col < cols; col++) {
                String value = ("%+" + colWidths[col] + ".4f").formatted(deserializer.apply(col * rows + row));
                matrix.append(value).append(", ");
            }
            matrix.replace(matrix.length() - 2, matrix.length(), "]\n");
        }
        matrix.delete(matrix.length() - 1, matrix.length());
        return matrix.toString();
    }

    private String formatInts(String key, Function<Integer, Integer> deserializer, int cols) {
        StringBuilder matrix = new StringBuilder(key + ": [");

        int[] colWidths = new int[cols];
        for (int col = 0; col < cols; col++) {
            int size = ("%+d").formatted(deserializer.apply(col)).length();
            if (size > colWidths[col]) {
                colWidths[col] = size;
            }
        }

        for (int col = 0; col < cols; col++) {
            String value = ("%+" + colWidths[col] + "d").formatted(deserializer.apply(col));
            matrix.append(value).append(", ");
        }
        matrix.replace(matrix.length() - 2, matrix.length(), "]");
        return matrix.toString();
    }

    private String formatUInts(String key, Function<Integer, Integer> deserializer, int cols) {
        StringBuilder matrix = new StringBuilder(key + ": [");

        int[] colWidths = new int[cols];
        for (int col = 0; col < cols; col++) {
            int size = ("%+d").formatted(Integer.toUnsignedLong(deserializer.apply(col))).length();
            if (size > colWidths[col]) {
                colWidths[col] = size;
            }
        }

        for (int col = 0; col < cols; col++) {
            String value = ("%+" + colWidths[col] + "d").formatted(Integer.toUnsignedLong(deserializer.apply(col)));
            matrix.append(value).append(", ");
        }
        matrix.replace(matrix.length() - 2, matrix.length(), "]");
        return matrix.toString();
    }

    //</editor-fold>

    private void openShaderButton(int type) {
        boolean disabled = this.isShaderInvalid() || !this.selectedProgram.shaderTypes.contains(type);
        ImGui.beginDisabled(disabled);

        if (disabled) {
            ImGui.pushStyleColor(ImGuiCol.Button, ImGui.getColorU32(ImGuiCol.FrameBg));
        }

        ImGui.beginDisabled();
        ImGui.button(DeviceInfoViewer.getShaderName(type).getString());
        if (ImGui.isItemHovered()) {
            ImGui.beginTooltip();
            ImGui.text("Text Editing is no longer supported in ImGui\nThis will be re-implemented in a future release");
            ImGui.endTooltip();
        }
        ImGui.endDisabled();

        if (disabled) {
            ImGui.popStyleColor();
        }

        ImGui.endDisabled();
    }

    @Override
    public void onShow() {
        super.onShow();
        this.reloadShaders();
    }

    @Override
    public void onHide() {
        super.onHide();
        this.shaders.clear();
    }

    @Override
    public void free() {
        super.free();
        this.selectedProgram = null;
    }

    @Override
    public void onResourceManagerReload(@NotNull ResourceManager resourceManager) {
        if (this.isOpen()) {
            this.reloadShaders();
        }
    }

    /**
     * A single shader known to the inspector.
     *
     * @param name      The name of the shader
     * @param pipeline  The RenderPearl pipeline, if known
     * @param program   The Veil program, if this is a Veil shader
     * @param glProgram The raw OpenGL program id or <code>0</code> if not known
     */
    private record ShaderEntry(Identifier name, @Nullable RenderPipeline pipeline, @Nullable ShaderProgram program, int glProgram) {
    }

    private record SelectedProgram(ShaderEntry entry, @Nullable CompiledRenderPipeline compiled, int glProgram, IntSet shaderTypes) {

        public static SelectedProgram create(ShaderEntry entry) {
            CompiledRenderPipeline compiled = entry.pipeline() != null ? getCompiledPipeline(entry.pipeline()) : null;
            int glProgram = entry.glProgram() > 0 ? entry.glProgram() : getGlProgram(compiled);

            IntSet shaderTypes = new IntArraySet();
            if (entry.program() != null) {
                shaderTypes.addAll(entry.program().getShaders().keySet());
            } else if (entry.pipeline() != null) {
                for (ShaderType type : entry.pipeline().getShaders().keySet()) {
                    shaderTypes.add(switch (type) {
                        case VERTEX -> GL_VERTEX_SHADER;
                        case FRAGMENT -> GL_FRAGMENT_SHADER;
                    });
                }
            } else if (glProgram > 0 && VeilRenderSystem.isOpenGl() && glIsProgram(glProgram)) {
                int[] attachedShaders = new int[glGetProgrami(glProgram, GL_ATTACHED_SHADERS)];
                glGetAttachedShaders(glProgram, null, attachedShaders);
                for (int shader : attachedShaders) {
                    shaderTypes.add(glGetShaderi(shader, GL_SHADER_TYPE));
                }
            }
            return new SelectedProgram(entry, compiled, glProgram, IntSets.unmodifiable(shaderTypes));
        }

        public boolean isShaderInvalid() {
            if (this.entry.program() != null) {
                return !this.entry.program().isValid();
            }
            if (this.entry.pipeline() != null) {
                return false;
            }
            return this.glProgram <= 0 || !VeilRenderSystem.isOpenGl() || !glIsProgram(this.glProgram);
        }
    }

    private static @Nullable CompiledRenderPipeline getCompiledPipeline(RenderPipeline pipeline) {
        try {
            return RenderSystem.getCompiledPipelineNullable(pipeline);
        } catch (Exception e) {
            Veil.LOGGER.debug("Failed to get compiled pipeline: {}", pipeline.getLocation(), e);
            return null;
        }
    }

    /**
     * Retrieves the OpenGL program id of a compiled pipeline. Always returns <code>0</code> on other backends.
     */
    private static int getGlProgram(@Nullable CompiledRenderPipeline compiled) {
        if (!VeilRenderSystem.isOpenGl()) {
            return 0;
        }
        if (compiled instanceof FrontendRenderPipeline frontend && frontend.backendRenderPipeline() instanceof GlRenderPipeline glPipeline) {
            return glPipeline.program().getProgramId();
        }
        return 0;
    }

    private enum TabSource {
        VANILLA(Component.translatable("inspector.veil.shader.source.vanilla")) {
            @Override
            public void addShaders(BiConsumer<Identifier, ShaderEntry> registry) {
                for (RenderPipeline pipeline : RenderPipelines.requiredPipelines()) {
                    registry.accept(pipeline.getLocation(), new ShaderEntry(pipeline.getLocation(), pipeline, null, 0));
                }
                for (RenderPipeline pipeline : RenderPipelines.optionalPipelines()) {
                    registry.accept(pipeline.getLocation(), new ShaderEntry(pipeline.getLocation(), pipeline, null, 0));
                }
            }
        },
        VEIL(Component.translatable("inspector.veil.shader.source.veil")) {
            @Override
            public void addShaders(BiConsumer<Identifier, ShaderEntry> registry) {
                Map<Identifier, ShaderProgram> shaders = VeilRenderSystem.renderer().getShaderManager().getShaders();
                for (ShaderProgram shader : shaders.values()) {
                    RenderPipeline pipeline;
                    try {
                        pipeline = shader.getPipeline();
                    } catch (Exception e) {
                        pipeline = null;
                    }
                    registry.accept(shader.getName(), new ShaderEntry(shader.getName(), pipeline, shader, 0));
                }
            }
        },
        IRIS(Component.translatable("inspector.veil.shader.source.iris"), () -> IrisCompat.INSTANCE != null && VeilRenderSystem.isOpenGl()) {
            @Override
            public void addShaders(BiConsumer<Identifier, ShaderEntry> registry) {
                for (Object2IntMap.Entry<Identifier> entry : IrisCompat.INSTANCE.getLoadedShaders().object2IntEntrySet()) {
                    registry.accept(entry.getKey(), new ShaderEntry(entry.getKey(), null, null, entry.getIntValue()));
                }
            }
        },
        SODIUM(Component.translatable("inspector.veil.shader.source.sodium"), () -> SodiumCompat.INSTANCE != null && VeilRenderSystem.isOpenGl()) {
            @Override
            public void addShaders(BiConsumer<Identifier, ShaderEntry> registry) {
                for (Object2IntMap.Entry<Identifier> entry : SodiumCompat.INSTANCE.getLoadedShaders().object2IntEntrySet()) {
                    registry.accept(entry.getKey(), new ShaderEntry(entry.getKey(), null, null, entry.getIntValue()));
                }
            }
        },
        OTHER(Component.translatable("inspector.veil.shader.source.unknown"), VeilRenderSystem::isOpenGl) {
            @Override
            public void addShaders(BiConsumer<Identifier, ShaderEntry> registry) {
                IntSet programs = new IntOpenHashSet();
                for (int i = 1; i < 10000; i++) {
                    if (glIsProgram(i)) {
                        programs.add(i);
                    }
                }

                for (TabSource value : TabSource.values()) {
                    if (value == this || !value.active.getAsBoolean()) {
                        continue;
                    }

                    value.addShaders((name, entry) -> {
                        if (entry.glProgram() > 0) {
                            programs.remove(entry.glProgram());
                        }
                    });
                }
                // Programs owned by vanilla and Veil pipelines that are already compiled
                for (RenderPipeline pipeline : RenderPipelines.requiredPipelines()) {
                    programs.remove(getGlProgram(getCompiledPipeline(pipeline)));
                }
                for (ShaderProgram shader : VeilRenderSystem.renderer().getShaderManager().getShaders().values()) {
                    try {
                        programs.remove(getGlProgram(getCompiledPipeline(shader.getPipeline())));
                    } catch (Exception ignored) {
                    }
                }

                for (int program : programs) {
                    Identifier name = Identifier.fromNamespaceAndPath("unknown", Integer.toString(program));
                    registry.accept(name, new ShaderEntry(name, null, null, program));
                }
            }
        };

        private final Component displayName;
        private final BooleanSupplier active;

        TabSource(Component displayName) {
            this(displayName, () -> true);
        }

        TabSource(Component displayName, BooleanSupplier active) {
            this.displayName = displayName;
            this.active = active;
        }

        public abstract void addShaders(BiConsumer<Identifier, ShaderEntry> registry);
    }
}
