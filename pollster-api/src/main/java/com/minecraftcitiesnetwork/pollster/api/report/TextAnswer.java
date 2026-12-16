package com.minecraftcitiesnetwork.pollster.api.report;

import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * One typed answer. A report lists them in submission order, except an anonymous survey's, which
 * are mixed.
 *
 * @param player who answered; null in an anonymous survey's report
 */
public record TextAnswer(String text, @Nullable UUID player) {
}
