package foundry.veil.api.resource;

import com.mojang.serialization.Lifecycle;
import foundry.veil.mixin.registry.accessor.RegistryDataAccessor;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.RegistryLoadTask;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceManagerRegistryLoadTask;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

/**
 * Allows the creation of normal vanilla dynamic registries. They can be created client or server side depending on the use case.
 *
 * @author Ocelot
 * @since 1.0.0
 */
public class VeilDynamicRegistry {

    private static final ScopedValue<ResourceKey<? extends Registry<?>>> LOADING = ScopedValue.newInstance();

    /** A safe initial snapshot for clients that query a registry before the first successful reload. */
    @ApiStatus.Internal
    public static RegistryAccess emptyRegistries(Collection<RegistryDataLoader.RegistryData<?>> registries) {
        return new RegistryAccess.ImmutableRegistryAccess(registries.stream()
                .map(data -> new MappedRegistry<>(data.key(), Lifecycle.stable()))
                .toList()).freeze();
    }

    /**
     * Loads the specified registries from the normal registry folder.
     *
     * @param resourceManager The manager for all resources
     * @param registries      The registries to load
     * @param executor        The executor to load all registries on
     * @return All loaded registries and their errors
     */
    public static CompletableFuture<Data> loadRegistries(ResourceManager resourceManager, Collection<RegistryDataLoader.RegistryData<?>> registries, Executor executor) {
        Map<ResourceKey<?>, Exception> errors = new ConcurrentHashMap<>();
        List<RegistryLoadTask<?>> tasks = registries.stream()
                .<RegistryLoadTask<?>>map(data -> new LoadTask<>(data, errors, resourceManager))
                .toList();
        RegistryOps.RegistryInfoLookup context = RegistryDataAccessor.invokeCreateContext(List.of(), tasks);
        CompletableFuture<?>[] loads = tasks.stream().map(task -> task.load(context, executor)).toArray(CompletableFuture[]::new);
        return CompletableFuture.allOf(loads).thenApplyAsync(unused -> {
            // No registry may freeze while another decoder can still request forward references.
            long frozen = tasks.stream().filter(task -> task.freezeRegistry(errors)).count();
            // A malformed entry can be skipped. A broken registry cannot: even validators may
            // follow references into it. Don't validate or publish a partially frozen group.
            if (frozen != tasks.size()) {
                return new Data(RegistryAccess.EMPTY, Map.copyOf(errors));
            }
            List<? extends Registry<?>> validated = tasks.stream().flatMap(task -> task.validateRegistry(errors).stream()).toList();
            RegistryAccess access = validated.size() == tasks.size() ? new RegistryAccess.ImmutableRegistryAccess(validated).freeze() : RegistryAccess.EMPTY;
            return new Data(access, Map.copyOf(errors));
        }, executor);
    }

    private static final class LoadTask<T> extends ResourceManagerRegistryLoadTask<T> {
        private LoadTask(RegistryDataLoader.RegistryData<T> data, Map<ResourceKey<?>, Exception> errors, ResourceManager resources) {
            super(data, Lifecycle.stable(), errors, resources);
        }

        @Override
        public CompletableFuture<?> load(RegistryOps.RegistryInfoLookup context, Executor executor) {
            // Elements are located in load() itself; tags are located later on an executor thread.
            ScopedValue.Carrier scope = ScopedValue.where(LOADING, this.registryKey());
            return scope.call(() -> super.load(context, command -> executor.execute(() -> scope.run(command))));
        }
    }

    /**
     * Prints all errors from loading registries into a string.
     *
     * @param errors The errors to print
     * @return The errors or <code>null</code> if there were no errors
     */
    public static @Nullable String printErrors(Map<ResourceKey<?>, Exception> errors) {
        if (errors.isEmpty()) {
            return null;
        }

        StringWriter stringWriter = new StringWriter();
        PrintWriter printWriter = new PrintWriter(stringWriter);
        Map<Identifier, Map<Identifier, Exception>> sortedErrors = errors.entrySet().stream().collect(Collectors.groupingBy(entry -> entry.getKey().registry(), Collectors.toMap(entry -> entry.getKey().identifier(), Map.Entry::getValue)));
        sortedErrors.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(registryError -> {
            printWriter.printf("%n> %d Errors in registry %s:", registryError.getValue().size(), registryError.getKey());
            registryError.getValue().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(elementError -> {
                Throwable error = elementError.getValue();
                while (error.getCause() != null) {
                    error = error.getCause();
                }
                printWriter.printf("%n>> Error in element %s: %s", elementError.getKey(), error.getMessage());
            });
        });
        printWriter.flush();
        return stringWriter.toString();
    }

    @ApiStatus.Internal
    public static boolean isLoading() {
        return LOADING.isBound();
    }

    @ApiStatus.Internal
    public static boolean isLoading(ResourceKey<? extends Registry<?>> registryKey) {
        return LOADING.isBound() && LOADING.get() == registryKey;
    }

    /**
     * Stored data about loaded dynamic registries.
     *
     * @param registryAccess The created registry access, or {@link RegistryAccess#EMPTY} if freezing or validation failed
     * @param errors         Any errors thrown while loading registries
     * @since 1.0.0
     */
    public record Data(RegistryAccess registryAccess, Map<ResourceKey<?>, Exception> errors) {
    }
}
