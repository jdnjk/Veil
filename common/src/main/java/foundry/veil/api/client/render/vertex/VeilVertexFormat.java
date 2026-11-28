package foundry.veil.api.client.render.vertex;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;

public class VeilVertexFormat {

    /**
     * Skin mesh vertex data.
     * <br>
     * In 26.3 the vertex element type/usage enums are gone and every element is described by a
     * {@link GpuFormat}. The formats below mirror the vanilla {@link DefaultVertexFormat} equivalents so the
     * semantics ({@code Position}, {@code Color}, {@code UV0}, ...) are still supplied by the element name.
     */
    public static final VertexFormat SKINNED_MESH = VertexFormat.builder(0)
            .addAttribute(DefaultVertexFormat.POSITION_SEMANTIC_NAME, GpuFormat.RGB32_FLOAT)
            .addAttribute(DefaultVertexFormat.COLOR_SEMANTIC_NAME, GpuFormat.RGBA8_UNORM)
            .addAttribute(DefaultVertexFormat.UV0_SEMANTIC_NAME, GpuFormat.RG32_FLOAT) // texture coordinates
            .addAttribute(DefaultVertexFormat.UV1_SEMANTIC_NAME, GpuFormat.RG16_SINT) // lightmap coordinates
            .addAttribute(DefaultVertexFormat.UV2_SEMANTIC_NAME, GpuFormat.RG16_SINT) // overlay coordinates
            .addAttribute(DefaultVertexFormat.NORMAL_SEMANTIC_NAME, GpuFormat.RGBA8_SNORM)
            // 2 bytes of bone index + 2 bytes padding so the vertex size stays 4 byte aligned, as required by VertexFormat
            .addAttribute("BoneIndex", 4, GpuFormat.R16_UINT)
            .build();
    /** Contains all shell attributes including normals and overlay UVs; 26.3's terrain BLOCK omits both. */
    public static final VertexFormat FLARE_SHELL = DefaultVertexFormat.ENTITY;

    public static final VertexFormat QUASAR_PARTICLE = VertexFormat.builder(0)
            .addAttribute(DefaultVertexFormat.POSITION_SEMANTIC_NAME, GpuFormat.RGB32_FLOAT)
            .addAttribute(DefaultVertexFormat.NORMAL_SEMANTIC_NAME, GpuFormat.RGBA8_SNORM)
            .build();

    /**
     * The bone index element of {@link #SKINNED_MESH}.
     * <br>
     * XXX: Since 26.3 there is no global element registry anymore, so this is no longer a newly registered element but
     * the element instance used by {@link #SKINNED_MESH}.
     */
    public static final VertexFormatElement BONE_INDEX = SKINNED_MESH.getElement("BoneIndex");
}
