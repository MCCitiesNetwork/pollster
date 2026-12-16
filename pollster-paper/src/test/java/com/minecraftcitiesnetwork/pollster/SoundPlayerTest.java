package com.minecraftcitiesnetwork.pollster;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.minecraftcitiesnetwork.pollster.config.Settings;
import com.minecraftcitiesnetwork.pollster.config.SoundSetting;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

class SoundPlayerTest {

    private final Player player = mock(Player.class);

    private static Settings.Sounds openSound(String key) {
        return new Settings.Sounds(new SoundSetting(key, 0.5f, 1.5f), null, null, null);
    }

    @Test
    void configuredSound_isPlayedWithItsVolumeAndPitch() {
        new SoundPlayer(openSound("block.note_block.chime")).open(this.player);
        verify(this.player).playSound(Sound.sound(Key.key("block.note_block.chime"), Sound.Source.UI, 0.5f, 1.5f));
    }

    @Test
    void emptyKey_playsNothing() {
        new SoundPlayer(openSound("")).open(this.player);
        verify(this.player, never()).playSound(any(Sound.class));
    }

    @Test
    void keyThatIsNotAValidKey_playsNothingAndDoesNotThrow() {
        SoundPlayer sounds = new SoundPlayer(openSound("Not A Sound!"));
        assertDoesNotThrow(() -> sounds.open(this.player));
        verify(this.player, never()).playSound(any(Sound.class));
    }

    @Test
    void validButUnknownKey_isSentForTheClientToIgnore() {
        new SoundPlayer(openSound("myplugin:does.not.exist")).open(this.player);
        verify(this.player).playSound(Sound.sound(Key.key("myplugin", "does.not.exist"), Sound.Source.UI, 0.5f, 1.5f));
    }

    @Test
    void eachMomentPlaysItsOwnDefaultSound() {
        SoundPlayer sounds = new SoundPlayer(new Settings.Sounds(null, null, null, null));
        sounds.next(this.player);
        sounds.error(this.player);
        sounds.finish(this.player);
        verify(this.player).playSound(Sound.sound(Key.key("ui.button.click"), Sound.Source.UI, 0.6f, 1.2f));
        verify(this.player).playSound(Sound.sound(Key.key("block.note_block.bass"), Sound.Source.UI, 1.0f, 0.8f));
        verify(this.player).playSound(Sound.sound(Key.key("entity.player.levelup"), Sound.Source.UI, 1.0f, 1.0f));
    }

    @Test
    void soundsAreReadOnEveryPlay_soAReloadAppliesWithoutRebuilding() {
        AtomicReference<Settings.Sounds> current = new AtomicReference<>(openSound("block.note_block.chime"));
        SoundPlayer sounds = new SoundPlayer(current::get);
        current.set(openSound(""));
        sounds.open(this.player);
        verify(this.player, never()).playSound(any(Sound.class));
    }
}
