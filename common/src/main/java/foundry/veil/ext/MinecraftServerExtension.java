package foundry.veil.ext;

import foundry.veil.impl.TickTaskSchedulerImpl;

import org.jetbrains.annotations.Nullable;

public interface MinecraftServerExtension {

    @Nullable
    TickTaskSchedulerImpl veil$getScheduler();

    TickTaskSchedulerImpl veil$getOrCreateScheduler();
}
