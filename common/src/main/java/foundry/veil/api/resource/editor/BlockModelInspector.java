package foundry.veil.api.resource.editor;

import com.mojang.blaze3d.platform.Transparency;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import foundry.imgui.api.ImGuiMC;
import foundry.imgui.api.ImGuiTextureProvider;
import foundry.veil.Veil;
import foundry.veil.api.client.imgui.VeilImGuiUtil;
import foundry.veil.api.client.render.vertex.VertexArray;
import foundry.veil.api.resource.VeilEditorEnvironment;
import foundry.veil.api.resource.VeilResourceInfo;
import foundry.veil.api.resource.VeilResourceManager;
import foundry.veil.api.resource.type.BlockModelResource;
import foundry.veil.impl.client.imgui.ImGuiPreviewRenderer;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.cuboid.*;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.UnbakedGeometry;
import net.minecraft.client.resources.model.sprite.AtlasManager;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.joml.*;

import java.io.Reader;
import java.lang.Math;
import java.util.*;

/**
 * Viewer for block models
 *
 * @author ryanhcode
 */
@ApiStatus.Internal
public class BlockModelInspector implements ResourceFileEditor<BlockModelResource> {

    private static final Component TITLE = Component.translatable("inspector.veil.block_model.title");
    private static final FileToIdConverter MODEL_LISTER = FileToIdConverter.json("models");
    private static final int MAX_PARENT_DEPTH = 32;
    private static final PoseStack.Pose POSE = new PoseStack().last();
    private static final QuadInstance QUAD_INSTANCE = new QuadInstance();
    private static final ModelBaker.Interner INTERNER = new ModelBaker.Interner() {
        @Override
        public Vector3fc vector(Vector3fc vector) {
            return vector;
        }

        @Override
        public BakedQuad.MaterialInfo materialInfo(BakedQuad.MaterialInfo material) {
            return material;
        }
    };

    private final ImBoolean open;
    private final VeilResourceManager resourceManager;
    private final BlockModelResource resource;

    private ObjectArrayList<BakedQuad> quads;
    private final Map<RenderType, VertexArray> meshes;
    private boolean meshesDirty;

    public BlockModelInspector(VeilEditorEnvironment environment, BlockModelResource resource) {
        this.open = new ImBoolean(true);
        this.resourceManager = environment.getResourceManager();
        this.resource = resource;
        this.meshes = new LinkedHashMap<>();
        this.loadFromDisk();
    }

    @Override
    public void render() {
        if (this.resource == null || !this.open.get()) {
            return;
        }

        VeilResourceInfo resourceInfo = this.resource.resourceInfo();

        ImGui.setNextWindowSizeConstraints(256.0F, 256.0F, Float.MAX_VALUE, Float.MAX_VALUE);
        ImGui.setNextWindowSize(256.0F, 256.0F, ImGuiCond.Once);
        if (ImGui.begin(TITLE.getString() + "###model_editor_" + resourceInfo.fileName(), this.open, ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoSavedSettings)) {
            VeilImGuiUtil.resourceLocation(resourceInfo.location());
            int desiredWidth = ((int) ImGui.getContentRegionAvailX() - 2) * 2;
            int desiredHeight = ((int) ImGui.getContentRegionAvailY() - 2) * 2;

            if (desiredWidth <= 0 || desiredHeight <= 0) {
                ImGui.end();
                return;
            }

            if (this.meshesDirty) {
                this.meshesDirty = false;
                this.rebuildMeshes();
            }

            ImGuiTextureProvider texture = VeilImGuiUtil.renderArea(desiredWidth, desiredHeight, fbo -> {
                double time = ImGui.getTime();
                double yaw = Math.toRadians(time * 45.0);
                double pitch = Math.toRadians(30.0);

                Quaterniond cameraOrientation = new Quaterniond().rotateX(pitch).rotateY(yaw);
                Vector3d cameraPos = cameraOrientation.transformInverse(new Vector3d(0.0, 0.0, 2.8)).add(0.5, 0.5, 0.5);

                Matrix4f viewMatrix = new Matrix4f().rotate(new Quaternionf(cameraOrientation)).translate((float) -cameraPos.x, (float) -cameraPos.y, (float) -cameraPos.z);

                float aspect = (float) desiredWidth / (float) desiredHeight;
                Matrix4f projMat = ImGuiPreviewRenderer.perspective((float) Math.toRadians(40.0), aspect, 0.3f, 1000.0f);

                for (Map.Entry<RenderType, VertexArray> entry : this.meshes.entrySet()) {
                    ImGuiPreviewRenderer.draw(entry.getValue(), entry.getKey(), viewMatrix, projMat);
                }
            });

            if (ImGui.beginChild("3D View", desiredWidth / 2.0F + 2, desiredHeight / 2.0F + 2, false, ImGuiWindowFlags.NoScrollbar)) {
                ImGuiMC.imageWithBg(texture, desiredWidth / 2.0F, desiredHeight / 2.0F, 0, 1, 1, 0, 1.0F, 1.0F, 1.0F, 0.1F, 1.0F, 1.0F, 1.0F, 1.0F);
            }
            ImGui.endChild();
        }
        ImGui.end();
    }

    private void freeMeshes() {
        this.meshes.values().forEach(VertexArray::free);
        this.meshes.clear();
    }

    private void rebuildMeshes() {
        RenderSystem.assertOnRenderThread();
        this.freeMeshes();

        // Opaque geometry first, translucent last
        Map<RenderType, List<BakedQuad>> grouped = new LinkedHashMap<>();
        this.quads.stream()
                .sorted(Comparator.comparing(quad -> quad.materialInfo().layer().translucent()))
                .forEach(quad -> grouped.computeIfAbsent(quad.materialInfo().itemRenderType(), unused -> new ArrayList<>()).add(quad));

        for (Map.Entry<RenderType, List<BakedQuad>> entry : grouped.entrySet()) {
            RenderType renderType = entry.getKey();
            try (ByteBufferBuilder buffer = new ByteBufferBuilder(renderType.format().getVertexSize() * 4 * entry.getValue().size())) {
                BufferBuilder builder = new BufferBuilder(buffer, renderType.primitiveTopology(), renderType.format());
                for (BakedQuad quad : entry.getValue()) {
                    builder.putBakedQuad(POSE, quad, QUAD_INSTANCE);
                }

                MeshData data = builder.build();
                if (data != null) {
                    VertexArray mesh = VertexArray.create();
                    mesh.upload(data, VertexArray.DrawUsage.STATIC);
                    this.meshes.put(renderType, mesh);
                }
            }
        }
    }

    @Override
    public boolean isClosed() {
        return !this.open.get();
    }

    @Override
    public BlockModelResource getResource() {
        return this.resource;
    }

    private static CuboidModel loadModel(ResourceManager resourceManager, Identifier location) {
        try (Reader reader = resourceManager.openAsReader(MODEL_LISTER.idToFile(location))) {
            return CuboidModel.fromStream(reader);
        } catch (Exception e) {
            Veil.LOGGER.error("Failed to load parent block model: {}", location, e);
            return null;
        }
    }

    private static Material.Baked resolveMaterial(TextureSlots slots, String reference) {
        AtlasManager atlasManager = Minecraft.getInstance().getAtlasManager();
        Material material = slots.getMaterial(reference);
        if (material != null && !material.sprite().equals(MissingTextureAtlasSprite.getLocation())) {
            // Same lookup order as vanilla: item atlas first, then the block atlas
            for (Identifier atlasId : new Identifier[]{TextureAtlas.LOCATION_ITEMS, TextureAtlas.LOCATION_BLOCKS}) {
                TextureAtlas atlas = atlasManager.getAtlasOrThrow(atlasId);
                TextureAtlasSprite sprite = atlas.getSprite(material.sprite());
                if (sprite != atlas.missingSprite()) {
                    return new Material.Baked(sprite, material.forceTranslucent());
                }
            }
        }
        return new Material.Baked(atlasManager.getAtlasOrThrow(TextureAtlas.LOCATION_BLOCKS).missingSprite(), material != null && material.forceTranslucent());
    }

    private static Transparency computeTransparency(Material.Baked material, CuboidFace.UVs uvs) {
        if (material.forceTranslucent()) {
            return Transparency.TRANSLUCENT;
        }
        return material.sprite().contents().computeTransparency(
                Math.min(uvs.minU(), uvs.maxU()) / 16.0F,
                Math.min(uvs.minV(), uvs.maxV()) / 16.0F,
                Math.max(uvs.minU(), uvs.maxU()) / 16.0F,
                Math.max(uvs.minV(), uvs.maxV()) / 16.0F);
    }

    private static CuboidFace.UVs defaultFaceUV(Vector3fc from, Vector3fc to, Direction facing) {
        return switch (facing) {
            case DOWN -> new CuboidFace.UVs(from.x(), 16.0F - to.z(), to.x(), 16.0F - from.z());
            case UP -> new CuboidFace.UVs(from.x(), from.z(), to.x(), to.z());
            case NORTH -> new CuboidFace.UVs(16.0F - to.x(), 16.0F - to.y(), 16.0F - from.x(), 16.0F - from.y());
            case SOUTH -> new CuboidFace.UVs(from.x(), 16.0F - to.y(), to.x(), 16.0F - from.y());
            case WEST -> new CuboidFace.UVs(from.z(), 16.0F - to.y(), to.z(), 16.0F - from.y());
            case EAST -> new CuboidFace.UVs(16.0F - to.z(), 16.0F - to.y(), 16.0F - from.z(), 16.0F - from.y());
        };
    }

    @Override
    public void loadFromDisk() {
        Minecraft client = Minecraft.getInstance();
        this.quads = new ObjectArrayList<>();
        this.meshesDirty = true;

        try (Reader reader = this.resource.resourceInfo().openAsReader(this.resourceManager)) {
            CuboidModel model = CuboidModel.fromStream(reader);

            // Resolve the parent chain like ResolvedModel does
            TextureSlots.Resolver resolver = new TextureSlots.Resolver();
            UnbakedGeometry geometry = null;
            CuboidModel current = model;
            for (int depth = 0; current != null && depth < MAX_PARENT_DEPTH; depth++) {
                resolver.addLast(current.textureSlots());
                if (geometry == null) {
                    geometry = current.geometry();
                }
                Identifier parent = current.parent();
                current = parent != null ? loadModel(client.getResourceManager(), parent) : null;
            }

            Identifier location = this.resource.resourceInfo().location();
            TextureSlots slots = resolver.resolve(location::toString);
            if (!(geometry instanceof UnbakedCuboidGeometry(List<CuboidModelElement> elements))) {
                return;
            }

            for (CuboidModelElement element : elements) {
                for (Map.Entry<Direction, CuboidFace> entry : element.faces().entrySet()) {
                    Direction direction = entry.getKey();
                    CuboidFace face = entry.getValue();
                    CuboidFace.UVs uvs = face.uvs() != null ? face.uvs() : defaultFaceUV(element.from(), element.to(), direction);

                    Material.Baked material = resolveMaterial(slots, face.texture());
                    BakedQuad.MaterialInfo materialInfo = BakedQuad.MaterialInfo.of(material, computeTransparency(material, uvs), face.tintIndex(), element.shadeDirectionOverride(), element.lightEmission());
                    this.quads.add(FaceBakery.bakeQuad(INTERNER, element.from(), element.to(), uvs, face.rotation(), materialInfo, direction, BlockModelRotation.IDENTITY, element.rotation()));
                }
            }
        } catch (Exception e) {
            Veil.LOGGER.error("Failed to load block model", e);
        }
    }

    @Override
    public void close() {
        ResourceFileEditor.super.close();
        this.freeMeshes();
    }
}
