package xyz.zcraft.osu.parser.data.beatmap;

import com.google.gson.annotations.SerializedName;
import desu.life.RosuFFI;

public record DifficultyAttributes(
        @SerializedName("star_rating") double starRating,
        @SerializedName("max_combo") int maxCombo,
        @SerializedName("aim_difficulty") double aimDifficulty,
        @SerializedName("aim_difficult_slider_count") double aimDifficultSliderCount,
        @SerializedName("speed_difficulty") double speedDifficulty,
        @SerializedName("speed_note_count") double speedNoteCount,
        @SerializedName("reading_difficulty") double readingDifficulty,
        @SerializedName("slider_factor") double sliderFactor,
        @SerializedName("aim_top_weighted_slider_factor") double aimTopWeightedSliderFactor,
        @SerializedName("speed_top_weighted_slider_factor") double speedTopWeightedSliderFactor,
        @SerializedName("aim_difficult_strain_count") double aimDifficultStrainCount,
        @SerializedName("speed_difficult_strain_count") double speedDifficultStrainCount,
        @SerializedName("reading_difficult_note_count") double readingDifficultNoteCount,
        @SerializedName("nested_score_per_object") double nestedScorePerObject,
        @SerializedName("legacy_score_base_multiplier") double legacyScoreBaseMultiplier,
        @SerializedName("maximum_legacy_combo_score") double maximumLegacyComboScore
) {
    public static DifficultyAttributes fromRosu(RosuFFI.OsuDifficultyAttributes raw) {
        return new DifficultyAttributes(
                raw.stars, raw.max_combo, raw.aim, raw.aim_difficult_slider_count,
                raw.speed, raw.speed_note_count, raw.reading, raw.slider_factor,
                raw.aim_top_weighted_slider_factor, raw.speed_top_weighted_slider_factor, raw.aim_difficult_strain_count,
                raw.speed_difficult_strain_count, raw.reading_difficult_note_count, raw.nested_score_per_object,
                raw.legacy_score_base_multiplier, raw.maximum_legacy_combo_score
        );
    }
}