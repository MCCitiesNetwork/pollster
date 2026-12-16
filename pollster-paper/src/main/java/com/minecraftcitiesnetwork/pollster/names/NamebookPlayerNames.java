package com.minecraftcitiesnetwork.pollster.names;

import com.minecraftcitiesnetwork.namebook.api.Namebook;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Names from the Namebook plugin, which knows names of players who have never joined this server. */
public final class NamebookPlayerNames implements PlayerNames {

    private final Namebook namebook;

    public NamebookPlayerNames(@NotNull Namebook namebook) {
        this.namebook = namebook;
    }

    @Override
    public @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> ids) {
        return this.namebook.namesOf(ids);
    }
}
