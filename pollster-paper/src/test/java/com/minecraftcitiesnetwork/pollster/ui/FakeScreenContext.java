package com.minecraftcitiesnetwork.pollster.ui;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A {@link ScreenContext} for tests: inputs come from maps, and opened screens are recorded. Opening
 * follows the renderer's rule (see {@link Screen#inheriting} and {@code DialogRenderer.show}): a screen
 * without a requirement of its own inherits the last opened screen's, and a screen the player may
 * not see is refused with its denied message instead of being recorded.
 */
public class FakeScreenContext implements ScreenContext {

    public final Player player;
    public final Map<String, String> texts = new HashMap<>();
    public final Map<String, Boolean> bools = new HashMap<>();
    public final Map<String, Float> numbers = new HashMap<>();
    public final List<Screen> opened = new ArrayList<>();
    public boolean closed;

    public FakeScreenContext(Player player) {
        this.player = player;
    }

    public Screen last() {
        return this.opened.get(this.opened.size() - 1);
    }

    public FakeScreenContext text(String key, String value) {
        this.texts.put(key, value);
        return this;
    }

    @Override public @NotNull Player player() { return this.player; }
    @Override public @Nullable String text(@NotNull String key) { return this.texts.get(key); }
    @Override public @Nullable Boolean bool(@NotNull String key) { return this.bools.get(key); }
    @Override public @Nullable Float number(@NotNull String key) { return this.numbers.get(key); }
    @Override public void close() { this.closed = true; }

    @Override
    public void open(@NotNull Screen screen) {
        Screen shown = this.opened.isEmpty() ? screen : screen.inheriting(last().requirement());
        if (shown.admit(this.player)) {
            this.opened.add(shown);
        } else {
            this.closed = true;
        }
    }
}
