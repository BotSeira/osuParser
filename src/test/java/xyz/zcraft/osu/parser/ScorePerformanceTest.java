package xyz.zcraft.osu.parser;

import org.junit.jupiter.api.Test;
import xyz.zcraft.osu.model.Score;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static xyz.zcraft.osu.parser.Util.getRes;

class ScorePerformanceTest {
    @Test
    void usesComboAndAcceptsEitherSliderHitsOrMisses() throws Exception {
        var map = BeatmapParser.parseBeatmap(getRes("beatmaps/100392.osu"));
        var score = new Score();
        score.setMods(List.of());
        score.setBuildId(1L);
        score.setMaxCombo(300L);
        score.setAccuracy(1.0);
        var stats = new Score.ScoreStatistics();
        score.setStatistics(stats);
        stats.put("great", 743L);

        double fullSliders = OsuParser.estimatePp(score, map);
        stats.put("large_tick_miss", 5L);
        double missedTicks = OsuParser.estimatePp(score, map);
        stats.put("slider_tail_miss", 8L);
        double missedBoth = OsuParser.estimatePp(score, map);
        assertNotEquals(fullSliders, missedTicks);
        assertNotEquals(missedTicks, missedBoth);

        // This map has 36 large ticks and 206 slider tails.
        stats.remove("large_tick_miss");
        stats.remove("slider_tail_miss");
        stats.put("large_tick_hit", 31L);
        stats.put("slider_tail_hit", 198L);
        assertEquals(missedBoth, OsuParser.estimatePp(score, map), 1e-9);
        score.setMaxCombo(600L);
        assertNotEquals(missedBoth, OsuParser.estimatePp(score, map));
    }
}
