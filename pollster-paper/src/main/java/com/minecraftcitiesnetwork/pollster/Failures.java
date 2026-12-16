package com.minecraftcitiesnetwork.pollster;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletionException;

/**
 * Failures out of futures: how one is passed on to the next stage, and how it is worded for the
 * staff member it is shown to (in chat, a dialog or a command reply).
 */
public final class Failures {

    private Failures() {
    }

    /** The failure itself, out of the wrappers a future adds around it. */
    public static @NotNull Throwable cause(@NotNull Throwable error) {
        Throwable cause = error;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }

    /** The failure's own message, or its type when it has none. */
    public static @NotNull String describe(@NotNull Throwable error) {
        Throwable cause = cause(error);
        String message = cause.getMessage();
        return message == null || message.isBlank() ? cause.getClass().getSimpleName() : message;
    }

    /**
     * The messages.yml key for a refusal the service words itself (a survey that is gone, closed,
     * or changed meanwhile); null for any other failure, which has no configured words.
     */
    public static @Nullable String refusalKey(@NotNull Throwable error) {
        return cause(error) instanceof SurveyLifecycleException lifecycle ? lifecycle.messageKey() : null;
    }

    /**
     * The failure to throw from a {@code handle} callback so the next stage sees it unchanged: an
     * existing wrapper as it is, anything else wrapped once.
     */
    public static @NotNull CompletionException passedOn(@NotNull Throwable error) {
        return error instanceof CompletionException wrapped ? wrapped : new CompletionException(error);
    }
}
