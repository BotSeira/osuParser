package xyz.zcraft.osu.parser.data;

import com.google.gson.annotations.SerializedName;
import desu.life.RosuFFI;

public record PerformanceAttributes(
        double aim,
        double speed,
        double accuracy,
        double flashlight,
        double reading,
        @SerializedName("effective_miss_count") double effectiveMissCount,
        @SerializedName("speed_deviation") double speedDeviation,
        @SerializedName("combo_based_estimated_miss_count") double comboBasedEstimatedMissCount,
        @SerializedName("score_based_estimated_miss_count") double scoreBasedEstimatedMissCount,
        @SerializedName("aim_estimated_slider_breaks") double aimEstimateSliderBreaks,
        @SerializedName("speed_estimated_slider_breaks") double speedEstimateSliderBreaks,
        double pp
) {
    public static PerformanceAttributes fromRosu(RosuFFI.OsuPerformanceAttributes raw) {
        return new PerformanceAttributes(
                raw.pp_aim, raw.pp_speed, raw.pp_acc, raw.pp_flashlight, raw.pp_reading,
                raw.effective_miss_count, raw.speed_deviation.some, raw.combo_based_estimated_miss_count,
                raw.score_based_estimated_miss_count.some, raw.aim_estimated_slider_breaks, raw.speed_estimated_slider_breaks,
                raw.pp
        );
    }
}