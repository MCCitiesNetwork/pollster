package com.minecraftcitiesnetwork.pollster.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.logging.Logger;

/** The shipped {@code messages.yml}, so tests see the same wording a server owner sees. */
public final class BundledMessages {

    private BundledMessages() {
    }

    public static Messages load() {
        try {
            return new ConfigLoader(Files.createTempDirectory("pollster-messages"),
                    BundledMessages.class.getClassLoader(), Logger.getAnonymousLogger()).loadMessages();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
