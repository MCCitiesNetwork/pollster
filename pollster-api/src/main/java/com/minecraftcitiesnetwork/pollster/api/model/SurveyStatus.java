package com.minecraftcitiesnetwork.pollster.api.model;

/** A survey's place in its lifecycle, and what may still change in it. */
public enum SurveyStatus {
    DRAFT,
    OPEN,
    CLOSED;

    /** Whether the questions and anonymity (what the content hash covers) may change: only in a draft. */
    public boolean contentEditable() {
        return this == DRAFT;
    }

    /** Whether the name, description, flags and rewards may change: in a draft or an open survey. */
    public boolean settingsEditable() {
        return this != CLOSED;
    }
}
