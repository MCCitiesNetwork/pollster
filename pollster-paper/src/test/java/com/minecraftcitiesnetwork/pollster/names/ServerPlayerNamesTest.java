package com.minecraftcitiesnetwork.pollster.names;

import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;

class ServerPlayerNamesTest {

    private final Server server = Mockito.mock(Server.class);
    private final UUID alex = UUID.randomUUID();
    private final UUID sam = UUID.randomUUID();
    private final UUID unknown = UUID.randomUUID();

    ServerPlayerNamesTest() {
        named(this.alex, "Alex");
        named(this.sam, "Sam");
        named(this.unknown, null);
    }

    private void named(UUID id, String name) {
        OfflinePlayer player = Mockito.mock(OfflinePlayer.class);
        Mockito.when(player.getName()).thenReturn(name);
        Mockito.when(this.server.getOfflinePlayer(id)).thenReturn(player);
    }

    @Test
    void eachNameIsLookedUpOnItsOwnTask_soDiskReadsOverlap() {
        // A player who is not cached costs a read of their data file; one task each lets them run side by side.
        ArrayDeque<Runnable> io = new ArrayDeque<>();
        CompletableFuture<Map<UUID, Optional<String>>> names =
                new ServerPlayerNames(this.server, io::add).namesOf(List.of(this.alex, this.sam, this.unknown));

        Assertions.assertEquals(3, io.size());
        while (!io.isEmpty()) {
            io.poll().run();
        }
        Assertions.assertEquals(Map.of(this.alex, Optional.of("Alex"), this.sam, Optional.of("Sam"),
                this.unknown, Optional.empty()), names.join());
    }

    @Test
    void anExecutorThatRefusesWorkLeavesEveryNameUnknown_neverAFailure() {
        CompletableFuture<Map<UUID, Optional<String>>> names = new ServerPlayerNames(this.server, task -> {
            throw new RejectedExecutionException("shut down");
        }).namesOf(List.of(this.alex, this.sam));

        Assertions.assertEquals(Map.of(this.alex, Optional.empty(), this.sam, Optional.empty()), names.join());
    }
}
