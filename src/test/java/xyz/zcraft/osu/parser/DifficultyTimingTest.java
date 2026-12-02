package xyz.zcraft.osu.parser;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DifficultyTimingTest {
    @Test void appliesDifficultyModsBeforeConvertingClockRate() {
        var hr = BeatmapAnalyzer.calculateDifficulty(4, 5, 5, 5, 16);
        assertEquals(7, hr.ar()); assertEquals(7, hr.originalOd()); assertEquals(38, hr.getPerfectWindow());
        var ez = BeatmapAnalyzer.calculateDifficulty(4, 5, 5, 5, 2);
        assertEquals(2.5, ez.ar()); assertEquals(2.5, ez.originalOd());
        var dt = BeatmapAnalyzer.calculateDifficulty(4, 5, 9, 5, 64);
        assertEquals(1.5, dt.clockRate());
        assertEquals(600, (1200 - (dt.ar() - 5) * 150) * dt.clockRate(), 1e-6);
        assertEquals(50, dt.getPerfectWindow() * dt.clockRate(), 1e-6);
        var hrdt = BeatmapAnalyzer.calculateDifficulty(4, 5, 9, 5, 16 | 64);
        assertEquals(450, (1200 - (hrdt.ar() - 5) * 150) * hrdt.clockRate(), 1e-6);
    }
}
