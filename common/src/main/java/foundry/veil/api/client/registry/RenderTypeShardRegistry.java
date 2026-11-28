package foundry.veil.api.client.registry;

import net.minecraft.client.renderer.rendertype.RenderType;
import org.jetbrains.annotations.ApiStatus;

import java.util.*;
import java.util.function.Predicate;

/**
 * <p>This allows custom render type shards to be registered. This allows custom code to be run for the setup and clear state of any render type.
 * {@link RenderTypeShardRegistry#addGenericShard(Predicate, Shard...)} also allows arbitrary injection into any render type.</p>
 * <p><strong>This should be called during mod construction/init.</strong></p>
 *
 * <p>Minecraft 26.3 removed {@code RenderStateShard} and {@code CompositeRenderType}. Render types are now an immutable
 * pipeline plus a render setup, so Veil keeps its own list of {@link Shard shards} per render type. The shards of a
 * render type are resolved lazily the first time they are requested and are run by
 * {@link #setupRenderState(RenderType)} and {@link #clearRenderState(RenderType)} around draws of that render type.</p>
 *
 * @author Ocelot
 */
public final class RenderTypeShardRegistry {

    private static final Map<String, List<Shard>> SHARDS = new HashMap<>();
    private static final Map<RenderType, List<Shard>> SPECIFIC_SHARDS = new WeakHashMap<>();
    private static final List<GenericShard> GENERIC_SHARDS = new ArrayList<>();
    private static final Map<RenderType, List<Shard>> RESOLVED = new WeakHashMap<>();

    private RenderTypeShardRegistry() {
    }

    /**
     * Registers a render stage. The specified shards will only be added to the specific render type.
     *
     * @param renderType The render type to add the stage to
     * @param shards     The shards to add to the render type
     */
    public static synchronized void addShard(RenderType renderType, Shard... shards) {
        if (shards.length == 0) {
            return;
        }
        SPECIFIC_SHARDS.computeIfAbsent(renderType, unused -> new ArrayList<>()).addAll(Arrays.asList(shards));
        RESOLVED.remove(renderType);
    }

    /**
     * Registers a render stage. The specified shards will be added to all render types with the specified name.
     *
     * @param name   The name of the render type to add the stage to
     * @param shards The shards to add to all matching render types
     */
    public static synchronized void addShard(String name, Shard... shards) {
        if (shards.length == 0) {
            throw new IllegalArgumentException("No shards provided");
        }
        SHARDS.computeIfAbsent(name, unused -> new ArrayList<>()).addAll(Arrays.asList(shards));
        RESOLVED.clear();
    }

    /**
     * Registers a render stage. The specified shards will be added to all render types that match the specified filter.
     *
     * @param filter The filter for what render types to add the stage to
     * @param shards The shards to add to all matching render types
     */
    public static synchronized void addGenericShard(Predicate<RenderType> filter, Shard... shards) {
        if (shards.length == 0) {
            throw new IllegalArgumentException("No shards provided");
        }
        GENERIC_SHARDS.add(new GenericShard(filter, shards));
        RESOLVED.clear();
    }

    /**
     * Retrieves the name a render type was created with.
     *
     * @param renderType The render type to get the name of
     * @return The name passed into {@link RenderType#create}
     */
    public static String getName(RenderType renderType) {
        // RenderType#toString is "RenderType[" + name + ":" + RenderSetup#toString + "]"
        String value = renderType.toString();
        int start = value.startsWith("RenderType[") ? "RenderType[".length() : 0;
        int end = value.lastIndexOf(":RenderSetup[");
        return end > start ? value.substring(start, end) : value;
    }

    // Implementation

    /**
     * Retrieves all shards registered for the specified render type.
     *
     * @param renderType The render type to get shards for
     * @return All shards to run for that render type
     */
    @ApiStatus.Internal
    public static synchronized List<Shard> getShards(RenderType renderType) {
        List<Shard> resolved = RESOLVED.get(renderType);
        if (resolved != null) {
            return resolved;
        }

        List<Shard> shards = new ArrayList<>();
        List<Shard> named = SHARDS.get(getName(renderType));
        if (named != null) {
            shards.addAll(named);
        }
        List<Shard> specific = SPECIFIC_SHARDS.get(renderType);
        if (specific != null) {
            shards.addAll(specific);
        }
        for (GenericShard stage : GENERIC_SHARDS) {
            if (stage.filter.test(renderType)) {
                shards.addAll(Arrays.asList(stage.shards));
            }
        }

        resolved = shards.isEmpty() ? List.of() : List.copyOf(shards);
        RESOLVED.put(renderType, resolved);
        return resolved;
    }

    /**
     * Runs the setup state of all shards registered for the specified render type.
     * Must be paired with {@link #clearRenderState(RenderType)}.
     *
     * @param renderType The render type about to be drawn
     */
    @ApiStatus.Internal
    public static void setupRenderState(RenderType renderType) {
        for (Shard shard : getShards(renderType)) {
            shard.setupRenderState();
        }
    }

    /**
     * Runs the clear state of all shards registered for the specified render type in reverse order.
     *
     * @param renderType The render type that was drawn
     */
    @ApiStatus.Internal
    public static void clearRenderState(RenderType renderType) {
        List<Shard> shards = getShards(renderType);
        for (int i = shards.size() - 1; i >= 0; i--) {
            shards.get(i).clearRenderState();
        }
    }

    /**
     * Pre-resolves the shards of the specified render type.
     *
     * @param renderType The render type that was created
     */
    @ApiStatus.Internal
    public static void inject(RenderType renderType) {
        getShards(renderType);
    }

    /**
     * Custom code to run before and after a render type draws.
     *
     * @since 26.3
     */
    public interface Shard {

        /**
         * Called before the render type is drawn.
         */
        void setupRenderState();

        /**
         * Called after the render type is drawn.
         */
        void clearRenderState();

        /**
         * Creates a shard from two callbacks.
         *
         * @param setup The setup callback
         * @param clear The clear callback
         * @return A new shard
         */
        static Shard of(Runnable setup, Runnable clear) {
            Objects.requireNonNull(setup, "setup");
            Objects.requireNonNull(clear, "clear");
            return new Shard() {
                @Override
                public void setupRenderState() {
                    setup.run();
                }

                @Override
                public void clearRenderState() {
                    clear.run();
                }
            };
        }
    }

    private record GenericShard(Predicate<RenderType> filter, Shard[] shards) {
    }
}
