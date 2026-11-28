package foundry.veil.api.client.render.framebuffer;

import foundry.veil.Veil;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Tracks Veil's logical targets; viewport and attachments are established by each render pass.
 */
public final class FramebufferStack {

    private static final Deque<State> STACK = new ArrayDeque<>();
    private static @Nullable AdvancedFbo read;
    private static @Nullable AdvancedFbo draw;

    private FramebufferStack() {
    }

    static void setRead(@Nullable AdvancedFbo framebuffer) {
        read = framebuffer;
    }

    static void setDraw(@Nullable AdvancedFbo framebuffer) {
        draw = framebuffer;
    }

    public static AdvancedFbo getReadFramebuffer() {
        return read != null ? read : AdvancedFbo.getMainFramebuffer();
    }

    public static AdvancedFbo getDrawFramebuffer() {
        return draw != null ? draw : AdvancedFbo.getMainFramebuffer();
    }

    public static void push(@Nullable Identifier name) {
        STACK.push(new State(read, draw, name));
    }

    public static void pop(@Nullable Identifier name) {
        State previous = STACK.peek();
        if (previous == null) {
            Veil.LOGGER.error("Popped empty framebuffer stack ({})", name);
            AdvancedFbo.unbind();
            return;
        }
        if (!java.util.Objects.equals(previous.name, name)) {
            throw new IllegalStateException("Expected to pop " + previous.name + ", got " + name);
        }
        STACK.pop();
        read = previous.read;
        draw = previous.draw;
    }

    public static void clear() {
        STACK.clear();
        AdvancedFbo.unbind();
    }

    public static boolean isEmpty() {
        return STACK.isEmpty();
    }

    private record State(@Nullable AdvancedFbo read, @Nullable AdvancedFbo draw, @Nullable Identifier name) {
    }
}
