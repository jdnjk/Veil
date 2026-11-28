package foundry.veil.api.util;

import foundry.veil.Veil;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Util;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

/**
 * @author Ocelot
 */
public final class CompositeReloadListener implements PreparableReloadListener {

    private final PreparableReloadListener[] listeners;

    private CompositeReloadListener(PreparableReloadListener[] listeners) {
        this.listeners = listeners.clone();
    }

    /**
     * Creates a reload listener that waits for all listeners to complete in stages.
     *
     * @param listeners The listeners to composite together
     * @return A new listener that properly allows listeners to use barriers
     */
    public static PreparableReloadListener of(PreparableReloadListener... listeners) {
        if (listeners.length == 1) {
            return listeners[0];
        }
        return new CompositeReloadListener(listeners);
    }

    /** Runs a listener outside a pack reload, including its shared-state preparation phase. */
    public static CompletableFuture<Void> reloadStandalone(PreparableReloadListener listener, ResourceManager resources, Executor backgroundExecutor, Executor gameExecutor) {
        SharedState state = new SharedState(resources);
        listener.prepareSharedState(state);
        return listener.reload(state, backgroundExecutor, CompletableFuture::completedFuture, gameExecutor).whenComplete((unused, error) -> {
            if (error != null) {
                Veil.LOGGER.error("Failed to reload {}", listener.getName(), error);
            }
        });
    }

    @Override
    public void prepareSharedState(SharedState state) {
        for (PreparableReloadListener listener : this.listeners) {
            listener.prepareSharedState(state);
        }
    }

    @Override
    public @NotNull CompletableFuture<Void> reload(SharedState state, Executor backgroundExecutor, PreparationBarrier preparationBarrier, Executor gameExecutor) {
        // One idempotent arrival per slot, even for duplicate listeners or concurrent wait calls.
        List<CompletableFuture<Void>> arrivals = new ArrayList<>(this.listeners.length);
        for (int i = 0; i < this.listeners.length; i++) {
            arrivals.add(new CompletableFuture<>());
        }
        CompletableFuture<Void> gate = Util.sequenceFailFast(arrivals).thenCompose(unused -> preparationBarrier.wait(null));
        List<CompletableFuture<Void>> futures = new ArrayList<>(this.listeners.length + 1);
        futures.add(gate);
        for (int i = 0; i < this.listeners.length; i++) {
            CompletableFuture<Void> arrival = arrivals.get(i);
            PreparationBarrier barrier = new PreparationBarrier() {
                @Override
                public <T> CompletableFuture<T> wait(T result) {
                    arrival.complete(null);
                    return gate.thenApply(unused -> result);
                }
            };
            try {
                futures.add(this.listeners[i].reload(state, backgroundExecutor, barrier, gameExecutor).whenComplete((unused, error) -> {
                    if (error != null) {
                        arrival.completeExceptionally(error);
                        gate.completeExceptionally(error);
                    } else {
                        arrival.complete(null);
                    }
                }));
            } catch (Throwable error) {
                gate.completeExceptionally(error);
                return CompletableFuture.failedFuture(error);
            }
        }
        return Util.sequenceFailFast(futures).thenApply(unused -> null);
    }

    @Override
    public @NotNull String getName() {
        return this.listeners.length == 0 ? "EmptyListener" : "CompositeListener[" + Arrays.stream(this.listeners).map(PreparableReloadListener::getName).collect(Collectors.joining(",")) + "]";
    }
}
