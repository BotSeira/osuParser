package xyz.zcraft.osu.parser;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import org.apache.commons.math3.distribution.TDistribution;
import org.apache.commons.math3.exception.TooManyEvaluationsException;
import org.apache.commons.math3.optim.InitialGuess;
import org.apache.commons.math3.optim.MaxEval;
import org.apache.commons.math3.optim.nonlinear.scalar.GoalType;
import org.apache.commons.math3.optim.nonlinear.scalar.ObjectiveFunction;
import org.apache.commons.math3.optim.nonlinear.scalar.noderiv.NelderMeadSimplex;
import org.apache.commons.math3.optim.nonlinear.scalar.noderiv.SimplexOptimizer;
import org.apache.commons.math3.optim.univariate.BrentOptimizer;
import org.apache.commons.math3.optim.univariate.SearchInterval;
import org.apache.commons.math3.optim.univariate.UnivariateObjectiveFunction;
import org.apache.commons.math3.special.Erf;
import org.junit.jupiter.api.Test;
import xyz.zcraft.osu.model.Score;
import xyz.zcraft.osu.parser.data.beatmap.BeatmapAttributes;
import xyz.zcraft.osu.parser.data.beatmap.HitObject;
import xyz.zcraft.osu.parser.data.replay.HitEvent;
import xyz.zcraft.osu.parser.util.UrEstimator;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static xyz.zcraft.osu.parser.Util.getRes;

public class UrEstimateTest {
    private static final double SQRT_TWO = Math.sqrt(2);
    private static final double INVALID_LOSS = 1e100;
    private static final int T_DEGREES_OF_FREEDOM = 5;
    private static final TDistribution STUDENT_T = new TDistribution(T_DEGREES_OF_FREEDOM);

    private static final List<Model> MODELS = List.of(
            new Model("M0", UrEstimateTest::fitMeanAndSigma),
            new Model("M1", s -> 10 * fitCentered(s, false)),
            new Model("M1-T", s -> 10 * truncatedSigma(fitCentered(s, false), s.windows().getMehWindow())),
            new Model("M5", UrEstimateTest::fitMixture),
            new Model("M5-Approx", s -> UrEstimator.estimateUr(s.windows(), s.great(), s.ok(), s.meh())),
            new Model("M6", UrEstimateTest::estimateM6),
            new Model("M7 (df=5)", s -> 10 * fitCentered(s, true)
                    * Math.sqrt(T_DEGREES_OF_FREEDOM / (T_DEGREES_OF_FREEDOM - 2.0)))
    );

    @Test
    void estimatesUrFromScoreWith50s() {
        var score = new Gson().fromJson("""
                {
                  "beatmap": {"cs": 4, "accuracy": 8, "ar": 9, "drain": 5},
                  "mods": [],
                  "statistics": {"great": 795, "ok": 63, "meh": 13, "miss": 32}
                }
                """, Score.class);
        var windows = BeatmapAnalyzer.calculateDifficulty(score);

        assertEquals(214.5659, UrEstimator.estimateUr(score), 0.0001);
        assertEquals(UrEstimator.estimateUr(windows, 795, 63, 0), UrEstimator.estimateUr(windows, 795, 63));
        assertTrue(Double.isNaN(UrEstimator.estimateUr(windows, 795, 0, 0)));
    }

    @Test
    void testUrEstimate() throws Exception {
        var fixtures = JsonParser.parseString(Files.readString(getRes("beatmap-replay-tests.json")))
                .getAsJsonObject().getAsJsonArray("testCases");
        List<Sample> samples = new ArrayList<>();
        var gson = new Gson();
        for (var fixture : fixtures) {
            var testCase = gson.fromJson(fixture, ReplayAnalyzeTest.TestCase.class);
            var beatmap = BeatmapParser.parseBeatmap(getRes("beatmaps/" + testCase.beatmap()));
            var replay = ReplayParser.parseReplay(getRes("replays/" + testCase.replay()));
            var windows = replay.replayInfo() != null && replay.replayInfo().mods() != null
                    ? BeatmapAnalyzer.calculateDifficulty(beatmap, replay.replayInfo().mods())
                    : BeatmapAnalyzer.calculateDifficulty(beatmap, replay.mods());
            var analysis = ReplayAnalyzer.analyze(beatmap, replay);
            double actual = analysis.unstableRate();
            assertTrue(Double.isFinite(actual) && actual > 0, "Invalid replay UR for " + testCase.scoreId());
            long sliders = beatmap.getHitObjects().stream()
                    .filter(object -> object.getObjectType() == HitObject.ObjectType.SLIDER).count();
            double sliderFraction = sliders / (double) beatmap.getHitObjects().size();
            double meanOffset = analysis.events().stream()
                    .filter(event -> event.wasHit() && event.isObjectStart()
                            && event.eventType() != HitEvent.EventType.SPINNER)
                    .mapToLong(HitEvent::hitTimeOffset).average().orElseThrow() / windows.clockRate();
            var expected = testCase.expected();
            var hits = expected.hitResults();
            double accuracy = expected.accuracy() != null ? expected.accuracy()
                    : (6.0 * hits.perfect() + 2.0 * hits.ok() + hits.meh())
                    / (6.0 * (hits.perfect() + hits.ok() + hits.meh() + hits.miss()));
            String mods = expected.mods() == null ? "" : String.join("+", expected.mods());
            samples.add(new Sample(testCase.scoreId(), windows, hits.perfect(), hits.ok(), hits.meh(),
                    accuracy, actual, sliderFraction, meanOffset, mods));
        }

        var results = samples.stream().map(sample -> new Result(sample,
                MODELS.stream().mapToDouble(model -> model.fit().applyAsDouble(sample)).toArray())).toList();
        var common = results.stream().filter(result -> Arrays.stream(result.estimates())
                .allMatch(Double::isFinite)).toList();
        assertFalse(common.isEmpty(), "The models have no common finite estimates");

        System.out.println("scoreId,accuracy,OD,clockRate,n300,n100,n50,actual,sliderFraction,meanOffsetMs,mods," +
                String.join(",", MODELS.stream().map(Model::name).toList()));
        for (var result : results) {
            var s = result.sample();
            System.out.printf(Locale.ROOT, "%d,%.6f,%.3f,%.3f,%d,%d,%d,%.4f,%.4f,%.4f,%s",
                    s.id(), s.accuracy(), s.windows().originalOd(), s.windows().clockRate(),
                    s.great(), s.ok(), s.meh(), s.actual(), s.sliderFraction(), s.meanOffset(), s.mods());
            for (double estimate : result.estimates()) System.out.printf(Locale.ROOT, ",%.4f", estimate);
            System.out.println();
        }

        printMetrics("All samples (finite estimates per model)", results);
        printMetrics("Common finite estimates", common);
        printGroup("Accuracy < 95%", common, s -> s.accuracy() < .95);
        printGroup("Accuracy 95% to <98%", common, s -> s.accuracy() >= .95 && s.accuracy() < .98);
        printGroup("Accuracy 98% to <99.5%", common, s -> s.accuracy() >= .98 && s.accuracy() < .995);
        printGroup("Accuracy >= 99.5%", common, s -> s.accuracy() >= .995);
        printGroup("Replay UR < 100", common, s -> s.actual() < 100);
        printGroup("Replay UR 100 to <150", common, s -> s.actual() >= 100 && s.actual() < 150);
        printGroup("Replay UR >= 150", common, s -> s.actual() >= 150);
        printGroup("No 50s", common, s -> s.meh() == 0);
        printGroup("At least one 50", common, s -> s.meh() > 0);
        printGroup("Clock rate = 1", common, s -> s.windows().clockRate() == 1);
        printGroup("Clock rate != 1", common, s -> s.windows().clockRate() != 1);
        printTimings(common.stream().map(Result::sample).toList());
    }

    private static double estimateM6(Sample s) {
        if (s.great() <= 0 || s.ok() <= 0) return Double.NaN;
        double p = s.great() / (s.great() + (double) s.ok());
        return 10 * s.windows().getPerfectWindow() / (SQRT_TWO * Erf.erfInv(p));
    }

    private static double fitMeanAndSigma(Sample s) {
        if (s.ok() + s.meh() == 0) return Double.NaN;
        double c = s.windows().getMehWindow();
        double bestLoss = INVALID_LOSS;
        double[] best = null;
        for (double mean : new double[]{0, .25, .75, 1.5}) {
            for (double sigma : new double[]{.25, .5, 1, 2}) {
                try {
                    var optimum = new SimplexOptimizer(1e-10, 1e-10).optimize(
                            new MaxEval(20_000), GoalType.MINIMIZE,
                            new InitialGuess(new double[]{mean, Math.log(sigma)}),
                            new NelderMeadSimplex(new double[]{.1, .1}),
                            new ObjectiveFunction(p -> {
                                if (Math.abs(p[0]) > 20 || Math.abs(p[1]) > 20) return INVALID_LOSS;
                                return hitLoss(s, p[0] * c, Math.exp(p[1]) * c, false);
                            }));
                    if (optimum.getValue() < bestLoss) {
                        bestLoss = optimum.getValue();
                        best = optimum.getPoint();
                    }
                } catch (TooManyEvaluationsException ignored) {
                    // Other starting points can converge on the same likelihood surface.
                }
            }
        }
        if (best == null || Math.abs(best[0]) > 19.9 || Math.abs(best[1]) > 19.9) return Double.NaN;
        return 10 * Math.exp(best[1]) * c;
    }

    private static double fitCentered(Sample s, boolean studentT) {
        if (s.ok() + s.meh() == 0) return Double.NaN;
        return fitScale(s.windows().getMehWindow(),
                scale -> hitLoss(s, 0, scale, studentT));
    }

    private static double hitLoss(Sample s, double mean, double scale, boolean studentT) {
        double a = s.windows().getPerfectWindow();
        double b = s.windows().getOkWindow();
        double c = s.windows().getMehWindow();
        double hit = interval(-c, c, mean, scale, studentT);
        if (!(hit > 0)) return INVALID_LOSS;
        double great = interval(-a, a, mean, scale, studentT) / hit;
        double ok = (interval(-b, -a, mean, scale, studentT) + interval(a, b, mean, scale, studentT)) / hit;
        double meh = (interval(-c, -b, mean, scale, studentT) + interval(b, c, mean, scale, studentT)) / hit;
        return loss(logTerm(s.great(), great) + logTerm(s.ok(), ok) + logTerm(s.meh(), meh));
    }

    private static double interval(double left, double right, double mean, double scale, boolean studentT) {
        double lo = (left - mean) / scale;
        double hi = (right - mean) / scale;
        if (studentT) {
            return lo >= 0
                    ? STUDENT_T.cumulativeProbability(-lo) - STUDENT_T.cumulativeProbability(-hi)
                    : STUDENT_T.cumulativeProbability(hi) - STUDENT_T.cumulativeProbability(lo);
        }
        return .5 * Erf.erf(lo / SQRT_TWO, hi / SQRT_TWO);
    }

    private static double fitScale(double maxWindow, DoubleUnaryOperator objective) {
        var optimum = new BrentOptimizer(1e-10, 1e-12).optimize(
                new MaxEval(500), GoalType.MINIMIZE,
                new SearchInterval(Math.log(maxWindow * 1e-4), Math.log(maxWindow * 1e3),
                        Math.log(maxWindow / 4)),
                new UnivariateObjectiveFunction(x -> objective.applyAsDouble(Math.exp(x))));
        double scale = Math.exp(optimum.getPoint());
        return scale >= maxWindow * 900 || optimum.getValue() >= INVALID_LOSS ? Double.NaN : scale;
    }

    private static double fitMixture(Sample s) {
        double a = s.windows().getPerfectWindow();
        double b = s.windows().getOkWindow();
        double c = s.windows().getMehWindow();
        if (s.great() <= 0 || s.ok() <= 0) return Double.NaN;
        double scale = fitScale(b, sigma -> {
            double k = SQRT_TWO * sigma;
            double hit = Erf.erf(b / k);
            return loss(logTerm(s.great(), Erf.erf(a / k) / hit)
                    + logTerm(s.ok(), Erf.erf(a / k, b / k) / hit));
        });
        double centralSigma = truncatedSigma(scale, b);
        double var50 = (b * b + b * c + c * c) / 3;
        double centralCount = s.great() + (double) s.ok();
        return 10 * Math.sqrt((centralCount * centralSigma * centralSigma + s.meh() * var50)
                / (centralCount + s.meh()));
    }

    private static double truncatedSigma(double scale, double window) {
        if (!Double.isFinite(scale)) return Double.NaN;
        double z = window / scale;
        double density = Math.exp(-.5 * z * z) / Math.sqrt(2 * Math.PI);
        return scale * Math.sqrt(Math.max(0, 1 - 2 * z * density / Erf.erf(z / SQRT_TWO)));
    }

    private static double logTerm(long count, double p) {
        return count == 0 ? 0 : Math.log(p) * count;
    }

    private static double loss(double logLikelihood) {
        return Double.isFinite(logLikelihood) ? -logLikelihood : INVALID_LOSS;
    }

    private static void printGroup(String title, List<Result> common, Predicate<Sample> filter) {
        var group = common.stream().filter(r -> filter.test(r.sample())).toList();
        if (!group.isEmpty()) printMetrics(title, group);
    }

    private static void printMetrics(String title, List<Result> results) {
        System.out.printf(Locale.ROOT, "%n%s (n=%d)%n", title, results.size());
        System.out.println("Model          Finite       Bias        MAE       RMSE      MAPE    MedAPE    P90APE");
        for (int model = 0; model < MODELS.size(); model++) {
            final int index = model;
            var finite = results.stream().filter(r -> Double.isFinite(r.estimates()[index])).toList();
            double[] errors = finite.stream().mapToDouble(r -> r.estimates()[index] - r.sample().actual()).toArray();
            double[] ape = new double[errors.length];
            for (int i = 0; i < errors.length; i++) ape[i] = 100 * Math.abs(errors[i]) / finite.get(i).sample().actual();
            Arrays.sort(ape);
            System.out.printf(Locale.ROOT, "%-12s %4d/%-4d %10.2f %10.2f %10.2f %8.2f%% %8.2f%% %8.2f%%%n",
                    MODELS.get(model).name(), finite.size(), results.size(),
                    Arrays.stream(errors).average().orElse(Double.NaN),
                    Arrays.stream(errors).map(Math::abs).average().orElse(Double.NaN),
                    Math.sqrt(Arrays.stream(errors).map(e -> e * e).average().orElse(Double.NaN)),
                    Arrays.stream(ape).average().orElse(Double.NaN), percentile(ape, .5), percentile(ape, .9));
        }
    }

    private static double percentile(double[] sorted, double fraction) {
        if (sorted.length == 0) return Double.NaN;
        double index = (sorted.length - 1) * fraction;
        int left = (int) index;
        return sorted[left] + (index - left) * (sorted[(int) Math.ceil(index)] - sorted[left]);
    }

    private static void printTimings(List<Sample> samples) {
        System.out.println("\nEstimator time only (median of 5 batches, after 2 warm-up batches)");
        for (Model model : MODELS) {
            int repeats = model.name().equals("M6") || model.name().equals("M5-Approx") ? 100 : 1;
            double[] micros = new double[5];
            double checksum = 0;
            for (int batch = -2; batch < micros.length; batch++) {
                long start = System.nanoTime();
                for (int i = 0; i < repeats; i++) {
                    for (Sample sample : samples) checksum += model.fit().applyAsDouble(sample);
                }
                if (batch >= 0) micros[batch] = (System.nanoTime() - start) / (1000.0 * repeats * samples.size());
            }
            assertTrue(Double.isFinite(checksum));
            Arrays.sort(micros);
            System.out.printf(Locale.ROOT, "%-12s %.3f µs/score%n", model.name(), micros[2]);
        }
    }

    private record Sample(long id, BeatmapAttributes windows, long great, long ok, long meh,
                          double accuracy, double actual, double sliderFraction, double meanOffset, String mods) {}

    private record Model(String name, ToDoubleFunction<Sample> fit) {}

    private record Result(Sample sample, double[] estimates) {}
}
