package com.minecraftcitiesnetwork.pollster;

import org.jetbrains.annotations.NotNull;

/** The permission nodes Pollster checks, as declared in {@code paper-plugin.yml}. */
public final class Permissions {

    /** Needed to take any survey: the list, the featured prompt, and every click while taking one. */
    public static final String USE = "pollster.use";
    /** The editor: {@code /pollster} and every admin screen. */
    public static final String ADMIN = "pollster.admin";
    /** {@code /pollster reload}. */
    public static final String ADMIN_RELOAD = "pollster.admin.reload";
    /** Reports: {@code /pollster report}, publishing and exporting. */
    public static final String ADMIN_REPORT = "pollster.admin.report";

    private Permissions() {
    }

    /** The node a survey that requires a permission asks for: {@code pollster.survey.<id>}. */
    public static @NotNull String survey(@NotNull String id) {
        return "pollster.survey." + id;
    }
}
