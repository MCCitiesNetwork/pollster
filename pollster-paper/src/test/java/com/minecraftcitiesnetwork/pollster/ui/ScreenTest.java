package com.minecraftcitiesnetwork.pollster.ui;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenTest {

    @Test
    void builder_collectsPartsInOrder() {
        Screen s = Screen.builder(Component.text("T"))
                .body(Component.text("a")).body(Component.text("b"))
                .input(new Input.BoolInput("k", Component.text("K"), true))
                .button(Button.of(Component.text("Go"), c -> { }))
                .columns(3).closeOnEscape(false).build();
        assertEquals(2, s.body().size());
        assertEquals(1, s.inputs().size());
        assertEquals(1, s.buttons().size());
        assertEquals(150, s.buttons().get(0).width());
        assertEquals(3, s.columns());
        assertEquals(false, s.closeOnEscape());
    }

    @Test
    void builder_defaultsToOneColumnAndEscapeCloses() {
        Screen s = Screen.builder(Component.text("T")).build();
        assertEquals(1, s.columns());
        assertTrue(s.closeOnEscape());
    }

    @Test
    void screen_listsAreImmutable() {
        Screen s = Screen.builder(Component.text("T")).body(Component.text("a")).build();
        assertThrows(UnsupportedOperationException.class, () -> s.body().add(Component.text("x")));
    }

    @Test
    void choiceInput_copiesOptions() {
        var input = new Input.ChoiceInput("k", Component.text("K"),
                List.of(Map.entry("a", Component.text("A"))), "a");
        assertEquals(1, input.options().size());
    }

    private static final Screen.Requirement NODE_X = new Screen.Requirement("node.x", () -> Component.text("denied"));

    /** A context for a player who holds exactly the given permissions. */
    private static FakeScreenContext holding(String... granted) {
        Player player = Mockito.mock(Player.class);
        for (String permission : granted) {
            Mockito.when(player.hasPermission(permission)).thenReturn(true);
        }
        return new FakeScreenContext(player);
    }

    private static Screen plain(String title, List<String> ran) {
        return Screen.builder(Component.text(title)).button(Button.of(Component.text("Go"), c -> ran.add(title))).build();
    }

    @Test
    void requiring_runsTheButtonForAPlayerWithThePermission() {
        List<String> ran = new ArrayList<>();
        Screen s = Screen.builder(Component.text("T"))
                .button(Button.of(Component.text("Go"), c -> ran.add("go")))
                .requiring(NODE_X)
                .build();
        s.buttons().get(0).onClick().accept(holding("node.x"));
        assertEquals(List.of("go"), ran);
    }

    @Test
    void requiring_refusesAClickFromAPlayerWhoLostThePermission() {
        // Paper keeps a dialog's buttons for minutes; a player demoted meanwhile must not use them.
        List<String> ran = new ArrayList<>();
        Screen s = plain("T", ran).requiring(NODE_X);
        FakeScreenContext ctx = holding();
        s.buttons().get(0).onClick().accept(ctx);
        assertEquals(List.of(), ran);
        Mockito.verify(ctx.player).sendMessage(NODE_X.denied().get());
        Mockito.verify(ctx.player).closeDialog();
    }

    @Test
    void requiring_onABuiltScreenGuardsEveryButton() {
        List<String> ran = new ArrayList<>();
        Screen s = Screens.confirm(new Style(new MessageContainer()), "T", Component.text("Sure?"), c -> ran.add("yes"), c -> ran.add("no"))
                .requiring(NODE_X);
        FakeScreenContext ctx = holding();
        s.buttons().forEach(b -> b.onClick().accept(ctx));
        assertEquals(List.of(), ran);
    }

    @Test
    void admit_followsTheRequirementAndRefusesWithTheDeniedMessage() {
        assertTrue(plain("T", new ArrayList<>()).admit(holding().player));
        assertTrue(plain("T", new ArrayList<>()).requiring(NODE_X).admit(holding("node.x").player));
        FakeScreenContext without = holding();
        assertFalse(plain("T", new ArrayList<>()).requiring(NODE_X).admit(without.player));
        Mockito.verify(without.player).sendMessage(NODE_X.denied().get());
        Mockito.verify(without.player).closeDialog();
    }

    @Test
    void denied_isReadWhenSent_soAReloadedMessageApplies() {
        List<String> wording = new ArrayList<>(List.of("old"));
        Screen.Requirement requirement = new Screen.Requirement("node.x", () -> Component.text(wording.get(0)));
        Screen s = plain("T", new ArrayList<>()).requiring(requirement);
        wording.set(0, "new");
        FakeScreenContext ctx = holding();

        s.buttons().get(0).onClick().accept(ctx);

        Mockito.verify(ctx.player).sendMessage(Component.text("new"));
    }

    @Test
    void inheriting_passesTheRequirementToAScreenThatDeclaresNone() {
        // A confirm or error screen opened from the editor must not be a way around its permission.
        List<String> ran = new ArrayList<>();
        Screen next = plain("error", ran);
        Screen shown = next.inheriting(NODE_X);

        assertEquals(NODE_X, shown.requirement());
        shown.buttons().get(0).onClick().accept(holding());
        assertEquals(List.of(), ran);
    }

    @Test
    void inheriting_keepsTheScreensOwnRequirement() {
        Screen.Requirement report = new Screen.Requirement("node.report", () -> Component.text("no"));
        Screen next = plain("report", new ArrayList<>()).requiring(report);

        assertEquals(report, next.inheriting(NODE_X).requirement());
    }

    @Test
    void inheriting_nothingChangesNothing() {
        Screen next = plain("next", new ArrayList<>());
        assertSame(next, next.inheriting(null));
    }

    @Test
    void textInput_growsItsLimitToFitTheTextItStartsWith() {
        // Paper refuses to build a text input whose initial value is over its maximum, and the
        // click that tried to open the dialog then shows nothing. A long hand-edited name, a
        // refused over-long answer or a lowered limit would all do that.
        Input.TextInput input = new Input.TextInput("k", Component.text("K"), "x".repeat(300), 255, false);
        assertTrue(input.maxLength() >= input.initial().length());
        assertEquals(255, new Input.TextInput("k", Component.text("K"), "short", 255, false).maxLength());
    }

    @Test
    void input_rejectsKeysPaperCannotRender() {
        // Paper refuses any dialog input key outside [a-zA-Z0-9_]+ when the dialog is built.
        assertThrows(IllegalArgumentException.class,
                () -> new Input.BoolInput("requires-permission", Component.text("K"), false));
    }
}
