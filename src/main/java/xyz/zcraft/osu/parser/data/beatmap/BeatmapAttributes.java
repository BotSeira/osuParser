package xyz.zcraft.osu.parser.data.beatmap;

import com.google.gson.annotations.SerializedName;

/**
 * Beatmap basic attributes (on a specific mod set)
 * @param cs Circle Size
 * @param od Overall Difficulty
 * @param ar Approach Rate
 * @param hp HP Drain
 * @param originalOd The original OD before modded
 * @param clockRate The clock rate on the mod set
 */
public record BeatmapAttributes(
        double cs,
        double od,
        double ar,
        double hp,
        @SerializedName("original_od") double originalOd,
        @SerializedName("clock_rate") double clockRate
) {
    public double getCircleRadiusInPixel() {
        return 54.4 - 4.48 * cs;
    }

    public double getPerfectWindow() {
        return (80 - 6 * originalOd) / clockRate;
    }

    public double getOkWindow() {
        return (140 - 8 * originalOd) / clockRate;
    }

    public double getMehWindow() {
        return (200 - 10 * originalOd) / clockRate;
    }

    public double getMissWindow() {
        return (400 / clockRate);
    }
}
