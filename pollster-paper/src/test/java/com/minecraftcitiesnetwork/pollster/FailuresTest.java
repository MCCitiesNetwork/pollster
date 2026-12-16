package com.minecraftcitiesnetwork.pollster;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletionException;

class FailuresTest {

    @Test
    void describeReadsThroughEveryWrapperAFutureAdds() {
        Throwable wrapped = new CompletionException(new CompletionException(new IllegalStateException("disk full")));

        Assertions.assertEquals("disk full", Failures.describe(wrapped));
    }

    @Test
    void describeNamesTheTypeWhenTheMessageIsMissingOrBlank() {
        Assertions.assertEquals("IllegalStateException", Failures.describe(new IllegalStateException()));
        Assertions.assertEquals("IllegalStateException", Failures.describe(new IllegalStateException(" ")));
    }

    @Test
    void passedOnKeepsAnExistingWrapperAndWrapsAnythingElseOnce() {
        CompletionException wrapped = new CompletionException(new IllegalStateException("x"));
        IllegalStateException bare = new IllegalStateException("y");

        Assertions.assertSame(wrapped, Failures.passedOn(wrapped));
        Assertions.assertSame(bare, Failures.passedOn(bare).getCause());
    }
}
