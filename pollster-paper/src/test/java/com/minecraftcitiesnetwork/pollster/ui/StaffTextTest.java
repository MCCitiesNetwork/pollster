package com.minecraftcitiesnetwork.pollster.ui;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class StaffTextTest {

    @Test
    void plainDropsTheLookButKeepsWhatPlayersSeeLiterally() {
        // The report and the web page must read staff text the way the game shows it: a tag the
        // game leaves as literal text (hover, click) stays literal there too.
        Assertions.assertEquals("Vote <hover:show_text:'x'>now</hover>",
                StaffText.plain("<red>Vote</red> <hover:show_text:'x'>now</hover>"));
    }

    @Test
    void plainOfTextWithoutTagsIsTheText() {
        Assertions.assertEquals("Which tree?", StaffText.plain("<bold>Which tree?</bold>"));
    }
}
