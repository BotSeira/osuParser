package xyz.zcraft.osu.parser.data.beatmap;

import xyz.zcraft.osu.model.Mod;

import java.util.List;

/**
 * Represents a beatmap's properties on a specific mod set.
 */
public record BeatmapSpecs(
        double bpm,
        double length,
        double totalLength,
        BeatmapAttributes attributes,
        DifficultyAttributes difficulty,
        BeatmapPp pp,
        List<Mod> mods
) {
}
