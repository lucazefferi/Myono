package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.DisciplineMix;
import app.myono.dto.PlanChange;
import app.myono.dto.PlanWishes;
import app.myono.model.Experience;
import app.myono.model.PlanPurpose;
import app.myono.model.SportType;
import app.myono.service.PlanWriter.Workout;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Trail in a plan with other sports (Davide, 29/12: <i>«posso volere un piano solo per corsa e trail, o solo palestra e trail»</i>).
 * Until then it became road. It is a sport of its own, and the same legs as the road: one long run and one round of hard ones.
 */
class TheTrailIsARunOfItsOwnTest {

    private static final LocalDate MONDAY = LocalDate.of(2027, 1, 4);
    private static final Set<Workout> LONG = Set.of(Workout.RUN_LONG, Workout.RUN_LONG_FINISH, Workout.RUN_LONG_BUILD);

    private static List<List<PlanWriter.Session>> weeks(String mix, List<PlanWriter.Session> byHand) {
        PlanWriter.Spec spec = new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, MONDAY, MONDAY,
                MONDAY.plusWeeks(12).minusDays(1), null, 4, Set.of(), Set.of(), new BigDecimal("30"), 330, false);
        return MixedWeeks.write(spec, DisciplineMix.read(mix), new MixedWeeks.Extras(byHand, false, List.of())).stream()
                .map(week -> week.sessions().stream().map(MixedWeeks.Placed::session).toList()).toList();
    }

    private static long of(SportType sport, List<PlanWriter.Session> week) {
        return week.stream().filter(one -> one.sport() == sport).count();
    }

    @Test
    @DisplayName("corsa e trail: ogni settimana le sue volte di tutti e due, un lungo solo, sul trail, e le ripetute sulla strada")
    void theRoadAndTheTrailAreOneWeekOfRunning() {
        List<List<PlanWriter.Session>> weeks = weeks("RUNNING:2,TRAIL:2", List.of());
        List<List<PlanWriter.Session>> road = weeks("RUNNING:4,STRENGTH:1", List.of());
        assertThat(weeks).hasSize(12);
        for (int w = 0; w < weeks.size(); w++) {
            List<PlanWriter.Session> week = weeks.get(w);
            assertThat(of(SportType.RUNNING, week)).as("strada, settimana %d", w + 1).isEqualTo(2);
            assertThat(of(SportType.TRAIL, week)).as("trail, settimana %d", w + 1).isEqualTo(2);
            List<PlanWriter.Session> longs = week.stream().filter(one -> LONG.contains(one.workout())).toList();
            assertThat(longs).as("i lunghi della settimana %d", w + 1).hasSizeLessThanOrEqualTo(1)
                    .allMatch(one -> one.sport() == SportType.TRAIL);
            assertThat(week.stream().filter(MixedWeeks::hard).count()).as("le dure, come quattro corse sulla strada, settimana %d", w + 1)
                    .isEqualTo(road.get(w).stream().filter(one -> one.sport() == SportType.RUNNING).filter(MixedWeeks::hard).count());
            assertThat(week).filteredOn(one -> Set.of(Workout.RUN_THRESHOLD, Workout.RUN_INTERVALS, Workout.RUN_TEST).contains(one.workout()))
                    .as("un passo da tenere vuole la strada").allMatch(one -> one.sport() == SportType.RUNNING);
        }
        assertThat(weeks.stream().flatMap(List::stream).filter(one -> LONG.contains(one.workout()))).as("i lunghi ci sono").hasSizeGreaterThan(8);
    }

    @Test
    @DisplayName("palestra e trail: su strada solo il test, e mai gambe pesanti il giorno prima del lungo o di una dura")
    void theGymAndTheTrail() {
        for (List<PlanWriter.Session> week : weeks("TRAIL:2,STRENGTH:2", List.of())) {
            assertThat(week.stream().filter(one -> one.sport().isRun())).hasSize(2)
                    .allMatch(one -> one.sport() == (one.workout() == Workout.RUN_TEST ? SportType.RUNNING : SportType.TRAIL));
            for (PlanWriter.Session gym : week) {
                assertThat(week).noneMatch(run -> run.sport().isRun() && run.day().equals(gym.day().plusDays(1))
                        && MixedWeeks.legsHeavy(gym) && MixedWeeks.WANTS_FRESH_LEGS.contains(run.workout()));
            }
        }
    }

    /** The rules between two days were written for the road: the trail beside the gym has the same week, session by session. */
    @Test
    @DisplayName("palestra e trail hanno gli stessi giorni e le stesse sedute di palestra e corsa")
    void theTrailBesideTheGymIsPlacedLikeTheRoad() {
        for (String gym : List.of("STRENGTH:2", "STRENGTH:3")) {
            assertThat(shape(weeks("TRAIL:3," + gym, List.of()))).isEqualTo(shape(weeks("RUNNING:3," + gym, List.of())));
        }
    }

    private static List<String> shape(List<List<PlanWriter.Session>> weeks) {
        return weeks.stream().map(week -> week.stream().map(one -> one.day() + " " + one.workout()).toList().toString()).toList();
    }

    @Test
    @DisplayName("un trail scritto a mano nella settimana conta fra i trail, e uno in meno lo scrive il piano")
    void theOneWrittenByHandCounts() {
        PlanWriter.Session mine = new PlanWriter.Session(MONDAY.plusDays(9), SportType.TRAIL, null, Workout.RUN_EASY, null, null, List.of());
        List<List<PlanWriter.Session>> weeks = weeks("RUNNING:2,TRAIL:2", List.of(mine));
        assertThat(of(SportType.TRAIL, weeks.get(1))).isEqualTo(1);
        assertThat(of(SportType.RUNNING, weeks.get(1))).isEqualTo(2);
        assertThat(of(SportType.TRAIL, weeks.get(2))).isEqualTo(2);
    }

    @Test
    @DisplayName("corsa e trail insieme hanno le corse che il livello regge, non quelle di due sport")
    void togetherTheyCarryTheRunsOfOne() {
        List<SportType> both = List.of(SportType.RUNNING, SportType.TRAIL);
        assertThat(WeekShare.of(both, 6, WeekShare.Lean.EVEN, sport -> Experience.UNDER_A_YEAR, Map.of(), Map.of()))
                .containsExactly(new DisciplineMix.Part(SportType.RUNNING, 2), new DisciplineMix.Part(SportType.TRAIL, 1));
        assertThat(WeekShare.of(both, 6, WeekShare.Lean.EVEN, sport -> Experience.OVER_FIVE, Map.of(), Map.of()))
                .containsExactly(new DisciplineMix.Part(SportType.RUNNING, 3), new DisciplineMix.Part(SportType.TRAIL, 3));
    }

    /** With trail turned into road these words had their run; as a sport of its own the plan would have left them out. */
    @Test
    @DisplayName("«domenica corsa, due volte» in un piano di palestra e trail è il suo trail; con tutti e due ognuna è la sua")
    void theWordsMeanTheRunThePlanHas() {
        PlanNoteReader.Read said = new PlanNoteReader.Read(new PlanWishes(Set.of(), Map.of(DayOfWeek.SUNDAY, SportType.RUNNING), Set.of()),
                new PlanChange(Set.of(), null, Map.of(SportType.RUNNING, 2), null, null, null, false, null), false, null);
        PlanNoteReader.Read gymAndTrail = PlanFromAnswers.takenBy(said,
                new PlanFromAnswers.Trained(List.of(SportType.TRAIL, SportType.STRENGTH), null), null, false);
        assertThat(gymAndTrail.wishes().sports()).isEqualTo(Map.of(DayOfWeek.SUNDAY, SportType.TRAIL));
        assertThat(gymAndTrail.change().times()).isEqualTo(Map.of(SportType.TRAIL, 2));
        assertThat(gymAndTrail.left()).as("niente è rimasto fuori").isFalse();
        PlanNoteReader.Read both = PlanFromAnswers.takenBy(said,
                new PlanFromAnswers.Trained(List.of(SportType.RUNNING, SportType.TRAIL), null), null, false);
        assertThat(both.wishes().sports()).isEqualTo(Map.of(DayOfWeek.SUNDAY, SportType.RUNNING));
        PlanNoteReader.Read gymAlone = PlanFromAnswers.takenBy(said, new PlanFromAnswers.Trained(List.of(SportType.STRENGTH), null), null, false);
        assertThat(gymAlone.left()).as("senza corse, una corsa resta fuori e si dice").isTrue();
    }

    @Test
    @DisplayName("i chilometri del trail sono chilometri di corsa per la settimana")
    void itsKilometresCount() {
        var trail = new WeekRearranger.Session(java.util.UUID.randomUUID(), SportType.TRAIL, null, MONDAY, new BigDecimal("12"), false);
        assertThat(PlanReconciliation.runKm(List.of(trail))).isEqualByComparingTo("12");
        assertThat(trail.isRun()).isTrue();
    }
}
