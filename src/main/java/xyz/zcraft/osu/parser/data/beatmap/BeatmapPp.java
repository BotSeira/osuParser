package xyz.zcraft.osu.parser.data.beatmap;

import desu.life.RosuFFI;

/**
 * Some possible performance points to be attained with some specific conditions on a beatmap.
 * @param ss PP when getting SS
 * @param fc98 PP when getting a 98% FC
 * @param choke98 PP when getting a 98% and 1 Miss
 * @param fc95 PP when getting a 95% FC
 * @param choke95 PP when getting a 95% and 1 Miss
 */
public record BeatmapPp(
        double ss,
        double fc98,
        double choke98,
        double fc95,
        double choke95
) {
    public static BeatmapPp calculate(RosuFFI.Beatmap rosuBeatmap, RosuFFI.Performance perf) {
        perf.accuracy(98.0);
        perf.misses(0);
        var calc = perf.calculate(rosuBeatmap);
        final double ppFc98 = calc.asOsu().pp;

        perf.accuracy(95.0);
        perf.misses(0);
        calc = perf.calculate(rosuBeatmap);
        final double ppFc95 = calc.asOsu().pp;

        perf.accuracy(98.0);
        perf.misses(1);
        calc = perf.calculate(rosuBeatmap);
        final double ppChoke98 = calc.asOsu().pp;

        perf.accuracy(95.0);
        perf.misses(1);
        calc = perf.calculate(rosuBeatmap);
        final double ppChoke95 = calc.asOsu().pp;

        perf.accuracy(100.0);
        perf.misses(0);
        calc = perf.calculate(rosuBeatmap);
        final double ppSs = calc.asOsu().pp;

        return new BeatmapPp(ppSs, ppFc98, ppChoke98, ppFc95, ppChoke95);
    }
}
