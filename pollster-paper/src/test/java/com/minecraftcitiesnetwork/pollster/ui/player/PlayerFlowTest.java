package com.minecraftcitiesnetwork.pollster.ui.player;

import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import com.minecraftcitiesnetwork.pollster.ui.Screen;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;

class PlayerFlowTest {

    private final PlayerTestSupport t = new PlayerTestSupport();
    private final List<Screen> shown = new ArrayList<>();
    private final PlayerFlow flow = new PlayerFlow(this.t.ui, (player, screen) -> this.shown.add(screen));

    @Test
    void openList_withNothingToShow_skipsTheQueryAndTheLoadingScreen() {
        Mockito.when(this.t.service.visibleTo(ArgumentMatchers.any())).thenReturn(List.of());

        this.flow.openList(this.t.player);

        Mockito.verify(this.t.service, Mockito.never()).completed(ArgumentMatchers.any());
        Assertions.assertEquals(1, this.shown.size(), "only the list is shown, no loading screen first");
        Assertions.assertTrue(PlayerTestSupport.body(this.shown.getFirst()).contains("There are no surveys"),
                PlayerTestSupport.body(this.shown.getFirst()));
    }

    @Test
    void openList_withSurveys_readsWhatThePlayerCompleted() {
        SurveyDefinition s = this.t.add(PlayerTestSupport.survey("poll-one", SurveyStatus.OPEN, List.of(),
                PlayerTestSupport.single("q", 2, true)));
        Mockito.when(this.t.service.visibleTo(ArgumentMatchers.any())).thenReturn(List.of(s));

        this.flow.openList(this.t.player);

        Mockito.verify(this.t.service).completed(this.t.playerId);
        Assertions.assertEquals(2, this.shown.size(), "a loading screen, then the list");
    }
}
