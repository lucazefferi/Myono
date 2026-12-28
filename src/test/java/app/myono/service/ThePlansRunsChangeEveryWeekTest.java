package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.myono.model.Experience;
import app.myono.model.PlanPurpose;
import app.myono.model.SportType;
import app.myono.service.PlanWriter.Load;
import app.myono.service.PlanWriter.Session;
import app.myono.service.PlanWriter.Week;
import app.myono.service.PlanWriter.Workout;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The runs of a plan change from one week to the next (28/12: «tutte le settimane sono identiche»). Until then the long run
 * followed the volume alone - at 20 km a week nine kilometres, three weeks in a row - only the name of the hard run changed,
 * and who runs once a week got the hard one every time.
 */
class ThePlansRunsChangeEveryWeekTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 28);
    private static final int FLAT = 330;
    private static final Set<Workout> LONGS = Set.of(Workout.RUN_LONG, Workout.RUN_LONG_BUILD);
    private static final Set<Workout> HARD = Set.of(Workout.RUN_THRESHOLD, Workout.RUN_INTERVALS, Workout.RUN_FARTLEK,
            Workout.RUN_HILLS, Workout.RUN_PROGRESSIVE);

    private static List<Week> plan(int runs, String km, Experience years, int weeks) {
        return PlanWriter.write(new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, MONDAY, MONDAY,
                MONDAY.plusWeeks(weeks).minusDays(1), null, runs, Set.of(), Set.of(), new BigDecimal(km), FLAT,
                false, Map.of(), new PlanWriter.Levels(null, null, null, years), List.of()));
    }

    private static Session longOf(Week week) {
        return week.sessions().stream().filter(one -> LONGS.contains(one.workout())).findFirst().orElse(null);
    }

    @Test
    @DisplayName("due settimane di carico di fila non hanno mai le stesse corse: tipo, chilometri o ripetute cambiano")
    void noTwoLoadingWeeksAreTheSame() {
        // Who has just started runs little and all of it easy: their weeks may look alike.
        for (Experience years : List.of(Experience.UNDER_A_YEAR, Experience.ONE_TO_TWO, Experience.TWO_TO_FOUR,
                Experience.OVER_FIVE)) {
            for (int runs = 1; runs <= 5; runs++) {
                for (String km : List.of("10", "20", "30", "45")) {
                    List<String> last = null;
                    for (Week week : plan(runs, km, years, 12)) {
                        if (week.load() != Load.LOAD) {
                            last = null;
                            continue;
                        }
                        List<String> now = week.sessions().stream().map(one -> one.workout() + " " + one.args()).toList();
                        assertThat(now).as("%s, %d corse, %s km, settimana %d", years, runs, km, week.number())
                                .isNotEqualTo(last);
                        last = now;
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("il lungo sale di un chilometro a ogni settimana di carico, finché il livello o la settimana lo permettono")
    void theLongRunClimbs() {
        for (int runs = 2; runs <= 5; runs++) {
            for (String km : List.of("20", "30", "45")) {
                List<BigDecimal> loading = new ArrayList<>();
                for (Week week : plan(runs, km, Experience.TWO_TO_FOUR, 8)) {
                    Session longRun = longOf(week);
                    assertThat(longRun).as("%d corse, %s km, settimana %d", runs, km, week.number()).isNotNull();
                    if (week.load() == Load.LOAD) {
                        loading.add(longRun.km());
                    }
                }
                String said = "%d corse, %s km a settimana: %s".formatted(runs, km, loading);
                // The guide's minutes for the level: 100' for an L2, 120' for an L3.
                double most = (km.equals("45") ? 120 : 100) * 60d / (FLAT + PlanWriter.LONG_OFFSET) - 0.5;
                if (loading.get(0).doubleValue() < most) {
                    assertThat(loading.get(1)).as(said).isGreaterThan(loading.get(0));
                }
                assertThat(loading.get(loading.size() - 1).doubleValue()).as(said)
                        .isGreaterThanOrEqualTo(Math.min(most, loading.get(0).doubleValue() + 1.5));
            }
        }
    }

    @Test
    @DisplayName("un lungo sì e uno no chiude più svelto, da un anno di corsa in su; chi comincia lo corre tutto piano")
    void everyOtherLongRunEndsQuicker() {
        List<Workout> trained = plan(3, "25", Experience.ONE_TO_TWO, 12).stream().filter(week -> week.load() == Load.LOAD)
                .map(week -> longOf(week).workout()).toList();
        assertThat(trained).hasSizeGreaterThan(4);
        for (int i = 0; i < trained.size(); i++) {
            assertThat(trained.get(i)).as("lungo %d", i + 1).isEqualTo(i % 2 == 0 ? Workout.RUN_LONG : Workout.RUN_LONG_BUILD);
        }
        assertThat(plan(3, "15", Experience.UNDER_A_YEAR, 12)).allSatisfy(week -> assertThat(week.sessions())
                .extracting(Session::workout).doesNotContain(Workout.RUN_LONG_BUILD));
    }

    @Test
    @DisplayName("una corsa a settimana: lungo e seduta dura a turno, facile nello scarico, mai due dure di fila")
    void theOnlyRunOfTheWeekTakesTurns() {
        for (Experience years : List.of(Experience.UNDER_A_YEAR, Experience.ONE_TO_TWO, Experience.OVER_FIVE)) {
            boolean hardLast = false;
            int hard = 0;
            int longs = 0;
            for (Week week : plan(1, "7", years, 12)) {
                assertThat(week.sessions()).as("%s, settimana %d", years, week.number()).hasSize(1);
                Workout only = week.sessions().get(0).workout();
                boolean isHard = HARD.contains(only);
                assertThat(isHard && hardLast).as("%s, settimana %d: due dure di fila", years, week.number()).isFalse();
                if (week.load() == Load.DELOAD) {
                    assertThat(only).as("%s, settimana %d", years, week.number()).isEqualTo(Workout.RUN_STRIDES);
                }
                hardLast = isHard;
                hard += isHard ? 1 : 0;
                longs += LONGS.contains(only) ? 1 : 0;
            }
            assertThat(hard).as("%s: dure", years).isPositive();
            assertThat(longs).as("%s: lunghi almeno quante le dure", years).isGreaterThanOrEqualTo(hard);
        }
    }

    @Test
    @DisplayName("salite e fartlek partono da otto ripetute con un anno di corsa: sei minuti di lavoro erano troppo pochi")
    void theHillsAreWorthTheWarmUp() {
        for (Experience years : List.of(Experience.ONE_TO_TWO, Experience.OVER_FIVE)) {
            for (int runs = 1; runs <= 4; runs++) {
                for (Week week : plan(runs, "20", years, 12)) {
                    if (week.load() != Load.LOAD) {
                        continue;
                    }
                    assertThat(week.sessions()).filteredOn(one -> one.workout() == Workout.RUN_HILLS
                            || one.workout() == Workout.RUN_FARTLEK).as("%s, %d corse, settimana %d", years, runs, week.number())
                            .allSatisfy(one -> assertThat((Integer) one.args().get(0)).isGreaterThanOrEqualTo(8));
                }
            }
        }
    }

    @Test
    @DisplayName("chi non dice i chilometri: contano le corse del piano e gli anni, non 20 km per tutti")
    void theUnsaidKilometresFollowTheRuns() {
        assertThat(PlanWriter.kmIfUnsaid(Experience.TWO_TO_FOUR, 1)).isEqualByComparingTo("7");
        assertThat(PlanWriter.kmIfUnsaid(Experience.TWO_TO_FOUR, 2)).isEqualByComparingTo("13");
        assertThat(PlanWriter.kmIfUnsaid(null, 3)).isEqualByComparingTo("20");
        assertThat(PlanWriter.kmIfUnsaid(null, 6)).isEqualByComparingTo("20");
        assertThat(PlanWriter.kmIfUnsaid(Experience.UNDER_A_YEAR, 3)).isEqualByComparingTo("15");
        assertThat(PlanWriter.kmIfUnsaid(Experience.JUST_STARTED, 2)).isEqualByComparingTo("7");
    }
}
