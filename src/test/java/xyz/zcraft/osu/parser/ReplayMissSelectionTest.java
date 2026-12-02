package xyz.zcraft.osu.parser;

import org.junit.jupiter.api.Test;
import xyz.zcraft.osu.parser.data.PerformanceState;
import xyz.zcraft.osu.parser.data.beatmap.HitObject;
import xyz.zcraft.osu.parser.data.replay.HitEvent;
import xyz.zcraft.osu.parser.data.replay.ReplayAnalyze;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReplayMissSelectionTest {
    private HitEvent event(HitEvent.EventType type, long time, boolean hit) {
        return new HitEvent(0, new HitObject(), type, time, hit,
                hit ? HitEvent.HitResult.PERFECT : HitEvent.HitResult.MISS,
                null, type == HitEvent.EventType.SLIDER_END ? time - 36 : time,
                0, 0, 0, 0, 0);
    }

    @Test
    void includesComboBreakingTicksButExcludesTailsAndSpinners() {
        var circle = event(HitEvent.EventType.HIT_CIRCLE, 1500, false);
        var head = event(HitEvent.EventType.SLIDER_HEAD, 1000, false);
        var tick = event(HitEvent.EventType.SLIDER_TICK, 2000, false);
        var tail = event(HitEvent.EventType.SLIDER_END, 3000, false);
        var analysis = new ReplayAnalyze(null, null, null, List.of(tail, circle, tick, head,
                event(HitEvent.EventType.SPINNER, 500, false),
                event(HitEvent.EventType.SLIDER_TICK, 1800, true)), 0, 0);
        assertEquals(List.of(head, circle, tick), analysis.misses());
        assertEquals(2964, tail.analysisTime());
        assertTrue(new ReplayAnalyze(null, null, null, List.of(tail), 0, 0).misses().isEmpty());
    }

    @Test
    void repairingBreakRestoresComboWithoutAddingAnObjectJudgement() {
        var state = new PerformanceState();
        state.process(event(HitEvent.EventType.SLIDER_HEAD, 1000, true));
        state.process(event(HitEvent.EventType.SLIDER_TICK, 2000, false), true);
        state.process(event(HitEvent.EventType.SLIDER_END, 3000, true));
        assertEquals(3, state.maxCombo);
        assertEquals(1, state.n300);
        assertEquals(0, state.misses);
        state.process(event(HitEvent.EventType.SLIDER_END, 3500, false));
        assertEquals(3, state.currentCombo);
        state.process(event(HitEvent.EventType.SLIDER_TICK, 4000, false));
        assertEquals(0, state.currentCombo);
    }
}
