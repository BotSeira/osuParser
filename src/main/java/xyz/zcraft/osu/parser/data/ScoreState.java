package xyz.zcraft.osu.parser.data;

import com.google.gson.annotations.SerializedName;
import desu.life.RosuFFI;
import org.jetbrains.annotations.Nullable;

import java.util.OptionalInt;

public record ScoreState(
        @SerializedName("max_combo") int maxCombo,
        @SerializedName("osu_large_tick_hits") int osuLargeTickHits,
        @SerializedName("osu_small_tick_hits") int osuSmallTickHits,
        @SerializedName("slider_end_hits") int sliderEndHits,
        @SerializedName("n_geki") int nGeki,
        @SerializedName("n_katu") int nKatu,
        @SerializedName("n300") int n300,
        @SerializedName("n100") int n100,
        @SerializedName("n50") int n50,
        @SerializedName("misses") int misses,
        @SerializedName("legacy_total_score") @Nullable Integer legacyTotalScore
) {
    public static ScoreState fromRosu(RosuFFI.ScoreState raw) {
        final OptionalInt opt = raw.legacy_total_score.toOptional();
        return new ScoreState(
                raw.max_combo, raw.osu_large_tick_hits, raw.osu_small_tick_hits, raw.slider_end_hits,
                raw.n_geki, raw.n_katu, raw.n300, raw.n100, raw.n50, raw.misses,
                opt.isPresent() ? opt.getAsInt() : null
        );
    }
}