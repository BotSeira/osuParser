package xyz.zcraft.osu.parser;

import com.google.gson.Gson;
import desu.life.RosuFFI;
import xyz.zcraft.osu.model.Mod;
import xyz.zcraft.osu.model.ModSettings;
import xyz.zcraft.osu.model.Score;
import xyz.zcraft.osu.parser.data.MapConditions;
import xyz.zcraft.osu.parser.data.PerformanceAttributes;
import xyz.zcraft.osu.parser.data.ScoreAttributes;
import xyz.zcraft.osu.parser.data.ScoreState;
import xyz.zcraft.osu.parser.data.beatmap.DifficultyAttributes;
import xyz.zcraft.osu.parser.data.beatmap.OsuBeatmap;
import xyz.zcraft.osu.parser.data.beatmap.WindowDifficulty;
import xyz.zcraft.osu.parser.data.replay.ReplayAnalyze;
import xyz.zcraft.osu.parser.data.replay.WdPerform;
import xyz.zcraft.osu.parser.exception.AnalyzeException;
import xyz.zcraft.osu.parser.exception.CalculationException;
import xyz.zcraft.osu.parser.exception.ParseException;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;

@SuppressWarnings("unused")
public class OsuParser {
    private static final Gson GSON = new Gson();

    public static RosuFFI.Mods toRosuMods(List<Mod> mods) {
        return RosuFFI.Mods.fromJson(GSON.toJson(mods == null ? List.of() : mods), RosuFFI.Mode.Osu, true);
    }

    public static int getModBits(Mod mod) {
        return switch (mod.getAcronym()) {
            case "NF" -> 1;
            case "EZ" -> 2;
            case "TD" -> 4;
            case "HD" -> 8;
            case "HR" -> 16;
            case "SD" -> 32;
            case "DT" -> 64;
            case "RX" -> 128;
            case "HT" -> 256;
            case "NC" -> 512 | 64;   // NC implies DT
            case "FL" -> 1024;
            case "SO" -> 4096;
            case "AP" -> 8192;
            case "PF" -> 16384 | 32; // PF implies SD
            case "V2" -> 536870912;
            default -> 0;
        };
    }

    public static double estimatePp(Score score, OsuBeatmap beatmap) throws AnalyzeException {
        return getScorePerfAttr(score, beatmap).pp();
    }

    public static PerformanceAttributes getScorePerfAttr(Score score, OsuBeatmap beatmap) throws AnalyzeException {
        try (final RosuFFI.Beatmap rosuBeatmap = new RosuFFI.Beatmap(beatmap.toBeatmapString().getBytes());
             final RosuFFI.Difficulty diff = new RosuFFI.Difficulty();
             final RosuFFI.Performance perf = new RosuFFI.Performance();
             final RosuFFI.Mods mods = toRosuMods(score.getMods())
        ) {
            var stats = score.getStatistics();
            var maximum = score.getMaximumStatistics();
            boolean lazer = score.getBuildId() != null || stats.containsKey("large_tick_hit")
                    || stats.containsKey("slider_tail_hit") || stats.containsKey("large_tick_miss")
                    || stats.containsKey("slider_tail_miss")
                    || (maximum != null && (maximum.containsKey("large_tick_hit") || maximum.containsKey("slider_tail_hit")));
            diff.lazer(lazer);
            diff.mods(mods);
            var difficulty = diff.calculate(rosuBeatmap);
            var osu = difficulty.asOsu();

            perf.lazer(lazer);
            perf.mods(mods);
            if (score.getMaxCombo() != null) perf.combo(score.getMaxCombo());
            Long ticks = sliderHits(score, "large_tick_hit", "large_tick_miss", osu.n_large_ticks);
            Long tails = sliderHits(score, "slider_tail_hit", "slider_tail_miss", osu.n_sliders);
            if (ticks != null) perf.largeTickHits(ticks);
            if (tails != null) perf.sliderEndHits(tails);
            perf.accuracy(score.getAccuracy());
            perf.n300(stats.getOrDefault("great", 0L));
            perf.n100(stats.getOrDefault("ok", 0L));
            perf.n50(stats.getOrDefault("meh", 0L));
            perf.misses(stats.getOrDefault("miss", 0L));

            var calc = perf.calculate(difficulty);
            var rosu = calc.asOsu();

            return PerformanceAttributes.fromRosu(rosu);
        } catch (RosuFFI.FFIException e) {
            throw new AnalyzeException("Failed to calculate ScorePerfAttr", e);
        }
    }

    private static Long sliderHits(Score score, String hitKey, String missKey, int mapTotal) {
        Long hits = score.getStatistics().get(hitKey);
        if (hits != null) return hits;

        Long maximum = score.getMaximumStatistics() == null ? null : score.getMaximumStatistics().get(hitKey);
        Long misses = score.getStatistics().get(missKey);
        if (misses != null) return Math.max(0L, (maximum == null ? mapTotal : maximum) - misses);
        return maximum == null ? null : 0L;
    }

    public static DifficultyAttributes getBeatmapDiffAttr(OsuBeatmap beatmap, List<Mod> modList) throws AnalyzeException {
        try (final RosuFFI.Beatmap rosuBeatmap = new RosuFFI.Beatmap(beatmap.toBeatmapString().getBytes());
             final RosuFFI.Difficulty diff = new RosuFFI.Difficulty();
             final RosuFFI.Mods mods = toRosuMods(modList)
        ) {
            diff.mods(mods);
            final var calc = diff.calculate(rosuBeatmap);
            final var rosu = calc.asOsu();

            return DifficultyAttributes.fromRosu(rosu);
        } catch (RosuFFI.FFIException e) {
            throw new AnalyzeException("Failed to calculate BeatmapDiffAttr", e);
        }
    }

    public static WdPerform getHighlight(ReplayAnalyze ra) throws AnalyzeException {
        List<Mod> mods;
        if (ra.replay().replayInfo() != null && ra.replay().replayInfo().mods() != null) {
            mods = ra.replay().replayInfo().mods();
        } else try (var legacyMods = RosuFFI.Mods.fromBits(ra.replay().mods(), RosuFFI.Mode.Osu)) {
            mods = java.util.Arrays.asList(GSON.fromJson(legacyMods.json(), Mod[].class));
        }
        return BeatmapAnalyzer.getWindowDifficulties(ra.beatmap(), Duration.ofSeconds(20), mods)
                .stream().map(wd -> calculatePerform(ra, wd))
                .sorted(Comparator.comparing(WdPerform::wdScore))
                .toList()
                .getLast();
    }

    private static WdPerform calculatePerform(ReplayAnalyze ra, WindowDifficulty wd) {
        final double acc = ReplayAnalyzer.calculateWindowAccuracy(ra, wd.start(), wd.end());
        return new WdPerform(wd.start(), wd.end(), wd.pp(), acc, wd.pp() * Math.pow(acc, 3));
    }

    public static ScoreAttributes getScoreAttributes(Path beatmapPath, MapConditions conditions) throws CalculationException, ParseException {
        return getScoreAttributes(BeatmapParser.parseBeatmap(beatmapPath), conditions);
    }

    public static ScoreAttributes getScoreAttributes(OsuBeatmap osuBeatmap, MapConditions conditions) throws CalculationException {
        var parsedMods = ModSettings.parse(conditions.mods());
        boolean isLazer = parsedMods.stream().noneMatch(mod -> "CL".equals(mod.getAcronym())
                && (mod.getSettings() == null || !Boolean.FALSE.equals(mod.getSettings().get("no_slider_head_accuracy"))));

        try (var map = new RosuFFI.Beatmap(osuBeatmap.toBeatmapString().getBytes());
             var mods = toRosuMods(parsedMods);
             var diff = new RosuFFI.Difficulty();
             var perf = new RosuFFI.Performance()) {

            if (map.mode() != RosuFFI.Mode.Osu)
                throw new IllegalArgumentException("Only std beatmaps are supported");

            diff.mods(mods);
            diff.lazer(isLazer);

            var attr = diff.calculate(map);
            var diffAttrRaw = diff.calculate(map).asOsu();

            final var diffAttr = DifficultyAttributes.fromRosu(diffAttrRaw);

            conditions.validate(
                    diffAttrRaw.n_circles + diffAttrRaw.n_sliders + diffAttrRaw.n_spinners,
                    diffAttrRaw.max_combo
            );

            perf.mods(mods);
            perf.lazer(isLazer);

            if (conditions.accuracy() != null) perf.accuracy(conditions.accuracy());
            if (conditions.great() != null) perf.n300(conditions.great());
            if (conditions.ok() != null) perf.n100(conditions.ok());
            if (conditions.meh() != null) perf.n50(conditions.meh());
            if (conditions.misses() != null) perf.misses(conditions.misses());
            if (conditions.combo() != null) perf.combo(conditions.combo());
            if (conditions.fc()) {
                perf.misses(0);
                perf.combo(diffAttrRaw.max_combo);
            }

            var perfAttrRaw = perf.calculate(attr).asOsu();
            var stateRaw = perf.generateState(attr);

            double accuracy = RosuFFI.calculateAccuracy(
                    stateRaw, attr,
                    isLazer ? RosuFFI.OsuScoreOrigin.WithSliderAcc : RosuFFI.OsuScoreOrigin.Stable
            );

            final var state = ScoreState.fromRosu(stateRaw);
            final var perfAttr = PerformanceAttributes.fromRosu(perfAttrRaw);
            final var mapAttr = BeatmapAnalyzer.calculateDifficulty(osuBeatmap, parsedMods);
            return new ScoreAttributes(accuracy, state, mapAttr, diffAttr, perfAttr, parsedMods);
        } catch (Exception e) {
            throw new CalculationException("Failed to calculate score attributes");
        }
    }
}
