package xyz.zcraft.osu.parser;

import desu.life.RosuFFI;
import org.junit.jupiter.api.Test;
import xyz.zcraft.osu.model.ModSettings;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class CustomModTest {
    @Test
    void preservesSettingsThroughParsingAndNativeCalculation() throws Exception {
        var mods = ModSettings.parse("HDDT(1.1x)DA(AR9.5HP5)FL");
        assertEquals(mods, ModSettings.parse(ModSettings.format(mods)));
        assertEquals("1.1x", ModSettings.settingsText(mods.get(1)));
        assertEquals("AR9.5 HP5", ModSettings.settingsText(mods.get(2)));
        var path = Path.of("src/test/resources/beatmaps/1961963.osu");
        var map = BeatmapParser.parseBeatmap(path);

        var custom =  BeatmapAnalyzer.calculateProperties(map, mods);
        var defaults =  BeatmapAnalyzer.calculateProperties(map, "HDDTDAFL");
        assertNotEquals(defaults.pp().ss(), custom.pp().ss());
        assertEquals(1.1, custom.attributes().clockRate(), 1e-6);
        assertEquals(5, custom.attributes().hp());
        try (var nativeMap = new RosuFFI.Beatmap(path.toAbsolutePath().toString());
             var nativeMods = RosuFFI.Mods.fromJson("[{\"acronym\":\"HD\"},{\"acronym\":\"DT\",\"settings\":{\"speed_change\":1.1}},{\"acronym\":\"DA\",\"settings\":{\"approach_rate\":9.5,\"drain_rate\":5}},{\"acronym\":\"FL\"}]", RosuFFI.Mode.Osu, true);
             var attributes = new RosuFFI.BeatmapAttributesBuilder();
             var performance = new RosuFFI.Performance()) {
            attributes.mods(nativeMods);
            performance.mods(nativeMods);
            assertEquals(performance.calculate(nativeMap).asOsu().pp, custom.pp().ss(), 1e-4);
            var actual = attributes.build(nativeMap);
            assertEquals(actual.ar, custom.attributes().ar(), 1e-5);
            assertEquals(actual.od, custom.attributes().od(), 1e-5);
        }
    }

    @Test
    void rejectsMalformedSettingsInsteadOfFallingBackToDefaults() {
        for (String text : new String[]{"DT(0x)", "DT(1.1x", "DA(AR9.5oops)", "DA(AR9AR8)", "HDDTHT", "DT(NaN)"})
            assertThrows(IllegalArgumentException.class, () -> ModSettings.parse(text), text);
        var mods = ModSettings.parse("FL(follow_delay=0.2,size_multiplier=1.5)HD(only_fade_approach_circles=true)");
        assertEquals(mods, ModSettings.parse(ModSettings.format(mods)));
    }

    @Test
    void customDifficultyMatchesNativeAttributesWithSpeedAndDifficultyMods() throws Exception {
        var path = Path.of("src/test/resources/beatmaps/1961963.osu");
        var map = BeatmapParser.parseBeatmap(path);
        for (String text : new String[]{"HRDA(AR9CS5OD8HP3)", "EZDA(AR-5OD7CS4)DT(1.2x)", "DC(0.9x)DA(OD9)"}) {
            var mods = ModSettings.parse(text);
            var actual = BeatmapAnalyzer.calculateDifficulty(map, mods);
            try (var nativeMap = new RosuFFI.Beatmap(path.toAbsolutePath().toString());
                 var nativeMods = OsuParser.toRosuMods(mods);
                 var builder = new RosuFFI.BeatmapAttributesBuilder()) {
                builder.mods(nativeMods);
                var expected = builder.build(nativeMap);
                assertEquals(expected.ar, actual.ar(), 1e-5, text);
                assertEquals(expected.od, actual.od(), 1e-5, text);
                assertEquals(expected.cs, actual.cs(), 1e-5, text);
                assertEquals(expected.hp, actual.hp(), 1e-5, text);
            }
        }
    }
}
