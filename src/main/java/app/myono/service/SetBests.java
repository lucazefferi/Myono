package app.myono.service;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.myono.dto.SetBest;

/**
 * The athlete's strongest sets by workout, read once for a page of workouts. Each workout is measured against what came
 * before it: with one best for the whole page a workout of two weeks ago was measured against last week's record, and its
 * shares on the Home were not the ones of its own page.
 */
public final class SetBests {

    private final List<SetBest> sets;

    SetBests(List<SetBest> sets) {
        this.sets = List.copyOf(sets);
    }

    static SetBests none() {
        return new SetBests(List.of());
    }

    /**
     * The best of every slot in the 180 days up to a workout that started then, itself included; all of them without a
     * start.
     */
    Map<String, Double> until(Instant start) {
        Map<String, Double> best = new HashMap<>();
        for (SetBest set : sets) {
            if (start == null || !set.at().isAfter(start) && !set.at().isBefore(start.minus(SetEffort.LOOK_BACK))) {
                best.merge(set.slot(), set.strength(), Math::max);
            }
        }
        return best;
    }
}
