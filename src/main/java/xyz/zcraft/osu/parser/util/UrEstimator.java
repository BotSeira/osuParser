package xyz.zcraft.osu.parser.util;

import org.apache.commons.math3.special.Erf;
import xyz.zcraft.osu.model.Score;
import xyz.zcraft.osu.parser.BeatmapAnalyzer;
import xyz.zcraft.osu.parser.data.beatmap.BeatmapAttributes;

public class UrEstimator {
    public static double estimateUR(BeatmapAttributes attr, long n300, long n100) {
        return estimateUR(attr, n300, n100, 0);
    }

    public static double estimateUR(BeatmapAttributes attr, long n300, long n100, long n50) {
        if (n300 <= 0 || n100 <= 0 || n50 < 0)
            return Double.NaN;

        double perfectWindow = attr.getPerfectWindow();
        double okWindow = attr.getOkWindow();
        double mehWindow = attr.getMehWindow();
        if (!(perfectWindow > 0 && perfectWindow < okWindow && okWindow < mehWindow)
                || !Double.isFinite(mehWindow))
            return Double.NaN;

        double centralCount = n300 + (double) n100;
        double sigma = perfectWindow / (Math.sqrt(2) * Erf.erfInv(n300 / centralCount));
        double centralVariance = truncatedVariance(sigma, okWindow);

        // 50s are uniform across the two bands between the 100 and 50 windows.
        double mehVariance = (okWindow * okWindow + okWindow * mehWindow + mehWindow * mehWindow) / 3;
        return 10 * Math.sqrt((centralCount * centralVariance + n50 * mehVariance) / (centralCount + n50));
    }

    private static double truncatedVariance(double sigma, double window) {
        if (sigma == 0) return 0;
        double z = window / sigma;
        // The direct expression loses precision as the truncated distribution approaches uniform.
        if (z < 0.01) return window * window * (1.0 / 3 - 2.0 / 45 * z * z);
        if (z > 10) return sigma * sigma;
        double density = Math.exp(-0.5 * z * z) / Math.sqrt(2 * Math.PI);
        return sigma * sigma * (1 - 2 * z * density / Erf.erf(z / Math.sqrt(2)));
    }

    public static double estimateUr(Score score) {
        final BeatmapAttributes attr = BeatmapAnalyzer.calculateDifficulty(score);
        long n300 = score.getStatistics().getOrDefault("great", 0L);
        long n100 = score.getStatistics().getOrDefault("ok", 0L);
        long n50 = score.getStatistics().getOrDefault("meh", 0L);

        return estimateUR(attr, n300, n100, n50);
    }
}
