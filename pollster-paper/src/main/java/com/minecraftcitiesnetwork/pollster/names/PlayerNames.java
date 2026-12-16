package com.minecraftcitiesnetwork.pollster.names;

import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Looks up player names by UUID. Pollster stores only UUIDs, so names are resolved when a report
 * is built and always show the player's current name.
 */
public interface PlayerNames {

    /**
     * Empty when a name is unknown; an id may be missing from the map. Completes on any thread, and may
     * fail or throw: the caller falls back to unknown names and logs why.
     */
    @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> ids);
}
