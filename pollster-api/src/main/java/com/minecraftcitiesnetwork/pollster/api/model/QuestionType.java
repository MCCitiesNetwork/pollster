package com.minecraftcitiesnetwork.pollster.api.model;

public enum QuestionType {
    TEXT,
    SINGLE,
    MULTIPLE,
    YES_NO;

    /** Whether a question of this type lists options of its own: TEXT has none and YES_NO's are fixed. */
    public boolean takesOptions() {
        return this == SINGLE || this == MULTIPLE;
    }
}
