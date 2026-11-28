package foundry.veil.impl.client.render.shader.program;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import foundry.veil.api.client.render.shader.compiler.CompiledShader;
import foundry.veil.api.client.render.shader.compiler.ShaderException;
import foundry.veil.api.client.render.shader.uniform.VeilUniformSource;
import foundry.veil.api.client.util.VertexFormatCodec;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.lwjgl.opengl.GL20C.GL_VERTEX_SHADER;
import static org.lwjgl.opengl.GL20C.GL_FRAGMENT_SHADER;
import static org.lwjgl.opengl.GL32C.GL_GEOMETRY_SHADER;
import static org.lwjgl.opengl.GL40C.GL_TESS_CONTROL_SHADER;
import static org.lwjgl.opengl.GL40C.GL_TESS_EVALUATION_SHADER;

/** Linked Veil stages and their shared uniform layout. */
final class PipelineShaderSource implements ShaderSource {
    private static final Pattern VERSION = Pattern.compile("(?m)^#version\\h+(\\d+).*$");
    // The input is the pretty-printed output of the Veil GLSL processor (no comments or unexpanded imports).
    private static final Pattern IO = Pattern.compile("(?m)^\\h*((?:layout\\s*\\([^)]*\\)\\s*)?)(?:(?:flat|smooth|noperspective|centroid|invariant|patch)\\s+)*(in|out)\\s+(\\w+)\\s+(\\w+)\\s*(?:\\[\\s*(\\d*)\\s*])?\\s*;");
    private static final Pattern LOCATION = Pattern.compile("\\blocation\\s*=\\s*(\\d+)");
    private static final Pattern UNIFORM_BLOCK = Pattern.compile("\\buniform\\s+(\\w+)\\s*\\{");
    private static final Pattern STORAGE_BLOCK = Pattern.compile("\\bbuffer\\s+\\w+\\s*\\{");
    private static final Pattern STORAGE_IMAGE = Pattern.compile("\\buniform\\s+(?:(?:readonly|writeonly|restrict|coherent|volatile)\\s+)*[iu]?image\\w+\\b");
    private static final Pattern MATRIX = Pattern.compile("(d?)mat([234])(?:x([234]))?");
    private static final Pattern VECTOR = Pattern.compile("([iud]?)vec([234])");
    private static final Pattern GEOMETRY_INPUT = Pattern.compile("\\blayout\\s*\\(\\s*(points|lines|triangles|lines_adjacency|triangles_adjacency)\\s*\\)\\s*in\\s*;");
    private static final int[] STAGES = {GL_VERTEX_SHADER, GL_TESS_CONTROL_SHADER, GL_TESS_EVALUATION_SHADER, GL_GEOMETRY_SHADER, GL_FRAGMENT_SHADER};

    final Identifier vertexId, fragmentId;
    final VeilUniformSource source;
    final @Nullable VertexFormat inferredFormat;
    final Map<Integer, String> extendedStages;
    final PrimitiveTopology defaultTopology;
    final Set<String> externalBlocks = new LinkedHashSet<>();

    PipelineShaderSource(Identifier id, Int2ObjectMap<CompiledShader> stages) throws ShaderException {
        var vertex = stages.get(GL_VERTEX_SHADER);
        var fragment = stages.get(GL_FRAGMENT_SHADER);
        this.vertexId = Objects.requireNonNullElse(vertex.sourceFile(), id);
        this.fragmentId = Objects.requireNonNullElse(fragment.sourceFile(), id);
        var sources = new LinkedHashMap<Integer, String>();
        for (int stage : STAGES) {
            var compiled = stages.get(stage);
            if (compiled != null) sources.put(stage, dialect(compiled.sourceCode()));
        }
        var slots = new Slots[sources.size() + 1];
        Arrays.setAll(slots, index -> new Slots());
        int index = 0;
        for (var entry : sources.entrySet()) {
            reserve(entry.getKey(), entry.getValue(), slots[index], slots[index + 1]);
            index++;
        }
        index = 0;
        for (var entry : sources.entrySet()) {
            var stage = addLocations(entry.getKey(), entry.getValue(), slots[index], slots[index + 1]);
            entry.setValue(stage);
            index++;
        }
        boolean storage = false;
        for (String stage : sources.values()) {
            Matcher matcher = UNIFORM_BLOCK.matcher(stage);
            while (matcher.find()) this.externalBlocks.add(matcher.group(1));
            storage |= STORAGE_BLOCK.matcher(stage).find() || STORAGE_IMAGE.matcher(stage).find();
        }
        this.inferredFormat = inferVertexBinding(sources.get(GL_VERTEX_SHADER));
        String geometry = sources.get(GL_GEOMETRY_SHADER);
        this.defaultTopology = geometry != null && !sources.containsKey(GL_TESS_EVALUATION_SHADER) ? geometryTopology(geometry) : PrimitiveTopology.TRIANGLES;
        if (sources.size() == 2 && !storage) {
            this.source = VeilUniformSource.process(sources.get(GL_VERTEX_SHADER), sources.get(GL_FRAGMENT_SHADER));
            this.extendedStages = Map.of();
        } else {
            this.source = VeilUniformSource.processStages(sources);
            this.extendedStages = Collections.unmodifiableMap(sources);
        }
    }

    private static PrimitiveTopology geometryTopology(String geometry) throws ShaderException {
        Matcher input = GEOMETRY_INPUT.matcher(geometry);
        if (!input.find()) throw new ShaderException("Geometry shader must declare its input primitive");
        return switch (input.group(1)) {
            case "points" -> PrimitiveTopology.POINTS;
            case "lines" -> PrimitiveTopology.DEBUG_LINES;
            case "triangles" -> PrimitiveTopology.TRIANGLES;
            default -> throw new ShaderException("RenderPearl meshes cannot supply adjacency primitives: " + input.group(1));
        };
    }

    private static String dialect(String source) {
        return versionAtLeast(source, 450).replaceAll("\\bgl_VertexID\\b", "gl_VertexIndex").replaceAll("\\bgl_InstanceID\\b", "gl_InstanceIndex");
    }

    static String versionAtLeast(String source, int minimum) {
        Matcher version = VERSION.matcher(source);
        if (!version.find()) return "#version " + minimum + "\n" + source;
        return Integer.parseInt(version.group(1)) < minimum ? version.replaceFirst("#version " + minimum) : source;
    }

    private static void reserve(int stageType, String stage, Slots inputs, Slots outputs) {
        Matcher field = IO.matcher(stage);
        while (field.find()) {
            Matcher location = LOCATION.matcher(field.group(1));
            if (location.find()) {
                Slots slots = field.group(2).equals("in") ? inputs : outputs;
                int pos = Integer.parseInt(location.group(1));
                slots.named.put(field.group(4), pos);
                slots.used.set(pos, Math.addExact(pos, width(stageType, field)));
            }
        }
    }

    private static String addLocations(int stageType, String stage, Slots inputs, Slots outputs) {
        return IO.matcher(stage).replaceAll(field -> {
            if (LOCATION.matcher(field.group(1)).find()) return Matcher.quoteReplacement(field.group());
            Slots slots = field.group(2).equals("in") ? inputs : outputs;
            int pos = slots.named.computeIfAbsent(field.group(4), unused -> slots.allocate(width(stageType, field)));
            return Matcher.quoteReplacement("layout(location = " + pos + ") " + field.group());
        });
    }

    private static int width(int stageType, java.util.regex.MatchResult field) {
        String type = field.group(3);
        Matcher mat = MATRIX.matcher(type);
        int width = mat.matches() ? Integer.parseInt(mat.group(2)) : 1;
        if (type.startsWith("d") && (type.endsWith("3") || type.endsWith("4"))) width *= 2;
        boolean perVertexArray = !field.group().matches("(?s).*\\bpatch\\b.*")
                && (stageType == GL_TESS_CONTROL_SHADER || field.group(2).equals("in")
                && (stageType == GL_TESS_EVALUATION_SHADER || stageType == GL_GEOMETRY_SHADER));
        String length = field.group(5);
        return Math.multiplyExact(width, !perVertexArray && length != null && !length.isEmpty() ? Integer.parseInt(length) : 1);
    }

    private static final class Slots {
        final Map<String, Integer> named = new HashMap<>();
        final BitSet used = new BitSet();
        int allocate(int width) {
            int i = this.used.nextClearBit(0);
            while (this.used.nextSetBit(i) >= 0 && this.used.nextSetBit(i) < i + width) {
                i = this.used.nextClearBit(this.used.nextSetBit(i));
            }
            this.used.set(i, i + width);
            return i;
        }
    }

    private record Attribute(String name, String type, int location) {}

    private static @Nullable VertexFormat inferVertexBinding(String stage) throws ShaderException {
        List<Attribute> attrs = new ArrayList<>();
        Matcher field = IO.matcher(stage);
        while (field.find()) {
            if (!field.group(2).equals("in")) continue;
            if (field.group(5) != null) throw new ShaderException("Array vertex attribute not supported: " + field.group(4));
            Matcher location = LOCATION.matcher(field.group(1));
            if (location.find()) attrs.add(new Attribute(field.group(4), field.group(3), Integer.parseInt(location.group(1))));
        }
        if (attrs.isEmpty()) return null;
        attrs.sort(Comparator.comparingInt(Attribute::location));
        // Prefer the actual packed vanilla format over guessing byte offsets from GLSL types.
        Optional<VertexFormat> preset = VertexFormatCodec.getDefaultFormats().entrySet().stream()
                .filter(e -> attrs.stream().allMatch(a -> e.getValue().contains(a.name())))
                .min(Comparator.<Map.Entry<String, VertexFormat>>comparingInt(e -> e.getValue().getElements().size())
                        .thenComparing(e -> e.getValue().getElements().stream().map(v -> v.name()).toList().equals(attrs.stream().map(Attribute::name).toList()) ? 0 : 1)
                        .thenComparing(Map.Entry::getKey)).map(Map.Entry::getValue);
        if (preset.isPresent()) return preset.get();
        // A tightly packed default for custom programs. A draw may supply the actual packed/instanced bindings instead.
        VertexFormat.Builder builder = VertexFormat.builder(0);
        for (Attribute attr : attrs) {
            Matcher mat = MATRIX.matcher(attr.type());
            Matcher vec = VECTOR.matcher(attr.type());
            int columns = 1, components = 1;
            String base;
            if (mat.matches() && mat.group(1).isEmpty()) {
                columns = Integer.parseInt(mat.group(2));
                components = mat.group(3) != null ? Integer.parseInt(mat.group(3)) : columns;
                base = "FLOAT";
            } else if (vec.matches() && !vec.group(1).equals("d")) {
                components = Integer.parseInt(vec.group(2));
                base = switch (vec.group(1)) { case "i" -> "SINT"; case "u" -> "UINT"; default -> "FLOAT"; };
            } else {
                base = switch (attr.type()) {
                    case "float" -> "FLOAT";
                    case "int" -> "SINT";
                    case "uint" -> "UINT";
                    default -> throw new ShaderException("Unsupported vertex attribute " + attr.type() + " " + attr.name());
                };
            }
            builder.addAttribute(attr.name(), GpuFormat.valueOf("RGBA".substring(0, components) + "32_" + base), columns);
        }
        return builder.build();
    }

    @Override
    public @Nullable String getShader(Identifier id, ShaderType type) {
        return switch (type) {
            case VERTEX -> id.equals(this.vertexId) ? this.source.vertex() : null;
            case FRAGMENT -> id.equals(this.fragmentId) ? this.source.fragment() : null;
        };
    }

    @Override
    public @Nullable CachedIncludeSource getInclude(Identifier id) {
        // Veil imports are expanded by the resource-aware preprocessor before the uniform/interface transform.
        return null;
    }

    @Override
    public void close() {
        // No native includes: only immutable source strings are owned by this ShaderSource.
    }
}
