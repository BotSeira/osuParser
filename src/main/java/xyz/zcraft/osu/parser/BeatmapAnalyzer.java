package xyz.zcraft.osu.parser;

import desu.life.RosuFFI;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import xyz.zcraft.osu.model.BeatmapExtended;
import xyz.zcraft.osu.model.Mod;
import xyz.zcraft.osu.model.ModSettings;
import xyz.zcraft.osu.model.Score;
import xyz.zcraft.osu.parser.data.beatmap.*;
import xyz.zcraft.osu.parser.exception.AnalyzeException;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static xyz.zcraft.osu.parser.OsuParser.toRosuMods;


public class BeatmapAnalyzer {
    public static List<WindowDifficulty> getWindowDifficulties(OsuBeatmap osuBeatmap, Duration window) throws AnalyzeException {
        return getWindowDifficulties(osuBeatmap, window, List.of());
    }

    public static List<WindowDifficulty> getWindowDifficulties(OsuBeatmap osuBeatmap, Duration window, List<Mod> mods) throws AnalyzeException {
        List<Long> timestamps = extractTimestamps(osuBeatmap);
        if (timestamps.isEmpty()) {
            throw new AnalyzeException("No hit objects found in the beatmap.");
        }

        double maxPp = 0;
        long windowDurationMs = window.toMillis();
        List<WindowDifficulty> difficulties = new ArrayList<>((int) (timestamps.getLast() / windowDurationMs + 1));

        for (int i = 0; i < timestamps.size(); i += 5) {
            long start = timestamps.get(i);
            long end = start + windowDurationMs;

            if (end > timestamps.getLast()) {
                break;
            }

            try {
                var windowDiff = calculateWindowDifficulty(osuBeatmap, start, end, mods);
                final Double windowStar = windowDiff.getKey();
                final Double windowPp = windowDiff.getValue();

                maxPp = Math.max(maxPp, windowPp);

                difficulties.add(new WindowDifficulty(start, end, windowStar, windowPp));
            } catch (Exception e) {
                throw new AnalyzeException("Failed to calculate window difficulty around " + start, e);
            }
        }

        return difficulties;
    }

    /**
     * @return Pair of window's star rating and PP
     */
    public static Pair<Double, Double> calculateWindowDifficulty(OsuBeatmap osuBeatmap, long startTimeMs, long endTimeMs) {
        return calculateWindowDifficulty(osuBeatmap, startTimeMs, endTimeMs, List.of());
    }

    public static Pair<Double, Double> calculateWindowDifficulty(OsuBeatmap osuBeatmap, long startTimeMs, long endTimeMs, List<Mod> mods) {
        try {
            final String str = osuBeatmap.toWindowedBeatmapString(startTimeMs, endTimeMs);
            try (
                    desu.life.RosuFFI.Beatmap beatmap = new desu.life.RosuFFI.Beatmap(str.getBytes(StandardCharsets.UTF_8));
                    desu.life.RosuFFI.Difficulty diff = new desu.life.RosuFFI.Difficulty();
                    desu.life.RosuFFI.Performance performance = new RosuFFI.Performance();
                    RosuFFI.Mods rosuMods = toRosuMods(mods)
            ) {
                diff.mods(rosuMods);
                performance.mods(rosuMods);
                final double stars = diff.calculate(beatmap).asOsu().stars;
                final double pp = performance.calculate(beatmap).asOsu().pp;

                return new ImmutablePair<>(stars, pp);
            } catch (RosuFFI.FFIException e) {
                throw new RuntimeException(e);
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to calculate window difficulty", e);
        }
    }

    private static List<Long> extractTimestamps(OsuBeatmap beatmap) {
        return beatmap.getHitObjects().stream().map(HitObject::getTime).toList();
    }

    public static @NotNull BeatmapAttributes calculateDifficulty(Score score) {
        return calculateDifficulty(score.getBeatmap(), score.getMods());
    }

    public static @NotNull BeatmapAttributes calculateDifficulty(OsuBeatmap beatmap, List<Mod> mods) {
        return calculateDifficulty(beatmap.getCs(), beatmap.getOd(), beatmap.getAr(), beatmap.getHp(), mods);
    }

    public static @NotNull BeatmapAttributes calculateDifficulty(BeatmapExtended beatmap, List<Mod> mods) {
        return calculateDifficulty(beatmap.getCs(), beatmap.getAccuracy(), beatmap.getAr(), beatmap.getDrain(), mods);
    }

    public static @NotNull BeatmapAttributes calculateDifficulty(OsuBeatmap beatmap, long mods) {
        double cs = beatmap.getCs();
        double od = beatmap.getOd();
        double ar = beatmap.getAr();
        double hp = beatmap.getHp();

        return calculateDifficulty(cs, od, ar, hp, mods);
    }

    public static @NotNull BeatmapAttributes calculateDifficulty(BeatmapExtended beatmap, long mods) {
        double cs = beatmap.getCs();
        double od = beatmap.getAccuracy();
        double ar = beatmap.getAr();
        double hp = beatmap.getDrain();

        return calculateDifficulty(cs, od, ar, hp, mods);
    }

    public static @NotNull BeatmapAttributes calculateDifficulty(double cs, double od, double ar, double hp, List<Mod> mods) {
        long bits = mods == null ? 0 : mods.stream().mapToLong(OsuParser::getModBits).reduce(0, (a, b) -> a | b);
        if (mods != null) for (Mod mod : mods) {
            if (!"DA".equals(mod.getAcronym())) continue;
            cs = ModSettings.setting(mod, "circle_size", cs);
            od = ModSettings.setting(mod, "overall_difficulty", od);
            ar = ModSettings.setting(mod, "approach_rate", ar);
            hp = ModSettings.setting(mod, "drain_rate", hp);
        }
        BeatmapAttributes base = calculateDifficulty(cs, od, ar, hp, bits & ~(64 | 256 | 512));
        return applyRate(base.cs(), base.od(), base.ar(), base.hp(), ModSettings.clockRate(mods));
    }

    public static @NotNull BeatmapAttributes calculateDifficulty(double cs, double od, double ar, double hp, long mods) {
        boolean hasEZ = (mods & 2) > 0;
        boolean hasHR = (mods & 16) > 0;
        boolean hasDT = (mods & 64) > 0;
        boolean hasHT = (mods & 256) > 0;
        boolean hasNC = (mods & 512) > 0;

        if (hasHR) {
            cs = Math.min(10.0, cs * 1.3);
            od = Math.min(10.0, od * 1.4);
            ar = Math.min(10.0, ar * 1.4);
            hp = Math.min(10.0, hp * 1.4);
        } else if (hasEZ) {
            cs = cs * 0.5;
            od = od * 0.5;
            ar = ar * 0.5;
            hp = hp * 0.5;
        }

        double clockRate = 1.0;
        if (hasDT || hasNC) {
            clockRate = 1.5;
        } else if (hasHT) {
            clockRate = 0.75;
        }

        return applyRate(cs, od, ar, hp, clockRate);
    }

    private static BeatmapAttributes applyRate(double cs, double od, double ar, double hp, double clockRate) {
        final double originalOd = od;
        double approachTime = (ar >= 5 ? (1200 - 150 * (ar - 5)) : (1800 - 120 * ar)) / clockRate;

        if (approachTime > 1200) {
            ar = (1800 - approachTime) / 120;
        } else {
            ar = 5 + (1200 - approachTime) / 150;
        }

        double window = (80.0 - (6.0 * od)) / clockRate;
        od = (80.0 - window) / 6;

        return new BeatmapAttributes(cs, od, ar, hp, originalOd, clockRate);
    }

    public static double calculateBpm(OsuBeatmap beatmap) {
        final List<OsuBeatmap.TimingPoint> timingPoints = beatmap.getTimingPoints()
                .stream()
                .filter(tp -> tp.uninherited() == 1)
                .toList();

        if (timingPoints.isEmpty()) return 0.0;

        Map<Double, Long> bpmDurations = new HashMap<>();

        double previousBpm = 0;
        long previousBpmStartTime = 0;

        for (OsuBeatmap.TimingPoint tp : timingPoints) {
            if (tp.beatLength() <= 0 || !Double.isFinite(tp.beatLength())) continue;
            double currentBpm = Math.round((60000.0 / tp.beatLength()) * 100.0) / 100.0;

            if (previousBpm > 0) {
                long duration = tp.time() - previousBpmStartTime;
                bpmDurations.put(previousBpm, bpmDurations.getOrDefault(previousBpm, 0L) + duration);
            }

            previousBpm = currentBpm;
            previousBpmStartTime = tp.time();
        }

        if (previousBpm > 0 && !beatmap.getHitObjects().isEmpty()) {
            long finalObjectTime = beatmap.getHitObjects().getLast().getTime();
            long finalDuration = Math.max(0, finalObjectTime - previousBpmStartTime);
            bpmDurations.put(previousBpm, bpmDurations.getOrDefault(previousBpm, 0L) + finalDuration);
        }

        return bpmDurations.entrySet()
                .stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse(0.0);
    }

    /**
     * @return Pair of Total Length and Hit Length
     */
    public static Pair<Integer, Integer> calculateLengths(OsuBeatmap beatmap) {
        List<HitObject> hitObjects = beatmap.getHitObjects();
        if (hitObjects == null || hitObjects.isEmpty()) {
            return new ImmutablePair<>(0, 0);
        }

        long firstObjectTime = hitObjects.getFirst().getTime();
        long baseTotalLengthMs = hitObjects.getLast().getTime();

        long totalBreakTimeMs = 0;
        var events = beatmap.getBreakEvents();

        for (var line : events) {
            long breakStart = line.getStartTime();
            long breakEnd = line.getEndTime();

            if (breakEnd > breakStart) {
                totalBreakTimeMs += (breakEnd - breakStart);
            }
        }

        long baseHitLengthMs = (baseTotalLengthMs - firstObjectTime) - totalBreakTimeMs;

        baseHitLengthMs = Math.max(0, baseHitLengthMs);

        int totalLengthSeconds = (int) Math.round((baseTotalLengthMs / 1000.0));
        int hitLengthSeconds = (int) Math.round((baseHitLengthMs / 1000.0));

        return new ImmutablePair<>(totalLengthSeconds, hitLengthSeconds);
    }

    public static BeatmapSpecs calculateProperties(OsuBeatmap beatmap, String mod) throws AnalyzeException {
        return calculateProperties(beatmap, ModSettings.parse(mod));
    }

    public static BeatmapSpecs calculateProperties(OsuBeatmap beatmap, List<Mod> modList) throws AnalyzeException {
        try (final var rosuBeatmap = new RosuFFI.Beatmap(beatmap.toBeatmapString().getBytes(StandardCharsets.UTF_8));
             final var perf = new RosuFFI.Performance();
             final var mods = toRosuMods(modList)
        ) {
            perf.mods(mods);

            final BeatmapPp beatmapPp = BeatmapPp.calculate(rosuBeatmap, perf);
            final double bpm = BeatmapAnalyzer.calculateBpm(beatmap);

            perf.accuracy(1.0);
            perf.misses(0);
            var calc = perf.calculate(rosuBeatmap);

            final var diffAttrRaw = calc.asOsu().difficulty;
            final var diffAttr = DifficultyAttributes.fromRosu(diffAttrRaw);

            final var mapAttr = BeatmapAnalyzer.calculateDifficulty(beatmap, modList);

            final var lengths = BeatmapAnalyzer.calculateLengths(beatmap);
            final var totalLenRaw = lengths.getKey();
            final var lengthRaw = lengths.getValue();

            double rate = ModSettings.clockRate(modList);

            return new BeatmapSpecs(
                    bpm * rate, lengthRaw / rate, totalLenRaw / rate,
                    mapAttr, diffAttr, beatmapPp, modList
            );
        } catch (Exception e) {
            throw new AnalyzeException("Failed to calculate difficulty spec for beatmap", e);
        }
    }
}
