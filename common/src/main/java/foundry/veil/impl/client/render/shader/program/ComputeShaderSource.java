package foundry.veil.impl.client.render.shader.program;

import foundry.veil.api.client.render.gpu.ComputePipeline;
import foundry.veil.api.client.render.gpu.ComputePipeline.BindingType;
import foundry.veil.api.client.render.shader.compiler.ShaderException;
import foundry.veil.api.client.render.shader.uniform.VeilUniformSource;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Descriptor names and bindings for preprocessed compute stages, in native slot order. */
record ComputeShaderSource(ComputePipeline pipeline, VeilUniformSource uniforms, List<Descriptor> descriptors, Set<String> uniformBlocks) {
    private static final Pattern RESOURCE = Pattern.compile("(?m)^\\h*((?:layout\\h*\\([^)]*\\)\\h*)?)(?:(?:readonly|writeonly|restrict|coherent|volatile)\\s+)*(uniform|buffer)\\s+(?:(?:readonly|writeonly|restrict|coherent|volatile)\\s+)*(\\w+)\\s*(\\{|(\\w+)\\s*;)");
    private static final Pattern BINDING = Pattern.compile("\\b(?:binding|set)\\s*=\\s*\\d+\\s*,?\\s*");

    static ComputeShaderSource compile(Identifier name, String source) throws ShaderException {
        var uniforms = VeilUniformSource.process(PipelineShaderSource.versionAtLeast(source, 430), null);
        Matcher matcher = RESOURCE.matcher(uniforms.vertex());
        var descriptors = new ArrayList<Descriptor>();
        var uniformBlocks = new HashSet<String>();
        var rewritten = new StringBuilder();
        while (matcher.find()) {
            BindingType type;
            String resource;
            if ("{".equals(matcher.group(4))) {
                type = "buffer".equals(matcher.group(2)) ? BindingType.STORAGE_BUFFER : BindingType.UNIFORM_BUFFER;
                resource = matcher.group(3);
                if (type == BindingType.UNIFORM_BUFFER && !VeilUniformSource.BLOCK_NAME.equals(resource)) {
                    uniformBlocks.add(resource);
                }
            } else if (matcher.group(3).matches("[iu]?image2D")) {
                type = BindingType.STORAGE_IMAGE;
                resource = matcher.group(5);
            } else {
                throw new ShaderException("Unsupported compute resource " + matcher.group(3) + " " + matcher.group(5));
            }
            String qualifier = matcher.group(1).trim();
            if (!qualifier.isEmpty()) {
                qualifier = BINDING.matcher(qualifier.substring(qualifier.indexOf('(') + 1, qualifier.lastIndexOf(')')))
                        .replaceAll("").strip().replaceAll(",\\s*$", "");
            }
            if (qualifier.isEmpty()) {
                qualifier = type == BindingType.UNIFORM_BUFFER ? "std140" : type == BindingType.STORAGE_BUFFER ? "std430" : "";
            }
            String layout = "layout(binding = " + descriptors.size() + (qualifier.isEmpty() ? "" : ", " + qualifier) + ") ";
            descriptors.add(new Descriptor(resource, type));
            String declaration = matcher.group().stripLeading();
            declaration = declaration.substring(matcher.group(1).stripLeading().length());
            matcher.appendReplacement(rewritten, Matcher.quoteReplacement(layout + declaration));
        }
        matcher.appendTail(rewritten);
        ComputePipeline pipeline = ComputePipeline.compile(name, rewritten.toString(), descriptors.stream().map(Descriptor::type).toList());
        return new ComputeShaderSource(pipeline, uniforms, List.copyOf(descriptors), Set.copyOf(uniformBlocks));
    }

    record Descriptor(String name, BindingType type) {
    }
}
