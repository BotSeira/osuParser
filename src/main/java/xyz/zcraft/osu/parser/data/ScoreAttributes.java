package xyz.zcraft.osu.parser.data;

import xyz.zcraft.osu.model.Mod;
import xyz.zcraft.osu.parser.data.beatmap.BeatmapAttributes;
import xyz.zcraft.osu.parser.data.beatmap.DifficultyAttributes;

import java.util.List;

public record ScoreAttributes(
        double accuracy,
        ScoreState state,
        BeatmapAttributes beatmap,
        DifficultyAttributes difficulty,
        PerformanceAttributes performance,
        List<Mod> mods
) {
}
