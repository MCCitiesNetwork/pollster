package com.minecraftcitiesnetwork.pollster.command;

import com.minecraftcitiesnetwork.pollster.config.Messages;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

/**
 * For commands that open a dialog. They accept any sender, so the console is told why in words from
 * messages.yml instead of Cloud's generic "Unknown or incomplete command".
 */
final class PlayerOnly {

    private PlayerOnly() {
    }

    /** Runs {@code action} for a player; any other sender gets the message under {@code refusalKey}. */
    static void run(@NotNull CommandSender sender, @NotNull Messages messages, @NotNull String refusalKey,
                    @NotNull Consumer<Player> action) {
        if (sender instanceof Player player) {
            action.accept(player);
        } else {
            sender.sendMessage(messages.messageFor(refusalKey));
        }
    }
}
