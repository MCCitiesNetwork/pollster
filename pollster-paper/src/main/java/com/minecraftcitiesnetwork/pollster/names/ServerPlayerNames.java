package com.minecraftcitiesnetwork.pollster.names;

import org.bukkit.Server;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * Names from the server's own user cache. {@code getOfflinePlayer(UUID)} never asks Mojang, but it
 * may read player data from disk, so it runs on the given executor rather than the main thread.
 */
public final class ServerPlayerNames implements PlayerNames {

    private final Server server;
    private final Executor io;

    public ServerPlayerNames(@NotNull Server server, @NotNull Executor io) {
        this.server = server;
        this.io = io;
    }

    /**
     * One task per player, so the disk reads for players who are not cached overlap rather than
     * queue. Never fails: a name that cannot be looked up, or an executor that refuses the work,
     * leaves that name unknown.
     */
    @Override
    public @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> ids) {
        Map<UUID, CompletableFuture<Optional<String>>> lookups = new HashMap<>();
        for (UUID id : ids) {
            lookups.put(id, lookupAsync(id));
        }
        return CompletableFuture.allOf(lookups.values().toArray(CompletableFuture[]::new)).thenApply(done -> {
            Map<UUID, Optional<String>> names = new HashMap<>();
            lookups.forEach((id, name) -> names.put(id, name.join()));
            return names;
        });
    }

    private CompletableFuture<Optional<String>> lookupAsync(UUID id) {
        try {
            return CompletableFuture.supplyAsync(() -> lookup(id), this.io)
                    .exceptionally(error -> Optional.empty());
        } catch (RejectedExecutionException e) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
    }

    private Optional<String> lookup(UUID id) {
        try {
            return Optional.ofNullable(this.server.getOfflinePlayer(id).getName());
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
