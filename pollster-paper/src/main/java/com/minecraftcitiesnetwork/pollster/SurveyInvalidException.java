package com.minecraftcitiesnetwork.pollster;

import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * A survey definition the validator refuses. The message is the problems as one English line for
 * logs; dialogs show {@link #problems()} one by one, in their configured wording.
 */
public final class SurveyInvalidException extends IllegalArgumentException {

    private final List<ValidationProblem> problems;

    public SurveyInvalidException(@NotNull List<ValidationProblem> problems) {
        super(ValidationProblem.describe(problems));
        this.problems = List.copyOf(problems);
    }

    public @NotNull List<ValidationProblem> problems() {
        return this.problems;
    }
}
