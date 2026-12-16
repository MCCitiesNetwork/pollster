package com.minecraftcitiesnetwork.pollster.backend;

import java.util.UUID;

/** One free-text answer with the question it belongs to, as {@code ReportMapper.texts} reads it. */
public record TextAnswerRow(String questionKey, String textValue, UUID player) {
}
