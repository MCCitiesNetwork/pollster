package com.minecraftcitiesnetwork.pollster.api;

import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Read-only access for other plugins, registered with the server's services manager.
 *
 * <h2>Threads</h2>
 * <ul>
 *   <li>{@link #surveys()} and {@link #survey(String)} read the loaded survey files from memory.
 *       They never block and may be called from any thread.</li>
 *   <li>{@link #hasCompleted(String, UUID)} asks the database on Pollster's own thread and
 *       completes its future <b>on the server's main thread</b>, so code chained onto it with
 *       {@code thenAccept} and the like may use the Bukkit API directly.</li>
 *   <li>Because the future needs the main thread to complete, never wait for it there with
 *       {@code join()} or {@code get()}: the main thread would wait for itself and the server
 *       would freeze. Chain onto the future instead, or wait from your own async thread.</li>
 * </ul>
 */
public interface PollsterApi {

    /** Every loaded survey, in any status. The returned collection does not change. */
    @NotNull Collection<SurveyDefinition> surveys();

    /** The loaded survey with this id, if there is one. */
    @NotNull Optional<SurveyDefinition> survey(@NotNull String id);

    /**
     * Whether the player has a saved response to the survey. False for an id Pollster does not
     * know. Completes on the main thread; see the class description before waiting for it.
     */
    @NotNull CompletableFuture<Boolean> hasCompleted(@NotNull String id, @NotNull UUID player);
}
