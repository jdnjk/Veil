package foundry.veil.api.client.imgui;


import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import foundry.imgui.api.ImGuiMC;
import foundry.imgui.api.ImGuiTextureProvider;
import foundry.veil.Veil;
import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import foundry.veil.impl.client.imgui.AdvancedFboImGuiAreaImpl;
import foundry.veil.impl.client.imgui.ImGuiTextureViewWrapper;
import imgui.ImFont;
import imgui.ImGui;
import imgui.ImVec4;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiStyleVar;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Extra components and helpers for ImGui.
 *
 * @author ryan, Ocelot
 */
public class VeilImGuiUtil {

    public static final Identifier ICON_FONT = Veil.veilPath("remixicon");

    /**
     * Displays a (?) with a hover tooltip. Useful for example information.
     *
     * @param text The tooltip text
     */
    public static void tooltip(String text) {
        ImGui.textColored(0xFF555555, "(?)");
        if (ImGui.isItemHovered()) {
            ImGui.beginTooltip();
            ImGui.pushTextWrapPos(ImGui.getFontSize() * 35.0f);
            ImGui.textColored(0xFFFFFFFF, text);
            ImGui.popTextWrapPos();
            ImGui.endTooltip();
        }
    }

    /**
     * Sets the tooltip to the specified component
     *
     * @param text The text to render
     */
    public static void setTooltip(FormattedText text) {
        ImGui.beginTooltip();
        ImGuiMC.component(text);
        ImGui.endTooltip();
    }

    /**
     * Fully renders Minecraft text into ImGui.
     *
     * @param text The text to render
     * @deprecated Use {@link ImGuiMC#component(FormattedText)} instead
     */
    @ApiStatus.ScheduledForRemoval(inVersion = "5.0.0")
    @Deprecated
    public static void component(FormattedText text) {
        ImGuiMC.component(text);
    }

    /**
     * Fully renders wrapped Minecraft text into ImGui.
     *
     * @param text      The text to render
     * @param wrapWidth The width to wrap to
     * @deprecated Use {@link ImGuiMC#component(FormattedText, float)} instead
     */
    @ApiStatus.ScheduledForRemoval(inVersion = "5.0.0")
    @Deprecated
    public static void component(FormattedText text, float wrapWidth) {
        ImGuiMC.component(text, wrapWidth);
    }

    /**
     * Renders an icon with the remixicon font
     *
     * @param code The icon code (ex. &#xED0F;)
     */
    public static void icon(int code) {
        ImGui.pushFont(ImGuiMC.getFont(ICON_FONT, false, false), 0);
        ImGui.text("" + (char) code);
        ImGui.popFont();
    }

    /**
     * Renders an icon with the remixicon font and a color
     *
     * @param code  The icon code (ex. &#xED0F;)
     * @param color The color of the icon
     */
    public static void icon(int code, int color) {
        ImGui.pushFont(ImGuiMC.getFont(ICON_FONT, false, false), 0);
        ImGui.textColored(color, "" + (char) code);
        ImGui.popFont();
    }

    /**
     * Helper to draw centered text.
     *
     * @param text  The text to render
     * @param width The width of the area to center on
     */
    public static void textCentered(String text, float width) {
        ImGui.setCursorPosX(ImGui.getCursorPosX() + (width - ImGui.getFont().calcTextSizeAX(ImGui.getFontSize(), Float.MAX_VALUE, 0, text)) / 2);
        ImGui.text(text);
    }

    /**
     * Displays a resource location with a dimmed namespace
     *
     * @param loc The resource location
     */
    public static void resourceLocation(Identifier loc) {
        ImGui.beginGroup();
        ImGui.textColored(colorOf(loc.getNamespace()), loc.getNamespace() + ":");

        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 0, 0);
        ImGui.sameLine();
        ImGui.text(loc.getPath());
        ImGui.popStyleVar();

        ImGui.endGroup();

        if (ImGui.beginPopupContextItem("" + loc)) {
            if (ImGui.selectable("##copy_location")) {
                ImGui.setClipboardText(loc.toString());
            }

            ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 0, 0);
            ImGui.setNextItemAllowOverlap();
            ImGui.sameLine();
            VeilImGuiUtil.icon(0xEB91);
            ImGui.sameLine();
            ImGui.popStyleVar();
            ImGui.text("Copy Location");
            ImGui.endPopup();
        }
    }

    /**
     * Creates a rendering area of the specified size.
     *
     * @param width    The width of the area
     * @param height   The height of the area
     * @param renderer The renderer inside the area
     * @return A texture that can be displayed in ImGui with {@link ImGuiMC#image(ImGuiTextureProvider, float, float)}
     */
    public static ImGuiTextureProvider renderArea(int width, int height, Consumer<AdvancedFbo> renderer) {
        ImVec4 colors = ImGui.getStyle().getColors()[ImGuiCol.FrameBg];
        AdvancedFbo fbo = AdvancedFboImGuiAreaImpl.allocate(width, height);
        fbo.clear(colors.x, colors.y, colors.z, colors.w, fbo.getClearMask());
        fbo.bind(true);
        renderer.accept(fbo);
        AdvancedFbo.unbind();
        return getTexture(fbo.getColorTextureAttachment(0));
    }

    /**
     * Retrieves an ImGui texture for an arbitrary RenderPearl texture view. This works on every render backend.
     *
     * @param view The view to display
     * @return A texture that can be passed into the ImGuiMC image functions
     * @since 4.0.0
     */
    public static ImGuiTextureProvider getTexture(GpuTextureView view) {
        return getTexture(view, null);
    }

    /**
     * Retrieves an ImGui texture for an arbitrary RenderPearl texture view. This works on every render backend.
     *
     * @param view    The view to display
     * @param sampler The sampler to use or <code>null</code> to use the default nearest sampler
     * @return A texture that can be passed into the ImGuiMC image functions
     * @since 4.0.0
     */
    public static ImGuiTextureProvider getTexture(GpuTextureView view, @Nullable GpuSampler sampler) {
        return getTexture(new ImGuiTextureViewWrapper(view, sampler));
    }

    /**
     * Retrieves an ImGui texture for a Minecraft texture object.
     * <p>
     * This should be used instead of <code>ImGuiMC.getTexture</code>, since the ImGuiMC overloads reference
     * texture classes that no longer exist in 26.3. ImGuiMC mixes {@link ImGuiTextureProvider} into every
     * {@link AbstractTexture}, so this is equivalent to <code>ImGuiMC.getTexture(AbstractTexture)</code>.
     *
     * @param texture The texture to display
     * @return A texture that can be passed into the ImGuiMC image functions
     * @since 4.0.0
     */
    public static ImGuiTextureProvider getTexture(AbstractTexture texture) {
        return (ImGuiTextureProvider) (Object) texture;
    }

    /**
     * Obtains the color of the modid
     *
     * @param modid The modid to get the color of
     * @return color The color based on the hash of the modid
     */
    public static int colorOf(String modid) {
        int color = (modid.hashCode() & 0xAAAAAA) + 0x444444;

//        Color dark = new Color(0.6F, 0.6F, 0.6F);
//        Color c = new Color(0xFF | color << 8);
//        c.mix(dark, 0.35F);
//        return 0xFF | (c.rgb() & 0xFFFFFF) << 8;

        int r = (int) ((color & 0xFF) * 0.65F + 53);
        int g = (int) (((color >> 8) & 0xFF) * 0.65F + 53);
        int b = (int) (((color >> 16) & 0xFF) * 0.65F + 53);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /**
     * Retrieves the ImGui font to use for the specified Minecraft style.
     *
     * @param style The style to get the font for
     * @return The ImFont to use
     * @deprecated Use {@link ImGuiMC#getStyleFont(Style)} instead
     */
    @ApiStatus.ScheduledForRemoval(inVersion = "5.0.0")
    @Deprecated
    public static ImFont getStyleFont(Style style) {
        return ImGuiMC.getStyleFont(style);
    }

    /**
     * Retrieves the ARGB color for the specified ImGui style color.
     *
     * @param color The ImGui color index
     * @return The ARGB ImGui color
     * @deprecated Use {@link ImGuiMC#getColor(int)} instead
     */
    @ApiStatus.ScheduledForRemoval(inVersion = "5.0.0")
    @Deprecated
    public static int getColor(int color) {
        ImVec4 colors = ImGui.getStyle().getColors()[color];
        return (int) (colors.w * 255) << 24 | (int) (colors.x * 255) << 16 | (int) (colors.y * 255) << 8 | (int) (colors.z * 255);
    }

    /**
     * @return A string splitter for ImGui fonts
     * @deprecated Use {@link ImGuiMC#getStringSplitter()} instead
     */
    @ApiStatus.ScheduledForRemoval(inVersion = "5.0.0")
    @Deprecated
    public static StringSplitter getStringSplitter() {
        return ImGuiMC.getStringSplitter();
    }
}
