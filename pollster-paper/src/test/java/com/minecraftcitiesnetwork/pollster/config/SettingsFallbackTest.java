package com.minecraftcitiesnetwork.pollster.config;

import com.minecraftcitiesnetwork.pollster.CapturingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.logging.Level;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Hand-edited settings that are missing, empty or nonsensical must still leave usable values. */
class SettingsFallbackTest {

    @TempDir
    Path dir;

    private Settings load(String yaml) throws Exception {
        Files.writeString(this.dir.resolve("settings.yml"), yaml);
        return ConfigTestSupport.loader(this.dir).load("settings.yml", Settings.class);
    }

    private static void assertShippedDefaults(Settings s) {
        assertTrue(s.featured().onJoin());
        assertEquals(Duration.ofSeconds(3), s.featured().delay());
        assertEquals(Duration.ofHours(24), s.featured().cooldown());
        assertTrue(s.reminders().enabled());
        assertEquals(Duration.ofSeconds(60), s.reminders().idle());
        assertEquals(Duration.ofSeconds(300), s.reminders().repeat());
        assertEquals(255, s.textMaxLength());
        assertEquals("block.note_block.chime", s.sounds().open().key());
        assertEquals("https://api.pastes.dev", s.publishing().pasteUrl());
        assertEquals("https://mccitiesnetwork.github.io/pollster", s.publishing().viewerUrl());
        assertEquals(Duration.ofSeconds(10), s.publishing().timeout());
    }

    // ---- records built directly (no merge) -----------------------------------------------------

    @Test
    void settings_nullSectionsGetDefaults() {
        Settings s = new Settings(null, null, 0, null, null);
        assertShippedDefaults(s);
    }

    @Test
    void featured_negativeDelayAndCooldownFallBack() {
        Settings.Featured f = new Settings.Featured(true, Duration.ofSeconds(-1), Duration.ofHours(-5));
        assertEquals(Duration.ofSeconds(3), f.delay());
        assertEquals(Duration.ofHours(24), f.cooldown());
    }

    @Test
    void featured_zeroDelayAndCooldownAreKept() {
        Settings.Featured f = new Settings.Featured(true, Duration.ZERO, Duration.ZERO);
        assertEquals(Duration.ZERO, f.delay());
        assertEquals(Duration.ZERO, f.cooldown());
    }

    @Test
    void reminders_negativeValuesFallBack() {
        Settings.Reminders r = new Settings.Reminders(true, Duration.ofSeconds(-1), Duration.ofSeconds(-1));
        assertEquals(Duration.ofSeconds(60), r.idle());
        assertEquals(Duration.ofSeconds(300), r.repeat());
    }

    @Test
    void publishing_blankUrlsAndNegativeTimeoutFallBack() {
        Settings.Publishing p = new Settings.Publishing("   ", "", Duration.ofSeconds(-3));
        assertEquals("https://api.pastes.dev", p.pasteUrl());
        assertEquals("https://mccitiesnetwork.github.io/pollster", p.viewerUrl());
        assertEquals(Duration.ofSeconds(10), p.timeout());
    }

    @Test
    void soundSetting_repairsVolumePitchAndWhitespace() {
        SoundSetting s = new SoundSetting("  ui.button.click  ", -0.5f, 0f);
        assertEquals("ui.button.click", s.key());
        assertEquals(1.0f, s.volume());
        assertEquals(1.0f, s.pitch());
        assertEquals(1.0f, new SoundSetting("k", 1f, -2f).pitch());
    }

    @Test
    void soundSetting_zeroVolumeIsKept() {
        assertEquals(0f, new SoundSetting("k", 0f, 1f).volume());
    }

    @Test
    void soundSetting_nullOrBlankKeyIsDisabled() {
        assertFalse(new SoundSetting(null, 1f, 1f).isEnabled());
        assertFalse(new SoundSetting("   ", 1f, 1f).isEnabled());
        assertTrue(new SoundSetting("anything.at.all", 1f, 1f).isEnabled());
    }

    // ---- through the loader --------------------------------------------------------------------

    @Test
    void emptyFile_getsEveryShippedDefault() throws Exception {
        assertShippedDefaults(load(""));
    }

    @Test
    void commentOnlyFile_getsEveryShippedDefault() throws Exception {
        assertShippedDefaults(load("# nothing here\n# at all\n"));
    }

    @Test
    void missingSection_isMergedBackIntoTheFile() throws Exception {
        Settings s = load("featured:\n  on-join: false\n");
        assertFalse(s.featured().onJoin());
        assertEquals(Duration.ofSeconds(3), s.featured().delay());
        assertEquals("https://api.pastes.dev", s.publishing().pasteUrl());
        String written = Files.readString(this.dir.resolve("settings.yml"));
        assertTrue(written.contains("publishing"), written);
        assertTrue(written.contains("sounds"), written);
    }

    @Test
    void featured_zeroDelayAndCooldownLoadAsZero() throws Exception {
        Settings s = load("featured:\n  delay: 0s\n  cooldown: 0s\n");
        assertEquals(Duration.ZERO, s.featured().delay());
        assertEquals(Duration.ZERO, s.featured().cooldown());
    }

    @Test
    void featured_garbageDelayAndCooldownFallBack() throws Exception {
        Settings s = load("featured:\n  delay: later\n  cooldown: a while\n");
        assertEquals(Duration.ofSeconds(3), s.featured().delay());
        assertEquals(Duration.ofHours(24), s.featured().cooldown());
    }

    @Test
    void featured_negativeDurationsInTheFileFallBack() throws Exception {
        Settings s = load("featured:\n  delay: -5s\n  cooldown: -1h\n");
        assertEquals(Duration.ofSeconds(3), s.featured().delay());
        assertEquals(Duration.ofHours(24), s.featured().cooldown());
    }

    @Test
    void featured_combinedUnitsAreRead() throws Exception {
        Settings s = load("featured:\n  delay: 1m30s\n  cooldown: 1d12h\n");
        assertEquals(Duration.ofSeconds(90), s.featured().delay());
        assertEquals(Duration.ofHours(36), s.featured().cooldown());
    }

    @Test
    void reminders_garbageIdleFallsBack() throws Exception {
        Settings s = load("reminders:\n  idle: never\n  repeat: '???'\n");
        assertEquals(Duration.ofSeconds(60), s.reminders().idle());
        assertEquals(Duration.ofSeconds(300), s.reminders().repeat());
    }

    @Test
    void textMaxLength_zeroFallsBack() throws Exception {
        assertEquals(255, load("text-max-length: 0\n").textMaxLength());
    }

    @Test
    void sounds_unknownKeyIsLoadedAsWritten() throws Exception {
        // Whether the sound exists is only known when it plays; SoundPlayer handles bad keys.
        Settings s = load("sounds:\n  error:\n    key: 'Not A Sound!'\n    volume: -2\n    pitch: 0\n");
        assertEquals("Not A Sound!", s.sounds().error().key());
        assertEquals(1.0f, s.sounds().error().volume());
        assertEquals(1.0f, s.sounds().error().pitch());
    }

    @Test
    void sounds_partialEntryKeepsTheShippedVolumeAndPitch() throws Exception {
        Settings s = load("sounds:\n  next:\n    key: block.lever.click\n");
        assertEquals("block.lever.click", s.sounds().next().key());
        assertEquals(0.6f, s.sounds().next().volume());
        assertEquals(1.2f, s.sounds().next().pitch());
    }

    @Test
    void publishing_customUrlsAreKeptVerbatim() throws Exception {
        Settings s = load("publishing:\n  paste-url: https://paste.example.org/\n"
                + "  viewer-url: http://localhost:8080/viewer\n");
        assertEquals("https://paste.example.org/", s.publishing().pasteUrl());
        assertEquals("http://localhost:8080/viewer", s.publishing().viewerUrl());
    }

    @Test
    void publishing_blankUrlsFallBack() throws Exception {
        Settings s = load("publishing:\n  paste-url: ''\n  viewer-url: '   '\n");
        assertEquals("https://api.pastes.dev", s.publishing().pasteUrl());
        assertEquals("https://mccitiesnetwork.github.io/pollster", s.publishing().viewerUrl());
    }

    @Test
    void featured_aDurationWithoutAUnitFallsBack() throws Exception {
        assertEquals(Duration.ofSeconds(3), load("featured:\n  delay: 5\n").featured().delay());
    }

    @Test
    void sounds_anEmptyKeyTurnsTheSoundOff_asTheFileSays() throws Exception {
        Settings first = load("sounds:\n  open:\n    key: \"\"\n");
        assertFalse(first.sounds().open().isEnabled(), first.sounds().open().toString());

        // The rewrite of the live file must keep the choice for the next load.
        Settings again = ConfigTestSupport.loader(this.dir).load("settings.yml", Settings.class);
        assertFalse(again.sounds().open().isEnabled(), again.sounds().open().toString());
        assertTrue(again.sounds().next().isEnabled());
    }

    @Test
    void aValueOfTheWrongTypeFallsBackInsteadOfStoppingTheLoad() throws Exception {
        CapturingLog log = new CapturingLog();
        Files.writeString(this.dir.resolve("settings.yml"),
                "featured:\n  on-join: maybe\ntext-max-length: lots\nsounds:\n  open:\n    volume: loud\n");
        Settings s = ConfigTestSupport.loader(this.dir, log.logger).load("settings.yml", Settings.class);

        // The admin is told which value was ignored, so they can fix the file.
        String warnings = String.join("\n", log.atLeast(Level.WARNING).stream().map(r -> r.getMessage()).toList());
        assertTrue(warnings.contains("'maybe'") && warnings.contains("on-join"), warnings);
        assertTrue(warnings.contains("'lots'") && warnings.contains("text-max-length"), warnings);
        assertTrue(warnings.contains("'loud'") && warnings.contains("volume"), warnings);

        Settings defaults = load("");
        assertEquals(defaults.featured().onJoin(), s.featured().onJoin());
        assertEquals(defaults.textMaxLength(), s.textMaxLength());
        assertEquals(defaults.sounds().open(), s.sounds().open());
    }

    @Test
    void aNumberWhereTrueOrFalseBelongsFallsBack() throws Exception {
        // Configurate reads any number but 0 as true; survey files refuse it, and so do settings.
        Settings s = load("reminders:\n  enabled: 0\nfeatured:\n  on-join: 2\n");

        assertTrue(s.reminders().enabled(), "0 is not false: the shipped default stays");
        assertTrue(s.featured().onJoin());
    }

    @Test
    void theWordsSurveyFilesAcceptForTrueAndFalseAreReadInSettingsToo() throws Exception {
        Settings s = load("reminders:\n  enabled: off\nfeatured:\n  on-join: no\n");

        assertFalse(s.reminders().enabled());
        assertFalse(s.featured().onJoin());
    }

    @Test
    void quotedOnAndOffAreReadInsteadOfStoppingTheLoad() throws Exception {
        // Quoted, they reach the settings mapper as text, which must read the same words merge accepts.
        Settings s = load("reminders:\n  enabled: 'off'\nfeatured:\n  on-join: 'on'\n");

        assertFalse(s.reminders().enabled());
        assertTrue(s.featured().onJoin());
    }

    @Test
    void onAndYesReadAsTrueInSettings() throws Exception {
        Settings s = load("reminders:\n  enabled: on\nfeatured:\n  on-join: yes\n");

        assertTrue(s.reminders().enabled());
        assertTrue(s.featured().onJoin());
    }

    @Test
    void aPlainValueWhereASectionBelongsFallsBackToTheShippedSection() throws Exception {
        CapturingLog log = new CapturingLog();
        Files.writeString(this.dir.resolve("settings.yml"), "featured: nonsense\n");
        Settings s = ConfigTestSupport.loader(this.dir, log.logger).load("settings.yml", Settings.class);

        String warnings = String.join("\n", log.atLeast(Level.WARNING).stream().map(r -> r.getMessage()).toList());
        assertTrue(warnings.contains("'nonsense'") && warnings.contains("a section belongs there"), warnings);

        assertEquals(load("").featured(), s.featured());
    }

    @Test
    void fractionalAndWholeNumberSoundValuesSurviveRepeatedLoads() throws Exception {
        load("sounds:\n  open:\n    key: block.bell.use\n    volume: 0.35\n    pitch: 2\n");
        ConfigTestSupport.loader(this.dir).load("settings.yml", Settings.class);
        Settings again = ConfigTestSupport.loader(this.dir).load("settings.yml", Settings.class);

        assertEquals(new SoundSetting("block.bell.use", 0.35f, 2f), again.sounds().open());
    }
}
