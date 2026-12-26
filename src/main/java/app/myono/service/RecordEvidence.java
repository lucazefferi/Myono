package app.myono.service;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import app.myono.model.RunDistance;

/**
 * A test or a race slower than the record of its distance, as an observation (26/12: «Perché non c'è una nuova osservazione
 * "hai peggiorato il tempo sui 5km"», after a 5 km test in 25:12 against the 23:12 of September). Only tests and races: an easy
 * 5 km is slower than the record by design, and saying so every week would be noise. Per distance, the latest one counts: a
 * later test that matches or beats the record takes the observation down the night after.
 */
final class RecordEvidence {

    /** How far back a test or a race is still «the latest»: six weeks, a plan's distance between two tests. */
    static final int WINDOW_DAYS = 42;

    /** A timed run: a race or a test, and how it stands against the record of its distance. */
    record Timed(boolean race, HistoryAndRecordsService.AgainstTheRecord against) {
    }

    private RecordEvidence() {
    }

    /** @param latestFirst the tests and races of the window, the latest first */
    static List<HabitFact> of(List<Timed> latestFirst) {
        List<HabitFact> facts = new ArrayList<>();
        Set<RunDistance> seen = EnumSet.noneOf(RunDistance.class);
        for (Timed one : latestFirst) {
            RunDistance distance = one.against().distance();
            if (!seen.add(distance) || one.against().isTheRecord()) {
                continue;
            }
            facts.add(new HabitFact("record.slower." + distance.id(),
                    one.race() ? "habit.record.slower.race" : "habit.record.slower.test", "records." + distance.id(),
                    "habit.detail.record", List.of(Durations.asWritten(one.against().seconds()),
                            Durations.asWritten(one.against().recordSeconds()))));
        }
        return facts;
    }
}
